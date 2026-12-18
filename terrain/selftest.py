#!/usr/bin/env python3
"""ネット無し自己テスト: 合成 DEM(円錐の山+谷)で取得・再投影以外を通す。"""
import json
import math
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
import build  # noqa: E402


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
    print("selftest OK ->", out)
    print((out / "stats.md").read_text(encoding="utf-8"))


if __name__ == "__main__":
    main()
