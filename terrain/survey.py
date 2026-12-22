#!/usr/bin/env python3
"""名所の地形と長城の線を取得し、確認用の画像と report.json を作る（第1段階: 形の確認）。

使い方: python terrain/survey.py out
座標: X=東, Z=南（m）。原点は各区間の中心。DEM は rasterio で読む（CI のみ）。
"""
import heapq
import json
import math
import sys
import time
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent
R = 6371008.8


def load_config(path=None):
    return json.loads(Path(path or HERE / "config.json").read_text(encoding="utf-8"))


def dist(a, b):
    la, lb = math.radians(a[0]), math.radians(b[0])
    h = math.sin((lb - la) / 2) ** 2 + math.cos(la) * math.cos(lb) * math.sin(math.radians(b[1] - a[1]) / 2) ** 2
    return 2 * R * math.asin(math.sqrt(h))


class Local:
    """中心まわりの局所平面。(lat, lon) <-> (x 東, z 南) m"""

    def __init__(self, lat0, lon0):
        self.lat0, self.lon0 = lat0, lon0
        self.ky = math.radians(1) * R
        self.kx = self.ky * math.cos(math.radians(lat0))

    def xz(self, p):
        return (p[1] - self.lon0) * self.kx, (self.lat0 - p[0]) * self.ky

    def latlon(self, x, z):
        return self.lat0 - z / self.ky, self.lon0 + x / self.kx


def part_bbox(part, m):
    las, los = zip(part["start"], part["end"])
    return min(las) - m, min(los) - m, max(las) + m, max(los) + m


# ------------------------------------------------------------ OSM

def overpass(cfg, bbox):
    import requests
    b = ",".join(f"{v:.5f}" for v in bbox)
    q = f"""[out:json][timeout:120];(
way["barrier"="city_wall"]({b});
way["historic"~"^(citywalls|city_wall|fortification|castle_wall|wall)$"]({b});
way["name"~"长城|長城|Great Wall"]["highway"!~"."]["building"!~"."]({b});
relation["name"~"长城|長城|Great Wall"]["boundary"!~"."]({b});
);way(r)->.m;(._;.m;);out tags geom({b});"""
    q = q.replace(");way(r)->.m;(._;.m;);", ")->.a;way(r.a)->.m;(way.a;way.m;);")
    err = None
    for k in range(6):
        url = cfg["overpass"][k % len(cfg["overpass"])]
        try:
            r = requests.post(url, data={"data": q}, timeout=180, headers={"User-Agent": "great-wall-survey/0.1"})
            r.raise_for_status()
            j = r.json()
            if j.get("remark"):
                raise RuntimeError(j["remark"])
            return j
        except Exception as e:  # 混雑時は別サーバーへ
            err = e
            time.sleep(10 * (k + 1))
    raise RuntimeError(f"Overpass 失敗: {err}")


def is_wall(e):
    """名前に長城と付くだけの道路・駐車場・観光区域の外周を除く。"""
    t = e.get("tags", {})
    v = {t.get(k + x) for k in ("", "was:") for x in ("barrier", "historic")}  # was: は崩れて途切れた区間
    return bool(v & {"city_wall", "wall", "citywalls"})


def ways_of(js):
    """out geom(bbox) は範囲外の点が null になるので、そこで線を切る。"""
    out = []
    for e in js.get("elements", []):
        if e.get("type") != "way" or not is_wall(e):
            continue
        cur = []
        for g in e.get("geometry", []) + [None]:
            if g is None:
                if len(cur) > 1:
                    out.append(cur)
                cur = []
            else:
                cur.append((g["lat"], g["lon"]))
    return out


# ------------------------------------------------------------ 壁の線をつなぐ

def build_graph(ways, gap_m, gap_cost):
    pts, idx, adj = [], {}, {}

    def node(p):
        k = (round(p[0], 6), round(p[1], 6))
        if k not in idx:
            idx[k] = len(pts)
            pts.append(k)
            adj[idx[k]] = []
        return idx[k]

    ends = set()
    for w in ways:
        ns = [node(p) for p in w]
        for a, b in zip(ns, ns[1:]):
            if a != b:
                d = dist(pts[a], pts[b])
                adj[a].append((b, d, d, False))
                adj[b].append((a, d, d, False))
        ends.update((ns[0], ns[-1]))
    if pts:
        loc = Local(*np.mean(pts, axis=0))
        xy = np.array([loc.xz(p) for p in pts])
        for a in ends:  # 切れ目は、線の端から近い点へ割高の橋をかける
            d = np.hypot(*(xy - xy[a]).T)
            for b in np.nonzero(d <= gap_m)[0]:
                b = int(b)
                if b != a:
                    dd = float(d[b])
                    adj[a].append((b, dd * gap_cost + 1, dd, True))
                    adj[b].append((a, dd * gap_cost + 1, dd, True))
    return pts, adj


def shortest(adj, s, t):
    best, prev, pq = {s: 0.0}, {}, [(0.0, s)]
    while pq:
        c, u = heapq.heappop(pq)
        if u == t:
            break
        if c > best[u]:
            continue
        for v, w, d, g in adj[u]:
            nc = c + w
            if nc < best.get(v, math.inf):
                best[v] = nc
                prev[v] = (u, d, g)
                heapq.heappush(pq, (nc, v))
    if t not in best:
        return None
    path, edges, u = [t], [], t
    while u != s:
        u, d, g = prev[u]
        path.append(u)
        edges.append((d, g))
    return path[::-1], edges[::-1]


def reachable(adj, s):
    seen, st = {s}, [s]
    while st:
        for v, *_ in adj[st.pop()]:
            if v not in seen:
                seen.add(v)
                st.append(v)
    return seen


def trace(ways, part, cfg):
    """start に最も近い点から end 方向へ、必要な長さだけ切り出す。
    anchor が "end" なら end で終わるように、出発側を切り詰める。"""
    if part.get("anchor") == "end":
        tr = trace(ways, {**part, "anchor": "start", "start": part["end"], "end": part["start"]}, cfg)
        if tr:
            tr["line"].reverse()
            tr["snap_start"], tr["snap_end"] = tr["snap_end"], tr["snap_start"]
        return tr
    pts, adj = build_graph(ways, cfg["gap_m"], cfg["gap_cost"])
    if not pts:
        return None
    s = min(range(len(pts)), key=lambda i: dist(pts[i], part["start"]))
    t = min(reachable(adj, s), key=lambda i: dist(pts[i], part["end"]))
    path, edges = shortest(adj, s, t)
    avail = sum(d for d, _ in edges)
    line, left, gap = [pts[path[0]]], float(part["blocks"]), 0.0
    for (d, g), a, b in zip(edges, path, path[1:]):
        if left <= 1e-6:  # 端数が残ると次の点まで飛ぶ
            break
        f = min(1.0, left / d) if d else 1.0
        pa, pb = pts[a], pts[b]
        line.append((pa[0] + (pb[0] - pa[0]) * f, pa[1] + (pb[1] - pa[1]) * f))
        gap += d * f if g else 0
        left -= d * f
    return {"line": line, "length": part["blocks"] - max(left, 0), "available": avail, "gap": gap,
            "snap_start": dist(pts[s], part["start"]), "snap_end": dist(pts[t], part["end"])}


def resample(xz, step=1.0):
    xz = np.asarray(xz, float)
    s = np.concatenate([[0], np.cumsum(np.hypot(*np.diff(xz, axis=0).T))])
    keep = np.concatenate([[True], np.diff(s) > 0])
    u = np.arange(0, s[-1] + 1e-9, step)
    return u, np.stack([np.interp(u, s[keep], xz[keep, k]) for k in (0, 1)], 1)


# ------------------------------------------------------------ DEM

def tiles(bbox):
    return [f"{'N' if la >= 0 else 'S'}{abs(la):02d}_00_{'E' if lo >= 0 else 'W'}{abs(lo):03d}_00"
            for la in range(math.floor(bbox[0]), math.floor(bbox[2]) + 1)
            for lo in range(math.floor(bbox[1]), math.floor(bbox[3]) + 1)]


def fill_gaps(a, nodata=-9999, limit=0.02):
    """タイルの継ぎ目に出る細い欠けを最寄りの値で埋める。広い欠けは異常として止める。"""
    from scipy.ndimage import distance_transform_edt
    bad = ~np.isfinite(a) | (a == nodata)
    if not bad.any():
        return a
    if bad.mean() > limit:
        raise RuntimeError(f"DEM の欠けが広い ({bad.mean() * 100:.1f}%)")
    print(f"DEM の欠け {int(bad.sum())} 画素を補完", flush=True)
    i, j = distance_transform_edt(bad, return_distances=False, return_indices=True)
    return a[i, j]


def fetch_dem(cfg, bbox):
    """戻り: (標高, 北西端セル中心の lat, lon, dlat, dlon)"""
    import rasterio
    from rasterio.merge import merge
    with rasterio.Env(GDAL_DISABLE_READDIR_ON_OPEN="EMPTY_DIR", GDAL_HTTP_MAX_RETRY=5, GDAL_HTTP_RETRY_DELAY=3):
        src = [rasterio.open(cfg["dem_url"].format(tile=t)) for t in tiles(bbox)]
        try:
            a, tr = merge(src, bounds=(bbox[1], bbox[0], bbox[3], bbox[2]), nodata=-9999, dtype="float32")
        finally:
            for s in src:
                s.close()
    a = fill_gaps(a[0].astype(float))
    return a, tr.f + tr.e / 2, tr.c + tr.a / 2, tr.e, tr.a


def sample(dem, lat, lon):
    from scipy.ndimage import map_coordinates
    a, la0, lo0, dla, dlo = dem
    return map_coordinates(a, [(np.asarray(lat) - la0) / dla, (np.asarray(lon) - lo0) / dlo], order=1, mode="nearest")


# ------------------------------------------------------------ 集計と画像

def analyze(tr, dem, loc):
    u, xz = resample([loc.xz(p) for p in tr["line"]])
    h = sample(dem, *loc.latlon(xz[:, 0], xz[:, 1]))
    k = 10  # 30m データなので 10m 幅で傾きを見る
    g = np.abs(h[k:] - h[:-k]) / k if len(h) > k else np.zeros(1)
    up = np.diff(h[::k])
    return u, xz, h, {
        "elev_min": round(float(h.min()), 1), "elev_max": round(float(h.max()), 1),
        "climb": round(float(up[up > 0].sum()), 1), "descent": round(float(-up[up < 0].sum()), 1),
        "slope_max_deg": round(math.degrees(math.atan(float(g.max()))), 1),
        "steeper_than_45_pct": round(float((g > 1).mean() * 100), 2)}


def setup_mpl():
    import matplotlib
    matplotlib.use("Agg")
    import matplotlib.pyplot as plt
    from matplotlib import font_manager
    have = {f.name for f in font_manager.fontManager.ttflist}
    for n in ("Noto Sans CJK JP", "Noto Sans JP", "IPAGothic", "IPAexGothic", "WenQuanYi Zen Hei"):
        if n in have:
            plt.rcParams["font.family"] = n
            break
    plt.rcParams["axes.unicode_minus"] = False
    return plt


def draw_part(path, part, ways, tr, dem, loc, u, xz, h):
    plt = setup_mpl()
    from matplotlib.colors import LightSource
    pad = 700
    x0, x1 = xz[:, 0].min() - pad, xz[:, 0].max() + pad
    z0, z1 = xz[:, 1].min() - pad, xz[:, 1].max() + pad
    step = max(5.0, max(x1 - x0, z1 - z0) / 1200)
    X, Z = np.meshgrid(np.arange(x0, x1, step), np.arange(z0, z1, step))
    H = sample(dem, *loc.latlon(X, Z))
    rgb = LightSource(315, 45).shade(H, plt.cm.gist_earth, blend_mode="soft", dx=step, dy=step,
                                     vmin=H.min() - (np.ptp(H) + 20) * .4, vmax=H.max() + (np.ptp(H) + 20) * .3)
    fig, (a, b) = plt.subplots(2, 1, figsize=(12, 13), height_ratios=[3, 1])
    a.imshow(rgb, extent=(x0, x1, z1, z0))
    for w in ways:
        q = np.array([loc.xz(p) for p in w])
        a.plot(q[:, 0], q[:, 1], color="black", lw=.8)
    a.plot(xz[:, 0], xz[:, 1], color="#d62718", lw=2.4)
    a.plot(*xz[0], "o", color="white", mec="black", ms=9)
    a.annotate("出発", xz[0], xytext=(8, 8), textcoords="offset points", fontsize=12,
               bbox=dict(fc="white", ec="none", alpha=.8, pad=2))
    a.set(xlim=(x0, x1), ylim=(z1, z0), xlabel="東西 (ブロック)", ylabel="南北 (ブロック、下が南)")
    a.set_title(f"{part['label']}  赤={tr['length']:,.0f}ブロックの道  黒=地図にある長城の線", fontsize=15)
    b.fill_between(u, h, h.min() - 5, color="#9db58a")
    b.plot(u, h, color="#d62718")
    b.set(xlim=(0, max(u[-1], 1)), xlabel="歩いた距離 (ブロック)", ylabel="標高 (m)")
    b.set_title("道の高さの変化", fontsize=12)
    fig.tight_layout()
    fig.savefig(path, dpi=90)
    plt.close(fig)


def travel(cfg):
    """移動区間: 名所の間を経由点で結んだ折れ線の長さに比例してブロック数を配る。"""
    P = cfg["places"]
    legs = []
    for a, b, via in zip(P, P[1:], cfg["legs"]):
        q = [a["parts"][-1]["end"], *via, b["parts"][0]["start"]]
        legs.append({"from": a["label"], "to": b["label"], "points": q,
                     "km": sum(dist(i, j) for i, j in zip(q, q[1:])) / 1000})
    total = sum(l["km"] for l in legs)
    for l in legs:
        l["blocks"] = round(cfg["travel_blocks"] * l["km"] / total)
        l["km"] = round(l["km"], 1)
    return legs, total, total * 1000 / cfg["travel_blocks"]


def draw_overview(path, cfg, legs, scale):
    plt = setup_mpl()
    fig, a = plt.subplots(figsize=(16, 7))
    for l in legs:
        q = np.array(l["points"])
        a.plot(q[:, 1], q[:, 0], color="#888888", lw=2)
        i = len(q) // 2
        m = (q[i - 1] + q[i]) / 2
        a.annotate(f"{l['blocks']:,}", (m[1], m[0]), color="#555555", fontsize=10, ha="center",
                   xytext=(0, -16), textcoords="offset points")
    for i, p in enumerate(cfg["places"]):
        la, lo = p["parts"][0]["start"]
        a.plot(lo, la, "o", color="#d62718", ms=9)
        a.annotate(f"{i + 1} {p['label']}\n{p['blocks']:,}", (lo, la), fontsize=11, ha="center",
                   xytext=(0, [14, 44, -48][i % 3]), textcoords="offset points",
                   arrowprops=dict(arrowstyle="-", color="#aaaaaa"))
    a.set_aspect(1 / math.cos(math.radians(39.5)))
    a.margins(.06, .3)
    a.set(xlabel="東経", ylabel="北緯")
    a.set_title(f"全体の経路  合計{cfg['total_blocks']:,}ブロック  赤=名所（実物大） 灰=移動区間（約1/{scale:.0f}、概略の線）", fontsize=14)
    fig.tight_layout()
    fig.savefig(path, dpi=90)
    plt.close(fig)


def validate(cfg):
    P = cfg["places"]
    for p in P:
        if sum(q["blocks"] for q in p["parts"]) != p["blocks"]:
            raise ValueError(f"{p['label']}: parts の合計が合わない")
    if sum(p["blocks"] for p in P) + cfg["travel_blocks"] != cfg["total_blocks"]:
        raise ValueError("合計ブロック数が合わない")
    if len(cfg["legs"]) != len(P) - 1:
        raise ValueError("legs の数が合わない")


def main(out):
    cfg = load_config()
    validate(cfg)
    out = Path(out)
    (out / "osm").mkdir(parents=True, exist_ok=True)
    legs, km, scale = travel(cfg)
    draw_overview(out / "00_overview.png", cfg, legs, scale)
    rep = {"total_blocks": cfg["total_blocks"], "travel_km": round(km), "travel_scale": round(scale, 1),
           "walk_min": round(cfg["total_blocks"] / cfg["walk_speed"] / 60),
           "sprint_min": round(cfg["total_blocks"] / cfg["sprint_speed"] / 60),
           "legs": [{k: v for k, v in l.items() if k != "points"} for l in legs], "parts": []}
    n = 0
    for p in cfg["places"]:
        for part in p["parts"]:
            n += 1
            r = {"id": part["id"], "label": part["label"], "target": part["blocks"], "warnings": []}
            rep["parts"].append(r)
            try:  # 1か所の失敗で残りを止めない
                bbox = part_bbox(part, cfg["margin_deg"])
                cache = HERE / "osm" / f"{part['id']}.json"  # 混雑するので取得済みの線を使う。範囲を変えたら消す
                js = json.loads(cache.read_text(encoding="utf-8")) if cache.exists() else overpass(cfg, bbox)
                (out / "osm" / f"{part['id']}.json").write_text(json.dumps(js, ensure_ascii=False), encoding="utf-8")
                ways = ways_of(js)
                r["osm_ways"] = len(ways)
                tr = trace(ways, part, cfg)
                if tr is None or len(tr["line"]) < 2:
                    r["warnings"].append("地図に長城の線が無い")
                    continue
                for k in ("length", "available", "gap", "snap_start", "snap_end"):
                    r[k] = round(tr[k], 1)
                if tr["length"] < part["blocks"] - 1:
                    r["warnings"].append(f"長さ不足 {part['blocks'] - tr['length']:.0f}m")
                k, n1 = ("snap_end", "終点") if part.get("anchor") == "end" else ("snap_start", "出発点")
                if tr[k] > cfg["snap_warn_m"]:
                    r["warnings"].append(f"{n1}が目安から {tr[k]:.0f}m ずれた")
                if tr["gap"] > 0:
                    r["warnings"].append(f"線の切れ目を {tr['gap']:.0f}m 補った")
                dem = fetch_dem(cfg, bbox)
                loc = Local((bbox[0] + bbox[2]) / 2, (bbox[1] + bbox[3]) / 2)
                u, xz, h, st = analyze(tr, dem, loc)
                r.update(st)
                draw_part(out / f"{n:02d}_{part['id']}.png", part, ways, tr, dem, loc, u, xz, h)
            except Exception as e:
                r["warnings"].append(f"失敗: {type(e).__name__}: {e}")
            print(r["label"], r.get("length"), r["warnings"], flush=True)
    (out / "report.json").write_text(json.dumps(rep, ensure_ascii=False, indent=1), encoding="utf-8")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "out")
