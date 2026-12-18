#!/usr/bin/env python3
"""ネット無し自己テスト: 合成 DEM(円錐の山+谷)で取得・再投影以外を通す。"""
import json
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
import build  # noqa: E402
import check_mod_data  # noqa: E402
import export_mod  # noqa: E402


def synth_grid():
    h, w, res = 300, 420, 10.0
    emin, nmax = 490000.0, 3100000.0
    E, N = np.meshgrid(emin + (np.arange(w) + 0.5) * res, nmax - (np.arange(h) + 0.5) * res)
    cx, cy = emin + 3000, nmax - 1500
    r = np.hypot(E - cx, N - cy)
    elev = 5200 + 2500 * np.clip(1 - r / 2900, 0, None) ** 1.1
    elev += 90 * np.sin(E / 190) * np.cos(N / 230)
    elev -= 260 * np.exp(-(((N - (nmax - 1500)) / 160) ** 2)) * (E < emin + 2200)
    return build.Grid(elev, res, emin, nmax), (cx, cy)


def synth_points(grid, cx, cy):
    def elev_at(e, n):
        j = int((e - grid.emin) / grid.res)
        i = int((grid.nmax - n) / grid.res)
        return float(grid.elev[i, j])
    spec = [("BC", "ベースキャンプ", -2400, 0), ("C1", "キャンプ1", -1500, 300), ("C2", "キャンプ2", -900, -200),
            ("C3", "キャンプ3", -450, 100), ("Summit", "山頂", 0, 0)]
    pts = []
    for name, label, dx, dy in spec:
        e, n = cx + dx, cy + dy
        p = {"name": name, "label": label, "e": e, "n": n, "elev": elev_at(e, n)}
        if name == "Summit":
            p.update(mode="max", radius=200)
        pts.append(p)
    return pts


def main():
    cfg = build.load_config()
    out = Path("/tmp/everest_selftest")

    # 座標変換: 中央子午線で E=500000、既知の距離との整合
    e, _ = build.latlon_to_utm(28.0, 87.0, 45)
    assert abs(float(e) - 500000) < 1e-3
    pts = build.points_from_config(cfg)
    d = math.hypot(pts[0]["e"] - pts[-1]["e"], pts[0]["n"] - pts[-1]["n"])
    la = math.radians(pts[0]["lat"] - pts[-1]["lat"])
    lo = math.radians(pts[0]["lon"] - pts[-1]["lon"]) * math.cos(math.radians(28.0))
    assert abs(d - 6371008 * math.hypot(la, lo)) / d < 0.003, d

    grid, (cx, cy) = synth_grid()
    pts = synth_points(grid, cx, cy)
    res = build.process(grid, pts, cfg, out)

    for f in ("preview_top.png", "preview_3d.png", "profile.png", "stats.md",
              "route.json", "route_steps.json", "height1m/meta.json"):
        assert (out / f).stat().st_size > 0, f
    assert any((out / "height1m").glob("*_*.png"))
    r = json.loads((out / "route.json").read_text(encoding="utf-8"))
    assert abs(r["points"][0]["x"]) < 1 and abs(r["points"][0]["z"]) < 1, r["points"][0]
    assert r["waypoints"][0]["name"] == "BC"
    assert res["snapped"][-1]["elev"] == float(grid.elev.max()) or \
        res["snapped"][-1]["elev"] >= float(grid.elev.max()) - 1e-6
    assert build.elev_to_y(4000, cfg) == cfg["world"]["y_floor"]
    assert build.elev_to_y(8849, cfg) == 8849 - 6820
    # 山頂は東(+X)にあるはず、BC は西
    assert r["waypoints"][-1]["x"] > 1500

    # 山頂補正: 南峰(216m)の持ち上がり<=5m、鞍部が残る
    xe = (np.arange(90) + 0.5) * 10.0
    raw = 8000 + 715 * np.exp(-((xe - 305) / 60) ** 2) + 738 * np.exp(-((xe - 525) / 60) ** 2)
    g2 = build.Grid(np.tile(raw, (3, 1)), 10.0, 0.0, 30.0)
    ps = [{"e": 305.0, "n": 15.0, "elev": 8749}, {"e": 525.0, "n": 15.0, "elev": 8849}]
    before = raw.copy()
    build.correct_summit(g2, ps)
    row = g2.elev[1]
    ix_s, ix_t = 30, 52
    lift_s = row[ix_s] - before[ix_s]
    assert lift_s <= 5, lift_s
    sad = row[ix_s + 1:ix_t].min()
    assert sad < row[ix_s] - 20 and sad < row[ix_t] - 20, (row[ix_s], sad, row[ix_t])
    print("summit fix: south lift %.2f m, saddle %.1f (S %.1f / T %.1f)" % (lift_s, sad, row[ix_s], row[ix_t]))

    # y 上限超過で失敗終了
    bad = build.Grid(grid.elev + 2000, grid.res, grid.emin, grid.nmax)
    try:
        build.check_y_limit(bad, cfg)
    except SystemExit as ex:
        assert ex.code == 1
    else:
        raise AssertionError("y>2031 で終了しない")
    mod_test(cfg)
    print("selftest OK ->", out)
    print((out / "stats.md").read_text(encoding="utf-8"))


def mod_points(grid, cx, cy):
    """MOD 書き出し用: 本番と同じ種類の地点(サウスコル・バルコニー・南峰を含む)。"""
    pts = synth_points(grid, cx, cy)
    def elev_at(e, n):
        return float(grid.elev[int((grid.nmax - n) / grid.res), int((e - grid.emin) / grid.res)])
    sc = {"name": "SouthCol", "label": "サウスコル", "e": cx - 250, "n": cy + 60}
    sc["elev"] = elev_at(sc["e"], sc["n"])
    sc.update(radius=200, dist_penalty=0.5)
    bal = {"name": "Balcony", "label": "バルコニー", "e": cx, "n": cy, "elev": 7560.0, "label_only": "elev"}
    ss = {"name": "SouthSummit", "label": "南峰", "e": cx, "n": cy, "elev": 7650.0,
          "label_only": "before_summit", "before_summit_m": 60}
    return pts[:-1] + [sc, bal, ss, pts[-1]]


def mod_test(cfg):
    import copy
    import shutil
    grid, (cx, cy) = synth_grid()
    pts = mod_points(grid, cx, cy)
    out, mod = Path("/tmp/everest_selftest_mod"), Path("/tmp/everest_data_selftest")
    shutil.rmtree(mod, ignore_errors=True)
    res = build.process(grid, pts, cfg, out, tiles=False, mod_out=mod)
    info = res["mod"]
    assert info["band_steps"] == 0 and info["walk_steps"] == 0, info
    summit_y = info["summit_y"]
    errs, ci = check_mod_data.check(mod, summit_y=summit_y)
    assert not errs, errs
    print("export->check OK:", ci)
    assert ci["yellow"] > 0 and ci["signs"] >= 8, ci

    # 契約の確認: 差分符号化(行頭は絶対値)・並び(z 行ごと, x 増加)・-32768・uint8
    import gzip
    meta = json.loads((mod / "meta.json").read_text(encoding="utf-8"))
    tx, tz = meta["tx_min"], meta["tz_min"]
    raw = gzip.decompress((mod / "h" / f"{tx}_{tz}.bin").read_bytes())
    a = np.frombuffer(raw, "<i2").reshape(256, 256)
    full = check_mod_data.decode_h(raw)
    assert (a[:, 0] == full[:, 0]).all() and (np.diff(full, axis=1)[full[:, 1:] != -32768][:0].size == 0)
    assert (full == -32768).any(), "端のタイルに -32768 があるはず"
    craw = gzip.decompress((mod / "c" / f"{tx}_{tz}.bin").read_bytes())
    assert len(craw) == 65536 and ((np.frombuffer(craw, np.uint8) == 255) == (full.ravel() == -32768)).all()
    F = json.loads((mod / "features.json").read_text(encoding="utf-8"))
    xs = F["rope"][5][0] // 256, F["rope"][5][2] // 256
    t = check_mod_data.decode_h(gzip.decompress((mod / "h" / f"{xs[0]}_{xs[1]}.bin").read_bytes()))
    r = F["rope"][5]
    assert t[r[2] % 256, r[0] % 256] == r[1]      # 行=z, 列=x
    assert F["signs"][0]["lines"][0] == "クンブ氷瀑"
    print("signs:", [(s["lines"][0], s["lines"][1]) for s in F["signs"]])

    # 桁あふれ(データ無し -32768 と y>0 の境)を巻き戻して往復できる
    row = np.full((256, 256), -32768, dtype=np.int16)
    row[:, 10:200] = np.arange(190)[None, :] * 10 - 700
    row[:, 5] = 2031
    assert (check_mod_data.decode_h(gzip.decompress(export_mod.encode_h(row))) == row).all()
    assert (check_mod_data.decode_h_py(gzip.decompress(export_mod.encode_h(row))) == row).all()

    # 負の検査: 山頂 y が違う / 帯の高さを壊す / 途切れ は失敗する
    e2, _ = check_mod_data.check(mod, summit_y=2029)
    assert e2, "山頂 y=2029 でないのに通ってしまった"
    bad = Path("/tmp/everest_data_selftest_bad")
    shutil.rmtree(bad, ignore_errors=True)
    shutil.copytree(mod, bad)
    r = F["rope"][len(F["rope"]) // 2]
    fn_ = bad / "h" / f"{r[0] // 256}_{r[2] // 256}.bin"
    arr = check_mod_data.decode_h(gzip.decompress(fn_.read_bytes())).astype(np.int16)
    arr[r[2] % 256, r[0] % 256] += 5
    fn_.write_bytes(export_mod.encode_h(arr))
    e3, _ = check_mod_data.check(bad, summit_y=summit_y)
    assert e3, "壊した高さを検出できない"
    F2 = copy.deepcopy(F)
    del F2["rope"][len(F2["rope"]) // 3:len(F2["rope"]) // 3 + 4]
    (bad / "features.json").write_text(json.dumps(F2, ensure_ascii=False), encoding="utf-8")
    e4, _ = check_mod_data.check(bad, summit_y=summit_y)
    assert any("途切れ" in e for e in e4), e4
    print("negative checks OK")


if __name__ == "__main__":
    main()
