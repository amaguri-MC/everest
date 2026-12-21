#!/usr/bin/env python3
"""書き出した everest_data を読み戻して検査する。失敗なら exit(1)。
使い方: check_mod_data.py <everest_data のフォルダ> [--summit-y 2029]"""
import gzip
import json
import math
import re
import sys
from pathlib import Path

import numpy as np

TILE = 256
NODATA_H = -32768
VALID_C = {0, 1, 2, 3, 4, 255}
Y_MIN, Y_MAX = -2032, 2031
META_KEYS = ["tile", "tx_min", "tx_max", "tz_min", "tz_max", "x_min", "x_max", "z_min", "z_max", "y_offset", "version"]
NAME_RE = re.compile(r"^(-?\d+)_(-?\d+)\.bin$")


def decode_h_py(raw):
    """純 Python の復号(契約の文字どおり)。行頭は絶対値、以降は差。int16 で巻き戻す。"""
    out = []
    for r in range(TILE):
        row, prev = [], 0
        for i in range(TILE):
            v = int.from_bytes(raw[(r * TILE + i) * 2:(r * TILE + i) * 2 + 2], "little", signed=True)
            if i > 0:
                v = ((prev + v + 32768) & 0xFFFF) - 32768
            row.append(v)
            prev = v
        out.append(row)
    return np.array(out, dtype=np.int64)


def decode_h(raw):
    a = np.frombuffer(raw, dtype="<i2").reshape(TILE, TILE)
    return np.cumsum(a, axis=1, dtype=np.int16).astype(np.int64)


class Data:
    def __init__(self, root, errs):
        self.root, self.errs = Path(root), errs
        self.h, self.c = {}, {}

    def tile(self, kind, tx, tz):
        store = self.h if kind == "h" else self.c
        key = (tx, tz)
        if key not in store:
            p = self.root / kind / f"{tx}_{tz}.bin"
            if not p.exists():
                store[key] = None
            else:
                try:
                    raw = gzip.decompress(p.read_bytes())
                except Exception as ex:  # noqa: BLE001
                    self.errs.append(f"{kind}/{p.name}: gzip を読めない ({ex})")
                    store[key] = None
                    return None
                want = TILE * TILE * (2 if kind == "h" else 1)
                if len(raw) != want:
                    self.errs.append(f"{kind}/{p.name}: 長さ {len(raw)} (期待 {want})")
                    store[key] = None
                    return None
                store[key] = (raw, decode_h(raw)) if kind == "h" else np.frombuffer(raw, np.uint8).reshape(TILE, TILE)
        return store[key]

    def y(self, x, z):
        t = self.tile("h", x // TILE, z // TILE)
        if t is None:
            return NODATA_H
        return int(t[1][z % TILE, x % TILE])


def check(root, summit_y=2029, camp_ids=("bc", "c1", "c2", "c3", "southcol")):
    root = Path(root)
    errs = []
    info = {}

    def err(m):
        if len(errs) < 60:
            errs.append(m)

    D = Data(root, errs)
    # ---- meta
    try:
        meta = json.loads((root / "meta.json").read_text(encoding="utf-8"))
    except Exception as ex:  # noqa: BLE001
        return [f"meta.json を読めない: {ex}"], info
    for k in META_KEYS:
        if not isinstance(meta.get(k), int) or isinstance(meta.get(k), bool):
            err(f"meta.{k} が整数でない: {meta.get(k)!r}")
    if errs:
        return errs, info
    if meta["tile"] != TILE or meta["y_offset"] != 6820 or meta["version"] != 1:
        err(f"meta の tile/y_offset/version が契約と違う: {meta}")
    for a, b in (("tx_min", "tx_max"), ("tz_min", "tz_max"), ("x_min", "x_max"), ("z_min", "z_max")):
        if meta[a] > meta[b]:
            err(f"meta.{a} > meta.{b}")
    if (meta["tx_min"] != math.floor(meta["x_min"] / TILE) or meta["tx_max"] != math.floor(meta["x_max"] / TILE)
            or meta["tz_min"] != math.floor(meta["z_min"] / TILE) or meta["tz_max"] != math.floor(meta["z_max"] / TILE)):
        err("meta のタイル範囲とブロック範囲が合わない")

    # ---- タイル
    names = {}
    for kind in ("h", "c"):
        s = set()
        d = root / kind
        for p in sorted(d.glob("*")) if d.exists() else []:
            m = NAME_RE.match(p.name)
            if not m:
                err(f"{kind}/{p.name}: ファイル名が <tx>_<tz>.bin でない")
                continue
            tx, tz = int(m.group(1)), int(m.group(2))
            if not (meta["tx_min"] <= tx <= meta["tx_max"] and meta["tz_min"] <= tz <= meta["tz_max"]):
                err(f"{kind}/{p.name}: meta のタイル範囲の外")
            s.add((tx, tz))
        names[kind] = s
    if names["h"] != names["c"]:
        err("h/ と c/ のタイルの集合が違う")
    expected = {(tx, tz) for tx in range(meta["tx_min"], meta["tx_max"] + 1)
                for tz in range(meta["tz_min"], meta["tz_max"] + 1)}
    if names["h"] != expected:
        err(f"タイル欠け: 期待 {len(expected)} 枚 / 実際 {len(names['h'])} 枚")
    ymax, ymin, ycount = -10 ** 9, 10 ** 9, 0
    n4 = 0
    pychecked = 0
    for (tx, tz) in sorted(names["h"] & names["c"]):
        th, tc = D.tile("h", tx, tz), D.tile("c", tx, tz)
        if th is None or tc is None:
            continue
        raw, y = th
        if pychecked < 3:
            if not np.array_equal(decode_h_py(raw), y):
                err(f"h/{tx}_{tz}.bin: 差分復号が純 Python 実装と合わない")
            pychecked += 1
        bad = set(np.unique(tc).tolist()) - VALID_C
        if bad:
            err(f"c/{tx}_{tz}.bin: 不正な分類値 {sorted(bad)}")
        nod = y == NODATA_H
        if not np.array_equal(nod, tc == 255):
            err(f"{tx}_{tz}: 高さの -32768 と分類の 255 が一致しない")
        xs = tx * TILE + np.arange(TILE)
        zs = tz * TILE + np.arange(TILE)
        inside = ((zs >= meta["z_min"]) & (zs <= meta["z_max"]))[:, None] & \
                 ((xs >= meta["x_min"]) & (xs <= meta["x_max"]))[None, :]
        if not np.array_equal(~nod, inside):
            err(f"{tx}_{tz}: データのある範囲が meta の x/z 範囲と一致しない")
        v = y[~nod]
        if v.size:
            if v.min() < Y_MIN or v.max() > Y_MAX:
                err(f"{tx}_{tz}: y が範囲外 {v.min()}..{v.max()}")
            ymax, ymin = max(ymax, int(v.max())), min(ymin, int(v.min()))
            ycount += v.size
        n4 += int(np.count_nonzero(tc == 4))
        yb = (tc == 4)
        if yb.any() and (y[yb].min() < 500 or y[yb].max() > 860):
            err(f"{tx}_{tz}: イエローバンドが標高 7,400〜7,600m からかけ離れた高さにある")
    info.update(tiles=len(names["h"]), ymax=ymax, ymin=ymin, columns=ycount, yellow=n4)

    # ---- features
    try:
        F = json.loads((root / "features.json").read_text(encoding="utf-8"))
    except Exception as ex:  # noqa: BLE001
        err(f"features.json を読めない: {ex}")
        return errs, info
    for k in ("rope", "trail", "camps", "signs", "summit", "ladders"):
        if k not in F:
            err(f"features.{k} がない")
    if errs:
        return errs, info

    def check_pts(name, arr):
        bad = 0
        for i, p in enumerate(arr):
            if not (isinstance(p, list) and len(p) == 3 and all(isinstance(q, int) for q in p)):
                err(f"{name}[{i}] が [x,y,z] の整数でない: {p!r}")
                return False
            x, y, z = p
            if D.y(x, z) != y:
                bad += 1
                if bad <= 3:
                    err(f"{name}[{i}] の y={y} が地表 {D.y(x, z)} と違う ({x},{z})")
        return True

    rope, trail = F["rope"], F["trail"]
    if len(rope) < 10:
        err(f"rope {len(rope)} 点は少なすぎる")
    if trail:
        err(f"trail が空でない ({len(trail)} 点)")
    ok = check_pts("rope", rope) and check_pts("trail", trail)
    if not ok:
        return errs, info
    seq = trail + rope
    for i in range(len(seq) - 1):
        a, b = seq[i], seq[i + 1]
        if max(abs(a[0] - b[0]), abs(a[2] - b[2])) > 1:
            err(f"{'trail' if i < len(trail) - 1 else 'rope'} が途切れる: {a} -> {b}（trail末尾→rope先頭も含む）")
            break
    # 帯(幅3)の列と高さ
    cells = {}
    for p in seq:
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                cells[(p[0] + dx, p[2] + dz)] = None
    for k in cells:
        cells[k] = D.y(*k)
    nodata = sum(1 for v in cells.values() if v == NODATA_H)
    if nodata:
        err(f"ルート帯にデータ無しの列が {nodata} 個")

    # はしご
    FACE = {"north": (0, -1), "south": (0, 1), "east": (1, 0), "west": (-1, 0)}
    lads = F["ladders"]
    lad_edges = []
    seen_cols = set()
    nlad_bad = 0
    for i, L in enumerate(lads):
        if not (isinstance(L, dict) and all(isinstance(L.get(k), int) and not isinstance(L.get(k), bool)
                                            for k in ("x", "z", "y0", "y1")) and L.get("facing") in FACE):
            err(f"ladders[{i}] の形が違う: {L!r}")
            nlad_bad += 1
            continue
        x, z, y0, y1 = L["x"], L["z"], L["y0"], L["y1"]
        fx, fz = FACE[L["facing"]]
        wx, wz = x - fx, z - fz              # 壁 = facing の逆へ1つ隣
        if (x, z) in seen_cols:
            err(f"ladders[{i}] ({x},{z}) の列にはしごが重複")
        seen_cols.add((x, z))
        if y0 > y1:
            err(f"ladders[{i}] y0={y0} > y1={y1}")
        if (x, z) not in cells or (wx, wz) not in cells:
            err(f"ladders[{i}] ({x},{z}) か壁 ({wx},{wz}) がルート帯の外")
            nlad_bad += 1
            continue
        if D.y(x, z) != y0 - 1:
            err(f"ladders[{i}] ({x},{z}) の列の地表 {D.y(x, z)} が y0-1={y0 - 1} と違う")
        if D.y(wx, wz) < y1:
            err(f"ladders[{i}] 壁 ({wx},{wz}) の地表 {D.y(wx, wz)} が y1={y1} より低い")
        lad_edges.append(((x, z), (wx, wz)))
    # つながり: 8 近傍で差<=1 の歩き + はしご(列<->壁)。ロープの隣り合う点が同じ連結成分にあること
    parent = {k: k for k, v in cells.items() if v != NODATA_H}

    def find(a):
        while parent[a] != a:
            parent[a] = parent[parent[a]]
            a = parent[a]
        return a

    def union(a, b):
        ra, rb = find(a), find(b)
        if ra != rb:
            parent[ra] = rb

    for (x, z), v in cells.items():
        if v == NODATA_H:
            continue
        for dx, dz in ((1, -1), (1, 0), (1, 1), (0, 1)):
            w = cells.get((x + dx, z + dz))
            if w is not None and w != NODATA_H and abs(v - w) <= 1:
                union((x, z), (x + dx, z + dz))
    for a, b in lad_edges:
        if a in parent and b in parent:
            union(a, b)
    walk_bad = sum(1 for a, b in zip(seq[:-1], seq[1:])
                   if abs(a[1] - b[1]) > 1 and ((a[0], a[2]) not in parent or (b[0], b[2]) not in parent
                                                 or find((a[0], a[2])) != find((b[0], b[2]))))
    big = sum(1 for a, b in zip(seq[:-1], seq[1:]) if abs(a[1] - b[1]) > 1)
    info.update(rope=len(rope), trail=len(trail), band_cells=len(cells), unresolved=walk_bad,
                steps_gt1=big, ladders=len(lads),
                ladder_height_total=sum(L["y1"] - L["y0"] + 1 for L in lads if isinstance(L, dict) and "y1" in L and "y0" in L),
                ladder_longest=max((L["y1"] - L["y0"] + 1 for L in lads if isinstance(L, dict) and "y1" in L and "y0" in L), default=0))
    if walk_bad:
        err(f"段差>1 で はしごでもつながらない箇所が {walk_bad} 件")
    if rope and (rope[0][0], rope[0][2]) in parent and (rope[-1][0], rope[-1][2]) in parent \
            and find((rope[0][0], rope[0][2])) != find((rope[-1][0], rope[-1][2])):
        err("rope の始点と終点が(はしごを使っても)つながらない")

    # 山頂
    s = F["summit"]
    if D.y(s["x"], s["z"]) != s["y"]:
        err(f"summit の y={s['y']} が地表 {D.y(s['x'], s['z'])} と違う")
    if s["y"] != summit_y:
        err(f"山頂の y={s['y']}（期待 {summit_y}）")
    if max(abs(rope[-1][0] - s["x"]), abs(rope[-1][2] - s["z"])) > 1:
        err("rope の終点が山頂でない")
    bc = next((c for c in F["camps"] if c.get("id") == "bc"), None)
    if bc and max(abs(rope[0][0] - bc["x"]), abs(rope[0][2] - bc["z"])) > 1:
        err("rope の始点が BC でない")
    if ymax > summit_y:
        err(f"山頂より高い列がある: y={ymax}")
    # camps
    ids = [c.get("id") for c in F["camps"]]
    for need in camp_ids:
        if need not in ids:
            err(f"camps に {need} がない")
    for c in F["camps"]:
        for k in ("id", "label", "x", "y", "z", "elev"):
            if k not in c:
                err(f"camp {c.get('id')} に {k} がない")
        if all(k in c for k in ("x", "y", "z")) and D.y(c["x"], c["z"]) != c["y"]:
            err(f"camp {c['id']} の y={c['y']} が地表 {D.y(c['x'], c['z'])} と違う")
    # signs
    pset = {(p[0], p[2]) for p in seq}
    for sg in F["signs"]:
        L = sg.get("lines")
        if not (isinstance(L, list) and len(L) == 2 and all(isinstance(t, str) and t for t in L)):
            err(f"sign の lines が2行の文字列でない: {sg}")
            continue
        if D.y(sg["x"], sg["z"]) != sg["y"]:
            err(f"sign {L[0]} の y={sg['y']} が地表 {D.y(sg['x'], sg['z'])} と違う")
        d = min((max(abs(sg["x"] - x), abs(sg["z"] - z)) for x in range(sg["x"] - 3, sg["x"] + 4)
                 for z in range(sg["z"] - 3, sg["z"] + 4) if (x, z) in pset), default=99)
        if not 1 <= d <= 2:
            err(f"sign {L[0]} がルートの横 1〜2 m にない (距離 {d})")
    info["signs"] = len(F["signs"])
    info["summit_y"] = s["y"]
    return errs, info


def main(argv):
    args = [a for a in argv[1:] if not a.startswith("--")]
    summit_y = 2029
    if "--summit-y" in argv:
        summit_y = int(argv[argv.index("--summit-y") + 1])
        args = [a for a in args if a != str(summit_y)]
    root = args[0] if args else str(Path(__file__).resolve().parent.parent / "build" / "everest_data")
    errs, info = check(root, summit_y)
    print("check_mod_data:", json.dumps(info, ensure_ascii=False))
    if errs:
        for e in errs:
            print("FAIL:", e, file=sys.stderr)
        sys.exit(1)
    print("check_mod_data OK")


if __name__ == "__main__":
    main(sys.argv)
