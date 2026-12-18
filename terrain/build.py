#!/usr/bin/env python3
"""DEM -> 10m作業グリッド / 1m高さタイル / ルート / 画像 / 集計。

座標: X=東, Z=南, 原点=BC(スナップ後)。高さ y = 標高 - y_offset（下限 y_floor）。
rasterio は fetch_dem / reproject_to_utm の中だけで import する。
"""
import json
import math
import sys
from dataclasses import dataclass
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent

CLS_ROCK, CLS_SNOW, CLS_ICE, CLS_MORAINE = 0, 1, 2, 3
CLS_NAMES = ["岩", "雪", "氷河氷", "モレーン"]
CLS_NAMES_EN = ["Rock", "Snow", "Ice", "Moraine"]
CLS_RGB = np.array([[0.42, 0.38, 0.36], [0.97, 0.98, 1.00],
                    [0.55, 0.78, 0.92], [0.68, 0.60, 0.46]])


def load_config(path=None):
    with open(path or HERE / "config.json", encoding="utf-8") as f:
        return json.load(f)


# ---------------------------------------------------------------- 座標

def latlon_to_utm(lat, lon, zone=45):
    """WGS84 -> UTM (北半球)。Krueger 級数。"""
    a = 6378137.0
    f = 1 / 298.257223563
    k0 = 0.9996
    n = f / (2 - f)
    A = a / (1 + n) * (1 + n ** 2 / 4 + n ** 4 / 64)
    al = [n / 2 - 2 * n ** 2 / 3 + 5 * n ** 3 / 16,
          13 * n ** 2 / 48 - 3 * n ** 3 / 5,
          61 * n ** 3 / 240]
    lon0 = math.radians(zone * 6 - 183)
    phi = np.radians(np.asarray(lat, dtype=float))
    dl = np.radians(np.asarray(lon, dtype=float)) - lon0
    c = 2 * math.sqrt(n) / (1 + n)
    t = np.sinh(np.arctanh(np.sin(phi)) - c * np.arctanh(c * np.sin(phi)))
    xi = np.arctan2(t, np.cos(dl))
    eta = np.arctanh(np.sin(dl) / np.sqrt(1 + t * t))
    E = eta.copy()
    N = xi.copy()
    for j, aj in enumerate(al, start=1):
        E = E + aj * np.cos(2 * j * xi) * np.sinh(2 * j * eta)
        N = N + aj * np.sin(2 * j * xi) * np.cosh(2 * j * eta)
    return 500000.0 + k0 * A * E, k0 * A * N


@dataclass
class Grid:
    elev: np.ndarray
    res: float
    emin: float
    nmax: float
    e0: float = 0.0
    n0: float = 0.0

    @property
    def h(self):
        return self.elev.shape[0]

    @property
    def w(self):
        return self.elev.shape[1]

    def xc(self):
        return (self.emin - self.e0) + (np.arange(self.w) + 0.5) * self.res

    def zc(self):
        return (self.n0 - self.nmax) + (np.arange(self.h) + 0.5) * self.res

    def en_center(self):
        E = self.emin + (np.arange(self.w) + 0.5) * self.res
        N = self.nmax - (np.arange(self.h) + 0.5) * self.res
        return np.meshgrid(E, N)

    def xz_of(self, i, j):
        return ((self.emin - self.e0) + (j + 0.5) * self.res,
                (self.n0 - self.nmax) + (i + 0.5) * self.res)


# ---------------------------------------------------------------- DEM 取得・再投影 (CI のみ)

def fetch_dem(cfg):
    """COG 2タイルを結合し範囲(+余白)で切り出す。戻り: (array, transform)。"""
    import rasterio
    from rasterio.merge import merge

    b = cfg["bbox"]
    m = 0.01
    bounds = (b["lon_min"] - m, b["lat_min"] - m, b["lon_max"] + m, b["lat_max"] + m)
    with rasterio.Env(GDAL_DISABLE_READDIR_ON_OPEN="EMPTY_DIR",
                      CPL_VSIL_CURL_ALLOWED_EXTENSIONS=".tif"):
        srcs = [rasterio.open(cfg["dem_url"].format(tile=t)) for t in cfg["dem_tiles"]]
        try:
            arr, transform = merge(srcs, bounds=bounds, nodata=np.nan, dtype="float32")
        finally:
            for s in srcs:
                s.close()
    return arr[0], transform


def utm_bounds(cfg):
    b = cfg["bbox"]
    lats = [b["lat_min"], b["lat_min"], b["lat_max"], b["lat_max"]]
    lons = [b["lon_min"], b["lon_max"], b["lon_min"], b["lon_max"]]
    e, n = latlon_to_utm(lats, lons, cfg["utm_zone"])
    r = cfg["work_res"]
    return (math.floor(e.min() / r) * r, math.floor(n.min() / r) * r,
            math.ceil(e.max() / r) * r, math.ceil(n.max() / r) * r)


def reproject_to_utm(arr, transform, cfg):
    """WGS84 -> EPSG:32645 の作業グリッド(10m)。双一次(オーバーシュート回避)。"""
    import rasterio
    from rasterio.transform import from_origin
    from rasterio.warp import Resampling, reproject

    r = cfg["work_res"]
    emin, nmin, emax, nmax = utm_bounds(cfg)
    w, h = int((emax - emin) / r), int((nmax - nmin) / r)
    dst = np.full((h, w), np.nan, dtype="float32")
    reproject(arr, dst, src_transform=transform, src_crs="EPSG:4326",
              dst_transform=from_origin(emin, nmax, r, r), dst_crs=cfg["crs"],
              resampling=Resampling.bilinear, src_nodata=np.nan, dst_nodata=np.nan)
    if np.isnan(dst).any():
        dst = np.where(np.isnan(dst), np.nanmin(dst), dst)
    return Grid(dst.astype("float64"), float(r), float(emin), float(nmax))


# ---------------------------------------------------------------- 処理

def slope_deg(grid):
    gy, gx = np.gradient(grid.elev, grid.res)
    return np.degrees(np.arctan(np.hypot(gx, gy)))


def classify(elev, slope, c):
    """0 岩 / 1 雪 / 2 氷河氷 / 3 モレーン。しきい値は config の classify。"""
    cls = np.full(elev.shape, CLS_SNOW, dtype=np.uint8)
    cls[elev < c["snow_min_elev"]] = CLS_ICE
    cls[(elev >= c["snow_min_elev"]) & (elev < c["ice_slope_max_elev"])
        & (slope > c["ice_slope"])] = CLS_ICE
    low = elev < c["moraine_max_elev"]
    cls[low & (slope < c["moraine_max_slope"])] = CLS_MORAINE
    cls[low & (slope >= c["moraine_max_slope"])] = CLS_ROCK
    cls[(elev >= c["wind_rock_elev"]) & (slope > c["wind_rock_slope"])] = CLS_ROCK
    cls[slope > c["rock_slope"]] = CLS_ROCK
    return cls


def elev_to_y(elev, cfg):
    w = cfg["world"]
    y = np.rint(np.asarray(elev, dtype=float)).astype(np.int64) - w["y_offset"]
    return np.maximum(y, w["y_floor"])


def check_y_limit(grid, cfg):
    ymax = int(elev_to_y(grid.elev.max(), cfg))
    if ymax > cfg["world"]["y_max"]:
        print(f"FAIL: y max {ymax} > {cfg['world']['y_max']}", file=sys.stderr)
        sys.exit(1)
    return ymax


def snap_points(grid, pts, cfg):
    """pts: name,label,e,n,elev[,mode,radius]。半径内で |標高差|+距離罰則 が最小のセルへ。"""
    E, N = grid.en_center()
    out = []
    for p in pts:
        d = np.hypot(E - p["e"], N - p["n"])
        rad = p.get("radius", cfg["snap"]["radius"])
        mask = d <= rad
        if not mask.any():
            raise ValueError(f"{p['name']}: 範囲外")
        if p.get("mode") == "max":
            score = np.where(mask, -grid.elev, np.inf)
        else:
            score = np.where(mask, np.abs(grid.elev - p["elev"]) + p.get("dist_penalty", cfg["snap"]["dist_penalty"]) * d, np.inf)
        i, j = np.unravel_index(np.argmin(score), score.shape)
        out.append({"name": p["name"], "label": p.get("label", p["name"]),
                    "i": int(i), "j": int(j), "e": float(E[i, j]), "n": float(N[i, j]),
                    "expected": p["elev"], "elev": float(grid.elev[i, j]),
                    "diff": float(grid.elev[i, j] - p["elev"]), "disp": float(d[i, j])})
    return out


def compute_route(grid, slope, snapped, cfg):
    from skimage.graph import route_through_array
    r = cfg["route"]
    cost = 1.0 + r["slope_weight"] * (slope / r["slope_ref_deg"]) ** 2
    cost = cost + np.where(slope > r["steep_deg"], r["steep_penalty"], 0.0)
    cells, widx = [], []
    for a, b in zip(snapped[:-1], snapped[1:]):
        path, _ = route_through_array(cost, (a["i"], a["j"]), (b["i"], b["j"]),
                                      fully_connected=True, geometric=True)
        if cells:
            path = path[1:]
        cells.extend(path)
        widx.append(len(cells) - 1)
    return cells, [0] + widx


def route_records(grid, cells, cfg):
    recs = []
    for i, j in cells:
        x, z = grid.xz_of(i, j)
        e = float(grid.elev[i, j])
        recs.append({"x": round(x, 2), "z": round(z, 2), "elev": round(e, 2),
                     "y": int(elev_to_y(e, cfg))})
    return recs


def make_height_fn(grid):
    from scipy.interpolate import RectBivariateSpline
    spl = RectBivariateSpline(grid.zc(), grid.xc(), grid.elev, kx=3, ky=3)
    zc, xc = grid.zc(), grid.xc()
    lo, hi = float(grid.elev.min()), float(grid.elev.max())

    def fn(x, z):
        x = np.clip(x, xc[0], xc[-1])
        z = np.clip(z, zc[0], zc[-1])
        return np.clip(spl.ev(z, x), lo, hi)
    return fn


def walk_check(recs, fn, cfg):
    """ルートを 1m 間隔でたどり、隣のブロックとの段差が 1 を超える箇所を返す。"""
    xs, zs = [], []
    for a, b in zip(recs[:-1], recs[1:]):
        n = max(1, int(math.ceil(math.hypot(b["x"] - a["x"], b["z"] - a["z"]))))
        t = np.arange(n) / n
        xs.append(a["x"] + (b["x"] - a["x"]) * t)
        zs.append(a["z"] + (b["z"] - a["z"]) * t)
    xs.append(np.array([recs[-1]["x"]]))
    zs.append(np.array([recs[-1]["z"]]))
    cx = np.floor(np.concatenate(xs)).astype(int)
    cz = np.floor(np.concatenate(zs)).astype(int)
    keep = np.ones(len(cx), bool)
    keep[1:] = (cx[1:] != cx[:-1]) | (cz[1:] != cz[:-1])
    cx, cz = cx[keep], cz[keep]
    y = elev_to_y(fn(cx + 0.5, cz + 0.5), cfg)
    dy = np.diff(y)
    steps = [{"x": int(cx[k + 1]), "z": int(cz[k + 1]), "y_from": int(y[k]),
              "y_to": int(y[k + 1]), "dy": int(dy[k])}
             for k in np.nonzero(np.abs(dy) > 1)[0]]
    return steps, int(len(cx))


def write_tiles(grid, fn, outdir, cfg):
    """1m 高さ(標高 m, uint16)を 1024x1024 の 16bit PNG へ。名前 x_z.png(BC 原点のタイル番号)。"""
    from PIL import Image
    T = cfg["tile_size"]
    outdir = Path(outdir)
    outdir.mkdir(parents=True, exist_ok=True)
    xl, zt = grid.emin - grid.e0, grid.n0 - grid.nmax
    xr, zb = xl + grid.w * grid.res, zt + grid.h * grid.res
    tx0, tx1 = math.floor(xl / T), math.ceil(xr / T) - 1
    tz0, tz1 = math.floor(zt / T), math.ceil(zb / T) - 1
    n = 0
    for tz in range(tz0, tz1 + 1):
        zq = tz * T + 0.5 + np.arange(T)
        for tx in range(tx0, tx1 + 1):
            xq = tx * T + 0.5 + np.arange(T)
            a = fn(xq[None, :].repeat(T, 0), zq[:, None].repeat(T, 1))
            Image.fromarray(np.rint(a).astype("<u2")).save(outdir / f"{tx}_{tz}.png")
            n += 1
    meta = {"tile_size": T, "unit": "meter elevation (uint16 PNG)",
            "tile_index": [tx0, tx1, tz0, tz1], "y_offset": cfg["world"]["y_offset"],
            "y_floor": cfg["world"]["y_floor"], "y_max": cfg["world"]["y_max"]}
    (outdir / "meta.json").write_text(json.dumps(meta, indent=1), encoding="utf-8")
    return n


# ---------------------------------------------------------------- 画像

def setup_font():
    import matplotlib
    matplotlib.use("Agg")
    from matplotlib import font_manager as fm
    names = {f.name for f in fm.fontManager.ttflist}
    pick = None
    for pref in ("Noto Sans CJK JP", "Noto Sans CJK SC", "Noto Serif CJK JP"):
        if pref in names:
            pick = pref
            break
    if pick is None:
        pick = next((n for n in sorted(names) if "CJK" in n), None)
    if pick:
        matplotlib.rcParams["font.family"] = pick
    matplotlib.rcParams["axes.unicode_minus"] = False
    return pick is not None


def shade_rgb(grid, cls, hs_exag=1.5):
    import matplotlib.cm as cm
    from matplotlib.colors import LightSource, Normalize
    e = grid.elev
    hs = LightSource(azdeg=315, altdeg=42).hillshade(e, vert_exag=hs_exag, dx=grid.res, dy=grid.res)
    ec = cm.terrain(Normalize(e.min(), e.max())(e))[..., :3]
    rgb = 0.82 * CLS_RGB[cls] + 0.18 * ec
    return np.clip(rgb * (0.45 + 0.55 * hs[..., None]), 0, 1)


def draw_top(grid, cls, recs, wps, path, jp):
    import matplotlib.pyplot as plt
    from matplotlib.patches import Patch
    rgb = shade_rgb(grid, cls)
    xl, zt = grid.emin - grid.e0, grid.n0 - grid.nmax
    ext = (xl, xl + grid.w * grid.res, zt + grid.h * grid.res, zt)
    fig, ax = plt.subplots(figsize=(15, 9.2), dpi=110)
    ax.imshow(rgb, extent=ext, origin="upper", interpolation="bilinear")
    rx = [r["x"] for r in recs]
    rz = [r["z"] for r in recs]
    ax.plot(rx, rz, color="white", lw=4.5, solid_capstyle="round")
    ax.plot(rx, rz, color="#d6002a", lw=2.2, solid_capstyle="round")
    for k, w in enumerate(wps):
        ax.plot(w["x"], w["z"], "o", ms=7, mfc="#ffd400", mec="black", zorder=5)
        name = w["label"] if jp else w["name"]
        ax.annotate(f"{name}\n{w['elev']:.0f}m", (w["x"], w["z"]),
                    xytext=(16, -34) if k % 2 else (-100, 14), textcoords="offset points", fontsize=9,
                    arrowprops=dict(arrowstyle="-", color="black", lw=0.8),
                    bbox=dict(boxstyle="round,pad=0.2", fc="white", ec="gray", alpha=0.85), zorder=6)
    ax.set_xlim(ext[0], ext[1])
    ax.set_ylim(ext[2], ext[3])
    ax.set_xlabel("X (東 →) [m]" if jp else "X east [m]")
    ax.set_ylabel("Z (南 ↓) [m]" if jp else "Z south [m]")
    ax.set_title("上から見た図（標高・陰影・分類・ルート）" if jp else "Top view")
    names = CLS_NAMES if jp else CLS_NAMES_EN
    ax.legend(handles=[Patch(fc=CLS_RGB[k], ec="gray", label=names[k]) for k in range(4)]
              + [plt.Line2D([], [], color="#d6002a", lw=2, label="ルート" if jp else "Route")],
              loc="upper right", fontsize=9)
    bx, bz = ext[0] + 300, ext[2] - 250
    ax.plot([bx, bx + 1000], [bz, bz], color="black", lw=4)
    ax.text(bx + 500, bz - 60, "1 km", ha="center", va="bottom", fontsize=10,
            bbox=dict(fc="white", ec="none", alpha=0.7))
    ax.annotate("N", xy=(ext[1] - 300, ext[3] + 600), xytext=(ext[1] - 300, ext[3] + 1300),
                ha="center", fontsize=13, arrowprops=dict(arrowstyle="-|>", color="black"))
    fig.tight_layout()
    fig.savefig(path)
    plt.close(fig)


def draw_3d(grid, cls, recs, wps, path, jp, exag=2.0):
    import matplotlib.pyplot as plt
    s = max(1, int(round(max(grid.h, grid.w) / 260)))
    rgb = shade_rgb(grid, cls)[::s, ::s]
    e = grid.elev[::s, ::s]
    X, Zs = np.meshgrid(grid.xc()[::s], grid.zc()[::s])
    Y = -Zs
    fig = plt.figure(figsize=(15, 10), dpi=100)
    ax = fig.add_subplot(111, projection="3d")
    ax.plot_surface(X, Y, e, facecolors=rgb, rstride=1, cstride=1, linewidth=0,
                    antialiased=False, shade=False)
    xr, yr = np.ptp(X), np.ptp(Y)
    zr = max(float(np.ptp(e)), 1.0)
    ax.set_box_aspect((xr, yr, zr * exag))
    ax.view_init(elev=27, azim=225)
    ax.plot([r["x"] for r in recs], [-r["z"] for r in recs], [r["elev"] + 40 for r in recs],
            color="white", lw=9, zorder=9)
    ax.plot([r["x"] for r in recs], [-r["z"] for r in recs], [r["elev"] + 40 for r in recs],
            color="#d6002a", lw=5, zorder=10)
    for k, w in enumerate(wps):
        ax.scatter([w["x"]], [-w["z"]], [w["elev"] + 150], color="#ffd400", edgecolor="black", s=45, zorder=11)
        ax.text(w["x"], -w["z"], w["elev"] + 350 + 330 * (k % 3), w["label"] if jp else w["name"],
                fontsize=10, ha="center", zorder=12,
                bbox=dict(boxstyle="round,pad=0.2", fc="white", ec="gray", alpha=0.9))
    ax.set_axis_off()
    ax.set_title("南西から見た立体図（高さ%.0f倍）" % exag if jp else "SW view (z x%.0f)" % exag)
    fig.savefig(path, bbox_inches="tight")
    plt.close(fig)


def draw_profile(recs, widx, wps, path, jp):
    import matplotlib.pyplot as plt
    d = np.concatenate([[0], np.cumsum([math.hypot(b["x"] - a["x"], b["z"] - a["z"])
                                       for a, b in zip(recs[:-1], recs[1:])])])
    el = np.array([r["elev"] for r in recs])
    fig, ax = plt.subplots(figsize=(14, 5.5), dpi=110)
    ax.fill_between(d / 1000, el, el.min() - 100, color="#cfd8e3")
    ax.plot(d / 1000, el, color="#d6002a", lw=2)
    offs = [(8, 10), (-8, 34), (-8, 10), (-8, 34), (-8, 10), (-8, 34), (-8, 62), (-8, 10)]
    for n_, (k, w) in enumerate(zip(widx, wps)):
        ax.axvline(d[k] / 1000, color="gray", lw=0.6, ls=":")
        ax.plot(d[k] / 1000, el[k], "o", mfc="#ffd400", mec="black")
        ox, oy = offs[n_ % len(offs)]
        ax.annotate(f"{w['label'] if jp else w['name']}\n{el[k]:.0f}m", (d[k] / 1000, el[k]),
                    xytext=(ox, oy), textcoords="offset points", fontsize=9,
                    ha="left" if ox > 0 else "right",
                    bbox=dict(boxstyle="round,pad=0.2", fc="white", ec="gray", alpha=0.9),
                    arrowprops=dict(arrowstyle="-", color="gray", lw=0.6))
    ax.set_xlabel("水平距離 [km]" if jp else "Distance [km]")
    ax.set_ylabel("標高 [m]" if jp else "Elevation [m]")
    ax.set_title("ルート縦断図" if jp else "Route profile")
    ax.set_ylim(el.min() - 100, el.max() + 400)
    ax.set_xlim(0, d[-1] / 1000 * 1.02)
    ax.grid(alpha=0.3)
    fig.tight_layout()
    fig.savefig(path)
    plt.close(fig)
    return d


# ---------------------------------------------------------------- 全体

def correct_summit(grid, pts, radius=300.0, sigma=70.0):
    """30m DEM は山頂を低く丸めるので、山頂周辺を釣鐘形に持ち上げて想定標高に合わせる。"""
    s = pts[-1]
    E, N = grid.en_center()
    d2 = (E - s["e"]) ** 2 + (N - s["n"]) ** 2
    near = d2 <= radius ** 2
    k = np.argmax(np.where(near, grid.elev, -1e9))
    i, j = np.unravel_index(k, grid.elev.shape)
    lift = float(s["elev"]) - float(grid.elev[i, j])
    if lift > 0:
        d2p = (E - E[i, j]) ** 2 + (N - N[i, j]) ** 2
        grid.elev = grid.elev + lift * np.exp(-d2p / (2 * sigma ** 2))
    return lift


def process(grid, pts, cfg, out, tiles=True, mod_out=None):
    """grid(origin 未設定可) と pts(name,label,e,n,elev) から out/ 一式を作る。
    mod_out を渡すと MOD 用データ(everest_data 形式)も書く。"""
    out = Path(out)
    out.mkdir(parents=True, exist_ok=True)
    jp = setup_font()
    lift = correct_summit(grid, pts)
    ymax = check_y_limit(grid, cfg)

    labels = [p for p in pts if p.get("label_only")]
    pts = [p for p in pts if not p.get("label_only")]
    snapped = snap_points(grid, pts, cfg)
    grid.e0, grid.n0 = snapped[0]["e"], snapped[0]["n"]

    slope = slope_deg(grid)
    cls = classify(grid.elev, slope, cfg["classify"])
    cells, widx = compute_route(grid, slope, snapped, cfg)
    recs = route_records(grid, cells, cfg)
    wps = []
    for s, k in zip(snapped, widx):
        x, z = grid.xz_of(s["i"], s["j"])
        wps.append({"name": s["name"], "label": s["label"], "index": k, "x": round(x, 2),
                    "z": round(z, 2), "elev": round(s["elev"], 2),
                    "y": int(elev_to_y(s["elev"], cfg))})

    # 経由しない地点（バルコニー・南峰）はルート上に置く
    el = np.array([r["elev"] for r in recs])
    xs = np.array([r["x"] for r in recs]); zs = np.array([r["z"] for r in recs])
    ks = len(recs) - 1
    for p in labels:
        if p["label_only"] == "before_summit":
            hd = np.hypot(xs - xs[ks], zs - zs[ks])
            k = int(np.argmin(np.abs(hd - p.get("before_summit_m", 300))[:ks]))
        else:
            k = int(np.argmin(np.abs(el - p["elev"])))
        r = recs[k]
        wps.append({"name": p["name"], "label": p["label"], "index": k, "x": r["x"], "z": r["z"],
                    "elev": r["elev"], "y": r["y"]})
        snapped.append({"name": p["name"], "expected": p["elev"], "elev": r["elev"],
                        "diff": r["elev"] - p["elev"], "disp": 0.0})
    order = sorted(range(len(wps)), key=lambda i: wps[i]["index"])
    wps = [wps[i] for i in order]; snapped = [snapped[i] for i in order]
    widx = [w["index"] for w in wps]

    fn = make_height_fn(grid)
    steps, nwalk = walk_check(recs, fn, cfg)
    ntiles = write_tiles(grid, fn, out / "height1m", cfg) if tiles else 0
    mod = None
    import export_mod
    if mod_out is not None:
        mod = export_mod.export(grid, fn, cls, recs, wps, cfg, mod_out)

    (out / "route.json").write_text(json.dumps({
        "crs": cfg["crs"], "origin_utm": {"e": grid.e0, "n": grid.n0},
        "axes": "X=east, Z=south, origin=BC", "y_offset": cfg["world"]["y_offset"],
        "waypoints": wps, "points": recs}, ensure_ascii=False), encoding="utf-8")
    (out / "route_steps.json").write_text(json.dumps(
        {"count": len(steps), "steps": steps}, ensure_ascii=False, indent=1), encoding="utf-8")

    draw_top(grid, cls, recs, wps, out / "preview_top.png", jp)
    draw_3d(grid, cls, recs, wps, out / "preview_3d.png", jp)
    dist = draw_profile(recs, widx, wps, out / "profile.png", jp)

    el = np.array([r["elev"] for r in recs])
    ascent = float(np.clip(np.diff(el), 0, None).sum())
    summit = wps[-1]
    L = ["# 地形集計", "",
         f"- 範囲: 東西 {grid.w * grid.res:.0f} m × 南北 {grid.h * grid.res:.0f} m（{grid.res:.0f} m グリッド）",
         f"- 標高: 最低 {grid.elev.min():.1f} m / 最高 {grid.elev.max():.1f} m",
         f"- y の最大: {ymax}（上限 {cfg['world']['y_max']}）",
         f"- 山頂 y: {summit['y']}（標高 {summit['elev']:.1f} m、y = 標高 - {cfg['world']['y_offset']}）",
         f"- 原点(BC) UTM: E {grid.e0:.1f} / N {grid.n0:.1f}",
         f"- ルート: 水平距離 {dist[-1]:.0f} m / 登り合計 {ascent:.0f} m / 点数 {len(recs)}",
         f"- 段差>1 の箇所: {len(steps)}（1m 間隔の歩行セル {nwalk}）",
         *([] if mod is None else export_mod.stat_lines(mod)),
         f"- 山頂の補正: +{lift:.1f} m（30m データで丸まった分）",
         f"- 1m 高さタイル: {ntiles} 枚", "",
         "## 地点のスナップ結果", "",
         "| 地点 | 想定標高 | スナップ標高 | 差 | 移動 m | x | z | y |",
         "|---|---|---|---|---|---|---|---|"]
    for s, w in zip(snapped, wps):
        L.append(f"| {s['name']} | {s['expected']:.0f} | {s['elev']:.1f} | {s['diff']:+.1f} | "
                 f"{s['disp']:.0f} | {w['x']:.0f} | {w['z']:.0f} | {w['y']} |")
    cnt = np.bincount(cls.ravel(), minlength=4) / cls.size * 100
    L += ["", "## 分類の割合", ""] + [f"- {CLS_NAMES[k]}: {cnt[k]:.1f}%" for k in range(4)]
    (out / "stats.md").write_text("\n".join(L) + "\n", encoding="utf-8")
    return {"snapped": snapped, "waypoints": wps, "route": recs, "steps": steps, "ymax": ymax, "mod": mod,
            "origin": (grid.e0, grid.n0), "summit_xz": (wps[-1]["x"], wps[-1]["z"])}


def points_from_config(cfg):
    pts = []
    for p in cfg["points"]:
        e, n = latlon_to_utm(p["lat"], p["lon"], cfg["utm_zone"])
        q = dict(p)
        q["e"], q["n"] = float(e), float(n)
        pts.append(q)
    return pts


def main(argv):
    cfg = load_config()
    out = Path(argv[1]) if len(argv) > 1 else ROOT / "out"
    arr, tr = fetch_dem(cfg)
    grid = reproject_to_utm(arr, tr, cfg)
    mod_out = Path(argv[2]) if len(argv) > 2 else ROOT / "build" / "everest_data"
    pts = points_from_config(cfg)
    res = process(grid, pts, cfg, out, mod_out=mod_out)
    import far  # 遠景 far.bin（stats.md に追記）
    lines = far.run(cfg, pts, *res["origin"], mod_out, near_summit=res["summit_xz"])
    with open(out / "stats.md", "a", encoding="utf-8") as f:
        f.write("\n## 遠景\n\n" + "\n".join(lines) + "\n")


if __name__ == "__main__":
    main(sys.argv)
