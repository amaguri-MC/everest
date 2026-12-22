"""通信なしで survey.py を確かめる。python terrain/selftest.py [画像の出力先]"""
import math
import sys
from pathlib import Path

import numpy as np

import survey as S

cfg = S.load_config()
S.validate(cfg)
assert abs(S.dist((0, 0), (1, 0)) - 111195) < 5
loc = S.Local(40.0, 117.0)
x, z = loc.xz((40.02, 117.03))
assert x > 0 and z < 0 and np.allclose(loc.latlon(x, z), (40.02, 117.03))
assert abs(math.hypot(x, z) - S.dist((40, 117), (40.02, 117.03))) < 3
assert S.tiles((39.99, 116.9, 40.01, 117.1)) == ["N39_00_E116_00", "N39_00_E117_00", "N40_00_E116_00", "N40_00_E117_00"]


def P(x, z):
    return loc.latlon(x, z)


# 300m の切れ目がある本線 + 脇道
w1 = [P(x, 200 * math.sin(x / 300)) for x in range(-2000, 1, 50)]
w2 = [P(x, 200 * math.sin(x / 300)) for x in range(300, 2001, 50)]
w3 = [w1[10], P(-1500, 900)]
part = {"id": "t", "label": "試験", "blocks": 2600, "start": P(-2010, 0), "end": P(2010, 0)}
tr = S.trace([w1, w2, w3], part, cfg)
assert abs(tr["length"] - 2600) < 1e-6 and 250 < tr["gap"] < 450 and tr["available"] > 4000, tr
u, xz = S.resample([loc.xz(p) for p in tr["line"]])
assert abs(u[-1] - 2600) < 5
short = S.trace([w1], dict(part, blocks=9000), cfg)
assert abs(short["length"] - short["available"]) < 1e-6 and short["length"] < 9000
assert S.trace([], part, cfg) is None
rev = S.trace([w1, w2, w3], dict(part, anchor="end"), cfg)
assert abs(rev["length"] - 2600) < 1e-6 and S.dist(rev["line"][-1], part["end"]) < 80 and loc.xz(rev["line"][0])[0] < 0
g = np.ones((100, 100)) * 7
g[:, 50] = -9999
assert (S.fill_gaps(g) == 7).all()
try:
    S.fill_gaps(np.where(np.arange(100) < 50, -9999.0, g))
    raise SystemExit("広い欠けを見逃した")
except RuntimeError:
    pass
assert S.ways_of({"elements": [{"type": "way", "tags": {"name": "长城路"}, "geometry": [{"lat": 5, "lon": 5}, {"lat": 6, "lon": 6}]}, {"type": "way", "tags": {"barrier": "city_wall"}, "geometry": [{"lat": 1, "lon": 1}, {"lat": 1, "lon": 2}, None, {"lat": 1, "lon": 3}]}]}) == [[(1, 1), (1, 2)]]

# 傾き 0.5 の斜面: 東へ 2m 進むと 1m 上がる
d = 1 / 3600
la0, lo0 = 40.05, 116.95
A = np.add.outer(np.zeros(361), (np.arange(361) * d + lo0 - 117) * loc.kx * .5) + 1000
dem = (A, la0, lo0, -d, d)
st = S.analyze({"line": [P(-500, 0), P(500, 0)]}, dem, loc)[3]
assert abs(st["climb"] - 500) < 2 and abs(st["slope_max_deg"] - 26.57) < .2 and st["steeper_than_45_pct"] == 0, st

# 実際の全区間: 線の実長が配分どおりか
import json
for pl in cfg["places"]:
    for q in pl["parts"]:
        js = json.loads((S.HERE / "osm" / f"{q['id']}.json").read_text(encoding="utf-8"))
        ln = S.trace(S.ways_of(js), q, cfg)["line"]
        got = sum(S.dist(a, b) for a, b in zip(ln, ln[1:]))
        assert abs(got - q["blocks"]) < 1, (q["id"], got)

legs, km, scale = S.travel(cfg)
assert abs(sum(l["blocks"] for l in legs) - cfg["travel_blocks"]) <= len(legs)
print(f"移動区間 {km:.0f}km 縮尺 1/{scale:.0f}")
if len(sys.argv) > 1:
    o = Path(sys.argv[1])
    o.mkdir(parents=True, exist_ok=True)
    S.draw_overview(o / "overview.png", cfg, legs, scale)
    yy, xx = np.mgrid[0:361, 0:361]
    hill = (900 + 120 * np.sin(xx / 17) * np.cos(yy / 23) + xx * .3, la0, lo0, -d, d)
    u, xz, h, _ = S.analyze(tr, hill, loc)
    S.draw_part(o / "part.png", part, [w1, w2, w3], tr, hill, loc, u, xz, h)
print("selftest OK")
