#!/usr/bin/env python3
"""世界データを作る: python terrain/world.py <gw_data出力先> <画像出力先> [--fake]
名所=本物の標高(1ブロック=1m, Y=標高)、間=生成した起伏。形式は CONTRACT.md。--fake は通信なしの作り物の標高。"""
import gzip
import json
import math
import sys
from pathlib import Path

import numpy as np
from scipy.ndimage import distance_transform_edt, gaussian_filter, gaussian_filter1d, label, map_coordinates
from scipy.spatial import cKDTree

import survey as S

NONE = -32768
REGIONS = ["yan", "loess", "arid", "steppe", "gobi"]
GRASS, ROCK, LOESS, SAND, SEABED, DRY = range(6)
SOIL = {"yan": GRASS, "loess": LOESS, "arid": LOESS, "steppe": DRY, "gobi": SAND}


def smooth01(t):
    t = np.clip(t, 0, 1)
    return t * t * (3 - 2 * t)


def bilinear(a, x0, z0, cell, x, z):
    return map_coordinates(a, [(np.asarray(z) - z0) / cell, (np.asarray(x) - x0) / cell], order=1, mode="nearest")


def noise(shape, cell, wave, rng):
    """波長 wave ブロックの滑らかな乱数場（-1〜1 程度）。"""
    n = [int(s * cell / wave) + 4 for s in shape]
    g = rng.standard_normal(n)
    zz = np.arange(shape[0]) * cell / wave + 1
    xx = np.arange(shape[1]) * cell / wave + 1
    from scipy.ndimage import spline_filter
    f = spline_filter(g, order=3)
    out = np.empty(shape, np.float32)
    for a in range(0, shape[0], 256):
        Z, X = np.meshgrid(zz[a:a + 256], xx, indexing="ij")
        out[a:a + 256] = map_coordinates(f, [Z, X], order=3, prefilter=False, mode="nearest")
    return out * 0.7


# ------------------------------------------------------------ 道

def smooth_line(xz, sigma=3.0):
    u, p = S.resample(xz)
    q = np.stack([gaussian_filter1d(p[:, k], sigma, mode="nearest") for k in (0, 1)], 1)
    q[0], q[-1] = p[0], p[-1]
    return S.resample(q)[1]


def bearing(a, b):
    """a→b の世界座標での向き (東, 南)。"""
    v = np.array([(b[1] - a[1]) * math.cos(math.radians((a[0] + b[0]) / 2)), a[0] - b[0]])
    return v / np.hypot(*v)


def layout(cfg):
    """なめらかにすると少し縮むので、その分を移動区間に足して合計を合わせる。"""
    extra = 0.0
    for _ in range(4):
        r = _layout(cfg, extra)
        extra += cfg["total_blocks"] - (len(r[2]) - 1)
    return r


def _layout(cfg, extra):
    """各名所の本物の線を平行移動だけで並べ、間を曲線でつなぐ。"""
    W = cfg["world"]
    parts = []
    for pl in cfg["places"]:
        for q in pl["parts"]:
            js = json.loads((S.HERE / "osm" / f"{q['id']}.json").read_text(encoding="utf-8"))
            tr = S.trace(S.ways_of(js), q, cfg)
            la = [p[0] for p in tr["line"]]
            lo = [p[1] for p in tr["line"]]
            loc = S.Local((min(la) + max(la)) / 2, (min(lo) + max(lo)) / 2)
            parts.append({"cfg": q, "place": pl["label"], "loc": loc, "ll": (tr["line"][0], tr["line"][-1]),
                          "xz": smooth_line([loc.xz(p) for p in tr["line"]])})
    km, inner = [], []
    k = 0
    for i, pl in enumerate(cfg["places"]):
        for _ in pl["parts"][1:]:
            inner.append(k)
            k += 1
        k += 1
    legs = iter(S.travel(cfg)[0])
    for i in range(len(parts) - 1):
        km.append(0 if i in inner else next(legs)["km"])
    used = sum(len(p["xz"]) - 1 for p in parts)
    rest = cfg["total_blocks"] + extra - used - sum(W["inner_legs"][parts[i]["cfg"]["id"]]["blocks"] for i in inner)
    leg_len = [W["inner_legs"][parts[i]["cfg"]["id"]]["blocks"] if i in inner else rest * km[i] / sum(km) for i in range(len(km))]

    def leg(d, L, i):
        n = np.array([-d[1], d[0]])
        t = np.linspace(0, 1, 400)[:, None]
        waves = max(1, round(L / 900))
        env = np.sin(np.pi * t) ** 2 if L > 1000 else 0 * t
        def curve(D):
            return D * t * d + n * env * (D * W["wiggle"] / waves ** .5 * np.sin(2 * np.pi * waves * t + i))
        lo, hi = L * .5, L
        for _ in range(40):
            m = (lo + hi) / 2
            if np.hypot(*np.diff(curve(m), axis=0).T).sum() > L:
                hi = m
            else:
                lo = m
        return curve(lo)

    pos, line, segs, s = np.zeros(2), [], [], 0
    for i, p in enumerate(parts):
        p["off"] = pos - p["xz"][0]
        w = p["xz"] + p["off"]
        line.append(w)
        p["world"] = w
        segs.append(["part", i, s, s + len(w) - 1])
        s += len(w) - 1
        pos = w[-1]
        if i < len(leg_len):
            v = W["inner_legs"].get(p["cfg"]["id"], {}).get("dir")
            v = np.array(v) if v else bearing(p["ll"][1], parts[i + 1]["ll"][0])
            g = leg(v, leg_len[i], i)
            line.append((pos + g)[1:])
            segs.append(["leg", i, s, s + round(leg_len[i])])
            s += round(leg_len[i])
            pos = pos + g[-1]
    xz = smooth_line(np.concatenate(line), 2.0)
    f = (len(xz) - 1) / segs[-1][3]
    for g in segs:
        g[2], g[3] = round(g[2] * f), round(g[3] * f)
    return parts, segs, xz


def check_layout(xz):
    """道が自分自身に近づきすぎないか（同じ所を2度通らない）。"""
    q = xz[::20]
    t = cKDTree(q)
    bad = [(i * 20, j * 20) for i, j in t.query_pairs(120) if abs(i - j) * 20 > 1200]
    return bad


# ------------------------------------------------------------ 地形

def fake_dem(bbox, seed):
    la = np.arange(bbox[2], bbox[0], -1 / 3600)
    lo = np.arange(bbox[1], bbox[3], 1 / 3600)
    r = np.random.default_rng(seed)
    a = 500 + 90 * noise((len(la), len(lo)), 30, 1200, r) + 30 * noise((len(la), len(lo)), 30, 400, r)
    if seed == 0:
        a = np.where(np.arange(len(lo)) > len(lo) * .55, 0, a * .03 + 1)
    return a.astype(float), la[0], lo[0], -1 / 3600, 1 / 3600


def water_mask(a):
    """DEM では水面が完全に平らに均されている。広い平らな所を水とみなす。"""
    f = np.zeros(a.shape, bool)
    d = (np.abs(a[1:, 1:] - a[:-1, 1:]) < 1e-3) & (np.abs(a[1:, 1:] - a[1:, :-1]) < 1e-3)
    f[1:, 1:] = d
    lab, n = label(f)
    if n:
        big = np.bincount(lab.ravel()) >= 60
        big[0] = False
        f = big[lab]
    return f


def build(cfg, fake=False, log=print):
    W = cfg["world"]
    cell = W["cell"]
    parts, segs, xz = layout(cfg)
    bad = check_layout(xz)
    log(f"道 {len(xz) - 1} ブロック, 接近 {len(bad)} 組")
    lo = np.floor((xz.min(0) - W["margin"]) / cell) * cell
    hi = np.ceil((xz.max(0) + W["margin"]) / cell) * cell
    hi[0] = np.ceil((xz[0, 0] + 5000) / cell) * cell  # 東は海を広く
    hi[0] = max(hi[0], np.ceil((xz[:, 0].max() + W["margin"]) / cell) * cell)
    w, h = (((hi - lo) / cell).astype(int) + 1).tolist()
    x0, z0 = int(lo[0]), int(lo[1])
    X = x0 + np.arange(w) * cell
    Z = z0 + np.arange(h) * cell
    log(f"格子 {w}x{h} 原点 {x0},{z0}")
    shape = (h, w)

    H = np.zeros(shape, np.float32)      # 名所の標高の重み付き和
    Q = np.zeros(shape, np.float32)
    F = np.zeros(shape, np.float32)      # 名所の効き 0..1
    WM = np.zeros(shape, np.float32)     # 水の重み
    WL = np.full(shape, np.nan, np.float32)
    ends = {}
    for i, p in enumerate(parts):
        r1, r2 = p["cfg"].get("r1", W["r1"]), p["cfg"].get("r2", W["r2"])
        a, b = p["world"].min(0) - r2, p["world"].max(0) + r2
        i0, i1 = np.clip([(a[0] - x0) // cell, (b[0] - x0) // cell + 2], 0, w).astype(int)
        j0, j1 = np.clip([(a[1] - z0) // cell, (b[1] - z0) // cell + 2], 0, h).astype(int)
        gx, gz = np.meshgrid(X[i0:i1], Z[j0:j1])
        d = cKDTree(p["world"][::4]).query(np.stack([gx, gz], -1).reshape(-1, 2), workers=-1)[0].reshape(gx.shape)
        f = 1 - smooth01((d - r1) / (r2 - r1))
        q = f * (20 / (d + 20)) ** 4 + f * 1e-9
        la, lon = p["loc"].latlon(gx - p["off"][0], gz - p["off"][1])
        bbox = (la.min() - .002, lon.min() - .002, la.max() + .002, lon.max() + .002)
        dem = fake_dem(bbox, i) if fake else S.fetch_dem(cfg, bbox)
        wm = water_mask(dem[0])
        co = [(la - dem[1]) / dem[3], (lon - dem[2]) / dem[4]]
        e = map_coordinates(dem[0], co, order=3, mode="nearest")
        lin = map_coordinates(dem[0], co, order=1, mode="nearest")
        wv = map_coordinates(gaussian_filter(wm.astype(float), .6), co, order=1, mode="nearest")
        e = np.where(wv > .02, lin, e)  # 水際で3次補間が波打つのを防ぐ
        sl = np.s_[j0:j1, i0:i1]
        own = q > Q[sl]
        H[sl] += e * q
        Q[sl] += q
        F[sl] = np.maximum(F[sl], f)
        WM[sl] = np.where(own, wv * (f > .5), WM[sl])
        lev = np.where(wm, dem[0], np.nan)
        if wm.any():
            jj, ii = distance_transform_edt(~wm, return_distances=False, return_indices=True)
            lv = map_coordinates(lev[jj, ii], co, order=0, mode="nearest")
            WL[sl] = np.where(own & (wv > .5), lv, WL[sl])
        t = p["world"][[0, -1]]
        tl = p["loc"].latlon(t[:, 0] - p["off"][0], t[:, 1] - p["off"][1])
        ends[i] = S.sample(dem, *tl)
        log(f"{p['cfg']['label']}: 標高 {e.min():.0f}〜{e.max():.0f} 水 {float((wv > .5).mean()) * 100:.1f}%")

    # 間の地形: 前後の標高を道なりにつなぎ、その地域の本物の起伏（大きなうねりを引いたもの）を足す
    n = len(xz)
    trend = np.zeros(n)
    reg = np.zeros((n, len(REGIONS)))
    for kind, i, a, b in segs:
        t = np.linspace(0, 1, b - a + 1)
        if kind == "part":
            v, r0, r1_ = ends[i], parts[i]["cfg"]["region"], parts[i]["cfg"]["region"]
        else:
            v, r0, r1_ = (ends[i][1], ends[i + 1][0]), parts[i]["cfg"]["region"], parts[i + 1]["cfg"]["region"]
        m = smooth01(t)
        trend[a:b + 1] = v[0] + (v[1] - v[0]) * m
        reg[a:b + 1] = 0
        reg[a:b + 1, REGIONS.index(r0)] += 1 - m
        reg[a:b + 1, REGIONS.index(r1_)] += m
    ks = np.arange(0, n, 60)
    tree = cKDTree(xz[ks])
    T, D = np.empty(shape, np.float32), np.empty(shape, np.float32)
    RW = np.empty((len(REGIONS),) + shape, np.float32)
    for a in range(0, h, 128):
        gx, gz = np.meshgrid(X, Z[a:a + 128])
        d, k = tree.query(np.stack([gx, gz], -1).reshape(-1, 2), k=24, workers=-1)
        q = (1 / (d + 60)) ** 3
        q /= q.sum(1, keepdims=True)
        T[a:a + 128] = (trend[ks][k] * q).sum(1).reshape(gx.shape)
        RW[:, a:a + 128] = np.einsum("ijk,ij->ki", reg[ks][k], q).reshape((len(REGIONS),) + gx.shape)
        D[a:a + 128] = d[:, 0].reshape(gx.shape)
    T = gaussian_filter(T, 20)
    rel = np.zeros(shape, np.float32)
    for k, name in enumerate(REGIONS):
        RW[k] = gaussian_filter(RW[k], 40)
        cx = np.nonzero((RW[k] > .01).any(0))[0]
        if not len(cx):
            continue
        i0, i1 = cx[0], cx[-1] + 1
        lat, lon, gain = W["relief"][name]
        loc = S.Local(lat, lon)
        gx, gz = np.meshgrid(X[i0:i1] - (X[i0] + X[i1 - 1]) / 2, Z - (Z[0] + Z[-1]) / 2)
        la, lo_ = loc.latlon(gx, gz)
        bbox = (la.min() - .002, lo_.min() - .002, la.max() + .002, lo_.max() + .002)
        dem = fake_dem(bbox, 50 + k) if fake else S.fetch_dem(cfg, bbox)
        e = map_coordinates(dem[0], [(la - dem[1]) / dem[3], (lo_ - dem[2]) / dem[4]], order=3, mode="nearest")
        rel[:, i0:i1] += RW[k][:, i0:i1] * gain * (e - gaussian_filter(e, 220))
        log(f"起伏 {name}: ±{np.abs(e - gaussian_filter(e, 220)).max() * gain:.0f}")
    RG = RW.argmax(0)
    n3 = noise(shape, cell, 170, np.random.default_rng(1368))
    near = 1 - smooth01((D - 60) / 700)  # 道のそばは起伏を抑える
    base = np.maximum(T + rel * (1 - .5 * near), 3 + n3)
    E = np.where(Q > 0, H / np.maximum(Q, 1e-30), 0) * F + base * (1 - F)
    # 水: 岸からの距離で底を下げる
    wet = (WM > .5) & np.isfinite(WL)
    depth = np.clip(distance_transform_edt(wet) * cell * .12, 0, 14)
    water = np.where(wet, WL, np.nan)
    E = np.where(wet, np.minimum(E, WL) - 1 - depth, np.where((WM > .02) & np.isfinite(WM), np.maximum(E, .3), E))
    E = np.clip(E, W["y_min"] + 8, W["y_min"] + W["height"] - 120)

    E = ease_legs(E, wet, water, segs, xz, x0, z0, cell)
    gz_, gx_ = np.gradient(E, cell)
    slope = np.hypot(gx_, gz_)
    soil = np.array([SOIL[r] for r in REGIONS], np.uint8)[RG]
    lim = np.array([1.0, .85, .7, .7, .55])[RG]
    cls = np.where(slope > lim + n3 * .12, ROCK, soil).astype(np.uint8)
    shore = distance_transform_edt(~wet) * cell if wet.any() else np.full(shape, 1e9)
    cls[(shore < 45) & (E < 6) & (soil == GRASS)] = SAND
    cls[wet] = SEABED

    route = make_route(cfg, parts, segs, xz, E, np.where(wet, np.nan_to_num(water), E), x0, z0)
    return dict(cfg=cfg, parts=parts, segs=segs, xz=xz, E=E, cls=cls, water=water, x0=x0, z0=z0, w=w, h=h, bad=bad, region=RG, **route)


def ease_legs(E, wet, water, segs, xz, x0, z0, cell):
    """移動区間だけ、道沿いの急な段差をならす（名所の本物の地形は変えない）。"""
    n = len(xz)
    top = np.where(wet, np.nan_to_num(water), E)
    g = bilinear(top, x0, z0, cell, xz[:, 0], xz[:, 1])
    m = np.zeros(n)
    for kind, _, a, b in segs:
        if kind == "leg":
            s = np.arange(a, b + 1)
            m[a:b + 1] = smooth01(np.minimum(s - a, b - s) / 80)
    t = gaussian_filter1d(g, 45)
    onw = bilinear(wet.astype(np.float32), x0, z0, cell, xz[:, 0], xz[:, 1]) > .01
    t = np.where(onw, g, t)  # 水面の高さはそのまま基準にする
    t = -limit_slope(-t, .55)  # 断崖は斜面に切り開く
    d = (gaussian_filter1d(t, 12) - g) * m
    dist_, k = cKDTree(xz[::4]).query(np.stack(np.meshgrid(x0 + np.arange(E.shape[1]) * cell, z0 + np.arange(E.shape[0]) * cell), -1).reshape(-1, 2),
                                      distance_upper_bound=260, workers=-1)
    dist_, k = dist_.reshape(E.shape), k.reshape(E.shape)
    ok = np.isfinite(dist_)
    add = np.zeros(E.shape, np.float32)
    add[ok] = d[::4][k[ok]] * (1 - smooth01((dist_[ok] - 20) / 240))
    add = np.where(ok, gaussian_filter(add, 1.0), 0)
    out = np.where(wet, E, E + add)
    if not wet.any():
        return out
    far_, idx = distance_transform_edt(~wet, return_indices=True)
    level = np.nan_to_num(water)[tuple(idx)]
    edge = ok & ~wet & (far_ < 4)  # 岸が水面より下がらないように
    return np.where(edge, np.maximum(out, np.minimum(E, level + .6)), out)


# ------------------------------------------------------------ 壁の床

def limit_slope(v, m):
    """v 以上で、傾きが m 以下になる最小の線。"""
    v = v.copy()
    i = np.arange(len(v)) * m
    a = np.maximum.accumulate(v + i) - i
    b = np.maximum.accumulate((v - i)[::-1])[::-1] + i
    return np.maximum(a, b)


def make_route(cfg, parts, segs, xz, E, top, x0, z0):
    W, n = cfg["world"], len(xz)
    style, ruin = np.zeros(n, np.uint8), np.zeros(n)
    last = None
    for kind, i, a, b in segs:
        if kind == "part":
            for st in parts[i]["cfg"]["styles"]:
                style[min(a + st[0], b):b + 1] = st[1]
                ruin[min(a + st[0], b):b + 1] = st[2]
        else:
            s0, s1 = parts[i]["cfg"]["styles"][-1][1], parts[i + 1]["cfg"]["styles"][0][1]
            m = (a + b) // 2
            short = b - a < 1000
            style[a:m] = s0 if short else (2 if s0 == 2 else 1)
            style[m:b + 1] = s1 if short else (2 if s1 == 2 else 1)
            ruin[a:b + 1] = .15 if short else .5
    ruin = gaussian_filter1d(ruin, 40)
    r = np.random.default_rng(221)
    wob = gaussian_filter1d(r.standard_normal(n), 45)
    wob = wob / wob.std()
    ruin = np.clip(ruin * (1 + .45 * wob), 0, 1)
    t = np.gradient(xz, axis=0)
    t /= np.maximum(np.hypot(*t.T), 1e-9)[:, None]
    nor = np.stack([-t[:, 1], t[:, 0]], 1)
    g = [bilinear(top, x0, z0, W["cell"], xz[:, 0] + nor[:, 0] * u, xz[:, 1] + nor[:, 1] * u) for u in range(-4, 5)]
    ground, gmax = bilinear(E, x0, z0, W["cell"], xz[:, 0], xz[:, 1]), np.max(g, 0)
    height = np.where(style == 2, 5.0, 7.0) * (1 - .62 * ruin)
    want = np.maximum(gmax, 0) + np.maximum(height, 1.5)
    towers = []
    rt = np.random.default_rng(14)
    s = 60
    while s < n - 60:
        e = style[s] == 2
        towers.append({"s": int(s), "style": int(style[s]), "ruin": round(float(ruin[s]), 3)})
        lo, hi = W["earth_tower_gap"] if e else W["tower_gap"]
        s += int(rt.integers(lo, hi))
    deck = limit_slope(want, W["max_slope"])
    deck = np.maximum(gaussian_filter1d(deck, 2.5), gmax + 1)
    for _ in range(2):  # 塔の床を平らにしてから傾きを整える
        for tw in towers:
            a, b = max(0, tw["s"] - 8), tw["s"] + 9
            deck[a:b] = deck[a:b].max()
        deck = limit_slope(deck, W["max_slope"])
    for k, tw in enumerate(towers):
        i = tw["s"]
        tw.update(no=k + 1, x=round(float(xz[i, 0]), 2), z=round(float(xz[i, 1]), 2), y=round(float(deck[i])),
                  dx=round(float(t[i, 0]), 4), dz=round(float(t[i, 1]), 4))
    return dict(style=style, ruin=ruin, ground=ground, deck=deck, towers=towers, tangent=t)


# ------------------------------------------------------------ 書き出し

def delta(a):
    a = a.astype(np.int16)
    d = a.copy()
    d[:, 1:] = a[:, 1:] - a[:, :-1]
    return d.astype("<i2").tobytes()


def export(r, out):
    out = Path(out)
    out.mkdir(parents=True, exist_ok=True)
    cfg, W = r["cfg"], r["cfg"]["world"]
    w, h = r["w"], r["h"]

    def gz(name, *bs):
        (out / name).write_bytes(gzip.compress(b"".join(bs), 9, mtime=0))
    e8 = np.round(r["E"] * 8)
    w8 = np.where(np.isfinite(r["water"]), np.round(np.nan_to_num(r["water"]) * 8), NONE)
    gz("grid.bin", np.array([w, h, r["x0"], r["z0"], W["cell"]], "<i4").tobytes(), delta(e8), delta(w8), r["cls"].tobytes())
    n = len(r["xz"])
    gz("route.bin", np.array([n], "<i4").tobytes(), *[np.asarray(a, "<f4").tobytes() for a in
       (r["xz"][:, 0], r["xz"][:, 1], r["deck"], r["ground"])], r["style"].tobytes(), np.round(r["ruin"] * 255).astype(np.uint8).tobytes())
    k = 4  # 遠景は 32 ブロック格子
    fe, fc, fw = r["E"][::k, ::k], r["cls"][::k, ::k], r["water"][::k, ::k]
    top = np.where(np.isfinite(fw), np.nan_to_num(fw), fe)
    fc = np.where(np.isfinite(fw), 6, fc).astype(np.uint8)  # 6=水面
    gz("far.bin", np.array([fe.shape[1], fe.shape[0]], "<i4").tobytes(), np.array([r["x0"], r["z0"], W["cell"] * k], "<f4").tobytes(),
       np.round(top).astype("<i2").tobytes(), fc.tobytes())
    places = []
    for kind, i, a, b in r["segs"]:
        c = r["parts"][i]["cfg"]
        nx = r["parts"][i + 1]["cfg"] if kind == "leg" else None
        places.append({"kind": kind, "id": c["id"] if kind == "part" else f"{c['id']}_{nx['id']}",
                       "label": c["label"] if kind == "part" else f"{nx['label']}へ", "s0": a, "s1": b,
                       "region": c["region"]})
    json_ = lambda f, o: (out / f).write_text(json.dumps(o, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    json_("meta.json", {"x_min": r["x0"], "z_min": r["z0"], "x_max": r["x0"] + (w - 1) * W["cell"], "z_max": r["z0"] + (h - 1) * W["cell"],
                        "y_min": W["y_min"], "height": W["height"], "total": n - 1, "segments": places})
    json_("towers.json", r["towers"])


def stats(r):
    dk = np.abs(np.diff(r["deck"]))
    lift = r["deck"] - r["ground"]
    q = r["xz"]
    return {"total": len(q) - 1, "grid": [r["w"], r["h"]], "towers": len(r["towers"]), "deck_slope_max": round(float(dk.max()), 3),
            "lift_min": round(float(lift.min()), 2), "lift_max": round(float(lift.max()), 2), "lift_p95": round(float(np.percentile(lift, 95)), 2),
            "lift_over_20": int((lift > 20).sum()), "path_near_pairs": len(r["bad"]),
            "elev": [round(float(r["E"].min()), 1), round(float(r["E"].max()), 1)],
            "segments": [[k, (r["parts"][i]["cfg"]["label"]), a, b, round(float(lift[a:b + 1].max()), 1)] for k, i, a, b in r["segs"]]}


def preview(r, path):
    plt = S.setup_mpl()
    from matplotlib.colors import LightSource
    k = max(1, r["w"] // 2600)
    E = r["E"][::k, ::k]
    col = np.array([[104, 140, 70], [128, 124, 118], [196, 162, 104], [214, 192, 142], [60, 110, 150], [168, 164, 96]]) / 255
    rgb = col[r["cls"][::k, ::k]]
    sh = LightSource(315, 45).hillshade(E, vert_exag=2, dx=r["cfg"]["world"]["cell"] * k, dy=r["cfg"]["world"]["cell"] * k)
    rgb = np.clip(rgb * (0.45 + .75 * sh[..., None]), 0, 1)
    c = r["cfg"]["world"]["cell"]
    ext = (r["x0"], r["x0"] + r["w"] * c, r["z0"] + r["h"] * c, r["z0"])
    fig, (a, b) = plt.subplots(2, 1, figsize=(22, 6 + 22 * r["h"] / r["w"]), height_ratios=[22 * r["h"] / r["w"], 4])
    a.imshow(rgb, extent=ext)
    x = r["xz"]
    for kind, i, s0, s1 in r["segs"]:
        a.plot(x[s0:s1 + 1, 0], x[s0:s1 + 1, 1], color="#d62718" if kind == "part" else "#222222", lw=1.8)
        b.axvspan(s0, s1, color="#f3d9d6" if kind == "part" else "#eeeeee", lw=0)
        if kind == "part":
            m = (s0 + s1) // 2
            a.annotate(r["parts"][i]["cfg"]["label"], x[m], fontsize=13, xytext=(0, -26), textcoords="offset points", ha="center",
                       bbox=dict(fc="white", ec="none", alpha=.8, pad=2))
            b.annotate(r["parts"][i]["cfg"]["label"], (m, r["deck"].max()), fontsize=9, ha="center", rotation=30)
    b.plot(r["ground"], color="#7a9a5a", lw=1)
    b.plot(r["deck"], color="#d62718", lw=.8)
    b.set(xlim=(0, len(x)), ylim=(0, r["deck"].max() * 1.35), xlabel="歩いた距離 (ブロック)", ylabel="Y (=標高 m)")
    fig.tight_layout()
    fig.savefig(path, dpi=80)
    plt.close(fig)


if __name__ == "__main__":
    data, img = sys.argv[1], Path(sys.argv[2])
    img.mkdir(parents=True, exist_ok=True)
    cfg = S.load_config()
    S.validate(cfg)
    r = build(cfg, "--fake" in sys.argv)
    export(r, data)
    st = stats(r)
    (img / "world.json").write_text(json.dumps(st, ensure_ascii=False, indent=1), encoding="utf-8")
    preview(r, img / "20_world.png")
    print(json.dumps(st, ensure_ascii=False))
    assert st["deck_slope_max"] <= cfg["world"]["max_slope"] + .01 and st["lift_min"] >= .9, "床の条件を満たさない"
