#!/usr/bin/env python3
"""MOD 用の地形データ書き出し。

build.process() の結果（10m 作業グリッド・1m 高さ関数・10m 分類・route・waypoints）から
meta.json / h/ / c/ / features.json を書く。形式は everest_data の契約どおり。

高さ h/<tx>_<tz>.bin : gzip, 256x256 int16 LE, z 行ごと(行内は x 増加)。
                        行の先頭は絶対値、以降は直前との差（int16 の桁あふれは巻き戻し）。データ無し -32768。
分類 c/<tx>_<tz>.bin : gzip, 256x256 uint8。0岩 1雪 2氷 3モレーン 4イエローバンド 255なし。
"""
import gzip
import json
import math
from pathlib import Path

import numpy as np

TILE = 256
NODATA_H = -32768
NODATA_C = 255
CLS_ROCK, CLS_YELLOW = 0, 4
YB_MIN, YB_MAX = 7400.0, 7600.0
ROPE_START_DIST = 1500.0      # BC からの水平距離(m)。クンブ氷瀑の入口
SOUTH_SUMMIT_TEXT = 8749
HILLARY_TEXT = 8790
# 看板に書く実際の標高（30m データの値は実際より低めなので、看板は一般的な値にする）
REAL_ELEV = {"BC": 5364, "C1": 6065, "C2": 6400, "C3": 7162, "SouthCol": 7906, "Balcony": 8400, "Summit": 8849}
CAMP_IDS = {"BC": "bc", "C1": "c1", "C2": "c2", "C3": "c3", "SouthCol": "southcol"}
KEY_M = 1 << 24
MAX_CUT = 0                   # 段差直しはしない(地形は DEM のまま)。段差は はしごで渡す
FACING_BY_WALL = {(1, 0): "west", (-1, 0): "east", (0, 1): "north", (0, -1): "south"}  # 壁の向き -> facing
OFFS8 = [(dx, dz) for dx in (-1, 0, 1) for dz in (-1, 0, 1) if (dx, dz) != (0, 0)]
OFFS9 = OFFS8 + [(0, 0)]


def to_y(elev, cfg):
    w = cfg["world"]
    y = np.rint(np.asarray(elev, dtype=float)).astype(np.int64) - w["y_offset"]
    return np.maximum(y, w["y_floor"])


def fmt_elev(v):
    return f"{int(math.floor(v)):,}m"


# ---------------------------------------------------------------- 1m 経路

def _cheb(a, b):
    return max(abs(a[0] - b[0]), abs(a[1] - b[1]))


def build_path(recs):
    """route(10m 間隔の点列)を 1m 間隔のブロック列にする。
    隣は 8 近傍、非連続の 2 点が 8 近傍になる角(近道できる所)は除く。"""
    cells = []

    def push(c):
        if cells and cells[-1] == c:
            return
        for j in range(max(0, len(cells) - 8), len(cells) - 1):
            if _cheb(cells[j], c) <= 1:
                del cells[j + 1:]
                break
        if cells and cells[-1] == c:
            return
        cells.append(c)

    r0 = recs[0]
    push((int(math.floor(r0["x"] + 1e-6)), int(math.floor(r0["z"] + 1e-6))))
    for a, b in zip(recs[:-1], recs[1:]):
        n = max(1, int(math.ceil(2 * math.hypot(b["x"] - a["x"], b["z"] - a["z"]))))
        t = np.arange(1, n + 1) / n
        xs = np.floor(a["x"] + (b["x"] - a["x"]) * t + 1e-6).astype(int)
        zs = np.floor(a["z"] + (b["z"] - a["z"]) * t + 1e-6).astype(int)
        for x, z in zip(xs, zs):
            push((int(x), int(z)))
    return np.array(cells, dtype=np.int64)


class Band:
    """経路沿い幅 3 (チェビシェフ距離 1 以内) の帯の高さ。
    もとの地表 y から、8 近傍の隣との差が 1 以下になる方向へ高い方を削る。
    削るのは各セル最大 MAX_CUT m まで(base - MAX_CUT より下げない)。盛りはしない。
    fixed(山頂のセル)は削らない。残った段差は はしご(make_ladders)で登る。"""

    def __init__(self, path, base_fn, fixed=None):
        self.x0 = int(path[:, 0].min()) - 4
        self.z0 = int(path[:, 1].min()) - 4
        pk = self.key(path[:, 0], path[:, 1])
        allk = np.concatenate([pk + dx * KEY_M + dz for dx, dz in OFFS9])
        self.keys = np.unique(allk)
        n = len(self.keys)
        self.x = self.keys // KEY_M + self.x0
        self.z = self.keys % KEY_M + self.z0
        self.base = np.asarray(base_fn(self.x, self.z), dtype=np.int64)
        floor = self.base - MAX_CUT
        if fixed is not None:
            floor = np.where((self.x == fixed[0]) & (self.z == fixed[1]), self.base, floor)
        v = self.base.copy()
        nb = np.full((n, 8), n, dtype=np.int64)
        for c, (dx, dz) in enumerate(OFFS8):
            kk = self.keys + dx * KEY_M + dz
            idx = np.minimum(np.searchsorted(self.keys, kk), n - 1)
            ok = self.keys[idx] == kk
            nb[:, c] = np.where(ok, idx, n)
        big = 1 << 40
        self.iters = 0
        for it in range(5000):
            hi = np.concatenate([v, [big]])
            nv = np.maximum(floor, np.minimum(v, hi[nb].min(axis=1) + 1))
            self.iters = it
            if np.array_equal(nv, v):
                break
            v = nv
        self.v = v
        self.nb = nb

    def key(self, x, z):
        return (np.asarray(x, dtype=np.int64) - self.x0) * KEY_M + (np.asarray(z, dtype=np.int64) - self.z0)

    def lookup(self, x, z):
        k = self.key(x, z)
        idx = np.minimum(np.searchsorted(self.keys, k), len(self.keys) - 1)
        hit = self.keys[idx] == k
        return hit, self.v[idx]

    def count_steps(self):
        """帯の中で 8 近傍の隣と差が 1 を超える組の数。"""
        n = len(self.v)
        ve = np.concatenate([self.v, [0]])
        bad = 0
        for c in range(8):
            ok = self.nb[:, c] < n
            d = np.abs(self.v - ve[self.nb[:, c]])
            bad += int(np.count_nonzero(ok & (d > 1)))
        return bad // 2


def make_ladders(path, band):
    """経路の隣り合う 2 セルで段差>1 が残る所に はしごを作る。
    はしごは低い側の列(地表 = y0-1)に置き、壁は高い側の列(地表 >= y1)。
    斜めの段差は、直交の中継セルを通して(はしごの本数が少ない方で)つなぐ。
    戻り値: (ladders, unresolved の数)。"""
    def h(c):
        hit, v = band.lookup(c[0], c[1])
        return int(v) if bool(hit) else None

    lad = {}      # (x,z) -> {"wall": (wx,wz), "y0", "y1"}

    def edge_cost(a, b):
        """a-b(直交で隣)を渡る費用 (はしご本数, 高さ, 追加するはしご or None)。不可は None。"""
        ha, hb = h(a), h(b)
        if ha is None or hb is None:
            return None
        if abs(ha - hb) <= 1:
            return (0, 0, None)
        lo, hi = (a, b) if ha < hb else (b, a)
        y0, y1 = min(ha, hb) + 1, max(ha, hb)
        cur = lad.get(lo)
        if cur is not None:
            if cur["wall"] != hi:
                return None
            if cur["y1"] >= y1:
                return (0, 0, None)
        return (1, y1 - y0 + 1, (lo, {"wall": hi, "y0": y0, "y1": y1}))

    def add(item):
        if item is not None:
            lad[item[0]] = item[1]

    unresolved = 0
    for a, b in zip(path[:-1], path[1:]):
        a, b = (int(a[0]), int(a[1])), (int(b[0]), int(b[1]))
        ha, hb = h(a), h(b)
        if ha is None or hb is None or abs(ha - hb) <= 1:
            continue
        dx, dz = b[0] - a[0], b[1] - a[1]
        if dx == 0 or dz == 0:
            e = edge_cost(a, b)
            if e is None:
                unresolved += 1
            else:
                add(e[2])
            continue
        best = None
        for c in ((b[0], a[1]), (a[0], b[1])):
            e1, e2 = edge_cost(a, c), edge_cost(c, b)
            if e1 is None or e2 is None:
                continue
            cost = (e1[0] + e2[0], e1[1] + e2[1])
            if best is None or cost < best[0]:
                best = (cost, e1[2], e2[2])
        if best is None:
            unresolved += 1
        else:
            add(best[1])
            add(best[2])
    out = []
    for (x, z), d in sorted(lad.items()):
        wx, wz = d["wall"]
        facing = FACING_BY_WALL[(wx - x, wz - z)]
        out.append({"x": x, "z": z, "y0": d["y0"], "y1": d["y1"], "facing": facing})
    return out, unresolved


# ---------------------------------------------------------------- 書き出し

def encode_h(y):
    """y: int16 (256,256)。行ごと差分(int16 巻き戻し)。"""
    d = np.empty_like(y)
    d[:, 0] = y[:, 0]
    d[:, 1:] = y[:, 1:] - y[:, :-1]
    return gzip.compress(d.astype("<i2").tobytes(), 9, mtime=0)


def encode_c(c):
    return gzip.compress(c.astype(np.uint8).tobytes(), 9, mtime=0)


def export(grid, fn, cls10, recs, wps, cfg, outdir):
    outdir = Path(outdir)
    hdir, cdir = outdir / "h", outdir / "c"
    hdir.mkdir(parents=True, exist_ok=True)
    cdir.mkdir(parents=True, exist_ok=True)
    for d in (hdir, cdir):
        for old in d.glob("*.bin"):
            old.unlink()

    # --- データ範囲(ブロック)
    res = grid.res
    xl, zt = grid.emin - grid.e0, grid.n0 - grid.nmax
    xr, zb = xl + grid.w * res, zt + grid.h * res
    x_min, x_max = math.ceil(xl - 0.5), math.ceil(xr - 0.5) - 1
    z_min, z_max = math.ceil(zt - 0.5), math.ceil(zb - 0.5) - 1

    # --- 経路・段差直し
    path = build_path(recs)
    n = len(path)
    def base_y(x, z):
        return to_y(fn(np.asarray(x) + 0.5, np.asarray(z) + 0.5), cfg)

    band = Band(path, base_y, (int(path[-1, 0]), int(path[-1, 1])))
    bx, bz = band.x, band.z
    bcut = band.base - band.v
    ladders, unresolved = make_ladders(path, band)
    f = band.lookup(path[:, 0], path[:, 1])[1]

    def surface_y(x, z):
        x = np.asarray(x, dtype=np.int64)
        z = np.asarray(z, dtype=np.int64)
        y = to_y(fn(x + 0.5, z + 0.5), cfg)
        hit, v = band.lookup(x, z)
        return np.where(hit, v, y)

    pathset = {(int(a), int(b)) for a, b in path}

    # --- タイル
    btx, btz = np.floor_divide(bx, TILE), np.floor_divide(bz, TILE)
    tx0, tx1 = math.floor(x_min / TILE), math.floor(x_max / TILE)
    tz0, tz1 = math.floor(z_min / TILE), math.floor(z_max / TILE)
    ntiles = 0
    ymax = -10 ** 9
    nyellow = 0
    ii_all = lambda zs: np.floor((zs + 0.5 - zt) / res).astype(np.int64)
    jj_all = lambda xs: np.floor((xs + 0.5 - xl) / res).astype(np.int64)
    for tz in range(tz0, tz1 + 1):
        zs = tz * TILE + np.arange(TILE)
        ii = ii_all(zs)
        vz = (zs + 0.5 >= zt) & (zs + 0.5 < zb)
        for tx in range(tx0, tx1 + 1):
            xs = tx * TILE + np.arange(TILE)
            jj = jj_all(xs)
            vx = (xs + 0.5 >= xl) & (xs + 0.5 < xr)
            valid = vz[:, None] & vx[None, :]
            if not valid.any():
                continue
            X = np.broadcast_to(xs[None, :], (TILE, TILE))
            Z = np.broadcast_to(zs[:, None], (TILE, TILE))
            e = fn(X + 0.5, Z + 0.5)
            y = to_y(e, cfg)
            c = cls10[np.clip(ii, 0, grid.h - 1)[:, None], np.clip(jj, 0, grid.w - 1)[None, :]].astype(np.uint8)
            c = np.where((c == CLS_ROCK) & (e >= YB_MIN) & (e <= YB_MAX), CLS_YELLOW, c).astype(np.uint8)
            m = (btx == tx) & (btz == tz)
            if m.any():
                lx, lz = bx[m] - tx * TILE, bz[m] - tz * TILE
                keep = valid[lz, lx]
                y[lz[keep], lx[keep]] = band.v[m][keep]
            y = np.where(valid, y, NODATA_H)
            c = np.where(valid, c, NODATA_C).astype(np.uint8)
            ymax = max(ymax, int(y[valid].max()))
            nyellow += int(np.count_nonzero(c == CLS_YELLOW))
            (hdir / f"{tx}_{tz}.bin").write_bytes(encode_h(y.astype(np.int16)))
            (cdir / f"{tx}_{tz}.bin").write_bytes(encode_c(c))
            ntiles += 1

    meta = {"tile": TILE, "tx_min": tx0, "tx_max": tx1, "tz_min": tz0, "tz_max": tz1,
            "x_min": x_min, "x_max": x_max, "z_min": z_min, "z_max": z_max,
            "y_offset": cfg["world"]["y_offset"], "version": 1}
    (outdir / "meta.json").write_text(json.dumps(meta), encoding="utf-8")

    # --- 特徴
    def pts(a, b):
        xs, zs = path[a:b, 0], path[a:b, 1]
        ys = surface_y(xs, zs)
        return [[int(x), int(y), int(z)] for x, y, z in zip(xs, ys, zs)]

    cstart = np.hypot(path[:, 0] - path[0, 0], path[:, 1] - path[0, 1])
    far = np.nonzero(cstart >= ROPE_START_DIST)[0]
    rs = int(far[0]) if len(far) else n // 4

    def wp_index(w, lo=0):
        d = np.hypot(path[lo:, 0] + 0.5 - w["x"], path[lo:, 1] + 0.5 - w["z"])
        return lo + int(np.argmin(d))

    widx, prev = {}, 0
    for w in wps:
        widx[w["name"]] = prev = wp_index(w, prev)
    if "C1" in widx:
        rs = max(1, min(rs, widx["C1"] - 200)) if widx["C1"] > 201 else max(1, min(rs, widx["C1"] // 2))
    rs = max(1, min(rs, n - 2))

    trail = []
    rope = pts(0, n)

    camps = []
    wp_by = {w["name"]: w for w in wps}
    for w in wps:
        if w["name"] in CAMP_IDS:
            k = widx[w["name"]]
            x, z = int(path[k, 0]), int(path[k, 1])
            camps.append({"id": CAMP_IDS[w["name"]], "label": w["label"], "x": x,
                          "y": int(surface_y(x, z)), "z": z, "elev": int(math.floor(w["elev"]))})

    elev_path = fn(path[:, 0] + 0.5, path[:, 1] + 0.5)

    def pick(target, lo, hi):
        hi = max(hi, lo)
        seg = np.abs(elev_path[lo:hi + 1] - target)
        return lo + int(np.argmin(seg))

    def place_sign(k, lines):
        a, b = path[max(0, k - 3)], path[min(n - 1, k + 3)]
        d = (b - a).astype(float)
        nrm = math.hypot(*d) or 1.0
        px, pz = -d[1] / nrm, d[0] / nrm
        cx, cz = int(path[k, 0]), int(path[k, 1])
        best = None
        for s in (1, -1):
            for o in (2, 1):
                x, z = int(round(cx + s * o * px)), int(round(cz + s * o * pz))
                if (x, z) in pathset:
                    continue
                dist = min(max(abs(x - px_), abs(z - pz_)) for px_, pz_ in
                           ((cx + i, cz + j) for i in range(-3, 4) for j in range(-3, 4)
                            if (cx + i, cz + j) in pathset))
                if not 1 <= dist <= 2:
                    continue
                y = int(surface_y(x, z))
                score = (abs(y - int(f[k])), -dist)
                if best is None or score < best[0]:
                    best = (score, x, y, z)
        if best is None:
            x, z = cx + 2, cz
            best = (None, x, int(surface_y(x, z)), z)
        return {"x": best[1], "y": best[2], "z": best[3], "lines": lines}

    signs = []
    signs.append(place_sign(rs, ["クンブ氷瀑", fmt_elev(elev_path[rs])]))
    c3 = widx.get("C3", n // 2)
    sc = widx.get("SouthCol", widx.get("Summit", n - 1))
    yb = pick(7500, c3, sc)
    signs.append(place_sign(yb, ["イエローバンド", fmt_elev(elev_path[yb])]))
    gs = pick(7750, yb, sc)
    signs.append(place_sign(gs, ["ジュネーブ・スパー", fmt_elev(elev_path[gs])]))
    for cmp_ in camps:
        w = next(w for w in wps if CAMP_IDS.get(w["name"]) == cmp_["id"])
        signs.append(place_sign(widx[w["name"]], [w["label"], fmt_elev(REAL_ELEV.get(w["name"], w["elev"]))]))
    if "Balcony" in widx:
        signs.append(place_sign(widx["Balcony"], ["バルコニー", fmt_elev(REAL_ELEV["Balcony"])]))
    if "SouthSummit" in widx:
        ss = widx["SouthSummit"]
        signs.append(place_sign(ss, ["南峰", f"{SOUTH_SUMMIT_TEXT:,}m"]))
        hs = (ss + widx.get("Summit", n - 1)) // 2
        signs.append(place_sign(hs, ["ヒラリー・ステップ", f"{HILLARY_TEXT:,}m"]))

    sx, sz = int(path[-1, 0]), int(path[-1, 1])
    summit = {"x": sx, "y": int(surface_y(sx, sz)), "z": sz}
    feats = {"rope": rope, "trail": trail, "camps": camps, "signs": signs, "summit": summit, "ladders": ladders}
    (outdir / "features.json").write_text(json.dumps(feats, ensure_ascii=False), encoding="utf-8")

    walk_bad = int(np.count_nonzero(np.abs(np.diff(f)) > 1))
    assert band.iters < 4999, "段差直しが収束しない"
    lh = [d["y1"] - d["y0"] + 1 for d in ladders]
    longest = ladders[int(np.argmax(lh))] if ladders else None
    return {"tiles": ntiles, "ymax": ymax, "yellow_cells": nyellow, "path_cells": n,
            "band_cells": int(len(band.v)), "band_steps": band.count_steps(), "walk_steps": walk_bad,
            "max_cut": int(bcut.max()), "max_fill": int(max(0, -bcut.min())),
            "ladders": len(ladders), "ladder_height_total": int(sum(lh)),
            "ladder_longest": None if longest is None else {"x": longest["x"], "z": longest["z"],
                                                           "y0": longest["y0"], "y1": longest["y1"], "height": int(max(lh))},
            "unresolved_steps": unresolved,
            "rope_len": len(rope), "trail_len": len(trail), "rope_start_index": rs,
            "summit_y": summit["y"], "meta": meta}


def stat_lines(info):
    lg = info["ladder_longest"]
    lg_txt = "なし" if lg is None else f"({lg['x']},{lg['z']}) y{lg['y0']}〜{lg['y1']} 高さ {lg['height']} m"
    return [f"- MOD 用データ: タイル {info['tiles']} 枚 / y 最大 {info['ymax']} / イエローバンド {info['yellow_cells']} ブロック",
            f"- ルート帯(幅3m)の段差直し(削りのみ): 帯 {info['band_cells']} ブロック"
            f" / 最大の削り {info['max_cut']} m・盛り {info['max_fill']} m",
            f"- はしご {info['ladders']} 本 / 合計の高さ {info['ladder_height_total']} m / 一番長い {lg_txt}",
            f"- 段差>1 ではしごにも直せなかった箇所: {info['unresolved_steps']}（歩行段差>1 {info['walk_steps']}・ルート上の隣り合う2点の組。はしごで渡る分を含む）",
            f"- ロープ {info['rope_len']} 点（BC から山頂まで）/ 踏み跡 {info['trail_len']} 点 / 山頂 y {info['summit_y']}"]
