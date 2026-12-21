"""テント（高所用ドームテント）のテクスチャ・ブロックモデル・ブロックステートを作る。

  python3 tent/tools/make_assets.py

形（テントの中心の柱を (0,0) とする「テント座標」・px。U=東 V=南 Y=床から上）:
  壁（y 0..32）  辺は 22.5° 内へ傾いた板（地面で中心から RG=37.7 → y=32 で R1=24.45。中の 3×3×2 の外）。
                 角は 4px ごとの段（45° の面取りの板が段ごとに内へ）。1 段目と 2 段目でマスが分かれる。
  屋根（y 32..44）辺は 45° の板（R1 → R2=12.45）、角は 4px ごとの段（上ほど大きく面取り）。上は y=44 の平ら。
  入口: 前の辺の真ん中（1×2）は板なし。上にひさしと巻き上げた戸。張り綱: 四隅の角から外の地面へ。
モデルは「東の辺」「南東の角」向きで作り、ブロックステートの y 回転で 4 方向にする。
要素の回転は 1 軸・-45〜45 の 22.5 刻みだけ。座標は -16〜32 の中（はみ出しは隣のマスまで）。
テクスチャは 64x64 の 1 枚（tent.png）。各面は素材の場所から面と同じ大きさ（1:1）で切り出す。縁は黒にしない。
"""
import json
import math
import os

import numpy as np
from PIL import Image

RES = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "everest")
TEX = "everest:block/tent"
FACES = ("north", "south", "east", "west", "up", "down")
T22 = math.tan(math.radians(22.5))

RG = 37.7                    # 地面での壁（中心から）
R16 = RG - 16 * T22          # y=16（1 段目の上）
R1 = RG - 32 * T22           # y=32（2 段目の上）= 24.45
TOP = 44.0                   # 屋根の平らな所
R2 = R1 - (TOP - 32)         # 45° の板の上 = 12.45
TH = 1.0                     # 板の厚さ


def r6(v):
    v = round(float(v), 4)
    return int(v) if v == int(v) else v


# ------------------------------------------------------------------ テクスチャ

YEL = (246, 196, 44)
ORA = (236, 120, 30)
YEL_IN = (250, 226, 150)
ORA_IN = (246, 178, 110)


def mul(c, f):
    return tuple(max(0, min(255, int(round(v * f)))) for v in c)


class Atlas:
    def __init__(self, w, h):
        self.w, self.h = w, h
        self.px = np.zeros((h, w, 4), np.uint8)
        self.mats = {}

    def mat(self, name, x, y, w, h, painter):
        self.mats[name] = (x, y, w, h)
        for j in range(h):
            for i in range(w):
                c = painter(i, j)
                if c is not None:
                    self.px[y + j, x + i] = tuple(c) + (255,) if len(c) == 3 else c

    def uv(self, name, fw, fh, flip_u=False):
        bottom = name.endswith("@b")  # 素材の下端にそろえて切り出す
        x, y, w, h = self.mats[name[:-2] if bottom else name]
        fw, fh = abs(fw), abs(fh)
        if fw > w + 1e-6 or fh > h + 1e-6:
            raise ValueError(f"素材 {name} が小さい: {fw:.2f}x{fh:.2f} > {w}x{h}")
        if bottom:
            y = y + h - fh
        k = 16.0
        u1, v1, u2, v2 = r6(x * k / self.w), r6(y * k / self.h), r6((x + fw) * k / self.w), r6((y + fh) * k / self.h)
        return [u2, v1, u1, v2] if flip_u else [u1, v1, u2, v2]


def fabric(base, seam_every=8, seam=0.9):
    def p(i, j):
        c = base
        if (i * 7 + j * 3) % 11 == 0:
            c = mul(c, 0.97)
        if j % seam_every == seam_every - 1:
            c = mul(base, seam)  # 縫い目
        return c
    return p


def make_atlas():
    a = Atlas(64, 64)
    a.mat("y_out", 0, 0, 20, 20, fabric(YEL))
    a.mat("y_in", 20, 0, 20, 20, fabric(YEL_IN, 8, 0.95))
    a.mat("y_edge", 40, 0, 20, 20, lambda i, j: mul(YEL, 0.74))
    a.mat("o_out", 0, 20, 20, 20, fabric(ORA))
    a.mat("o_in", 20, 20, 20, 20, fabric(ORA_IN, 8, 0.95))
    a.mat("o_edge", 40, 20, 20, 20, lambda i, j: mul(ORA, 0.72))
    # 1 段目の外側: 下 3 行は床の生地（灰色がかった黄土）
    a.mat("y_low", 0, 40, 20, 20, lambda i, j: mul((150, 128, 70), 0.95 if (i + j) % 3 else 0.9) if j >= 14 else fabric(YEL)(i, j))

    # 張り綱（斜めの線）。抜きの絵
    def guy(i, j):
        k = int(round(i * GUY_H / GUY_L))
        if j == k or (j == k + 1 and i % 2 == 0):
            return (214, 84, 46, 255)
        return (0, 0, 0, 0)
    a.mat("guy", 20, 40, 16, 16, guy)
    a.mat("stake", 36, 40, 4, 4, lambda i, j: (150, 158, 168) if j else (196, 204, 212))
    a.mat("trim", 40, 40, 2, 18, lambda i, j: (198, 82, 24) if j % 3 else (120, 120, 128))  # 入口のファスナー
    a.mat("vent", 42, 40, 6, 6, lambda i, j: mul(ORA, 0.6) if 0 < i < 5 and 0 < j < 5 else mul(ORA, 0.8))
    a.mat("trim_in", 48, 40, 2, 18, lambda i, j: (226, 140, 80))
    return a


GUY_L = 16.0  # 張り綱の板の長さ（水平の斜め距離）
GUY_H = 15.0


# ------------------------------------------------------------------ 要素

class Piece:
    """1 つの部品（モデル）。座標はテント座標で足し、書き出すときにマスの原点を引く。"""

    def __init__(self, atlas, origin):
        self.a = atlas
        self.o = np.array(origin, float)
        self.els = []

    def add(self, fr, to, mats, rot=None, name=None, flip=()):
        """mats: 面 → 素材名。無い面は描かない。rot=(axis, angle, origin) はテント座標。"""
        fr = np.array(fr, float) - self.o
        to = np.array(to, float) - self.o
        faces = {}
        d = to - fr
        dims = {"north": (d[0], d[1]), "south": (d[0], d[1]), "east": (d[2], d[1]), "west": (d[2], d[1]), "up": (d[0], d[2]), "down": (d[0], d[2])}
        for f in FACES:
            m = mats.get(f)
            if m is None:
                continue
            fw, fh = dims[f]
            if abs(fw) < 1e-6 or abs(fh) < 1e-6:
                continue
            faces[f] = {"uv": self.a.uv(m, fw, fh, f in flip), "texture": "#t"}
        e = {}
        if name:
            e["name"] = name
        e["from"] = [r6(v) for v in fr]
        e["to"] = [r6(v) for v in to]
        for v in e["from"] + e["to"]:
            if v < -16 or v > 32:
                raise ValueError(f"範囲外 {name}: {e['from']} {e['to']}")
        if rot:
            axis, ang, org = rot
            org = np.array(org, float) - self.o
            e["rotation"] = {"angle": ang, "axis": axis, "origin": [r6(v) for v in org]}
        e["faces"] = faces
        self.els.append(e)

    def model(self):
        return {"textures": {"t": TEX, "particle": "everest:block/tent_wall"}, "ambientocclusion": False, "elements": self.els}


def mats_x(out, inn, edge):
    """x に薄い板: 東=外、西=内。"""
    return {"east": out, "west": inn, "north": edge, "south": edge, "up": edge, "down": edge}


def mats_z(out, inn, edge):
    """z に薄い板: 南=外、北=内。"""
    return {"south": out, "north": inn, "east": edge, "west": edge, "up": edge, "down": edge}


def mats_y(out, inn, edge):
    """y に薄い板: 上=外、下=内。"""
    return {"up": out, "down": inn, "north": edge, "south": edge, "east": edge, "west": edge}


Y = ("y_out", "y_in", "y_edge")
O = ("o_out", "o_in", "o_edge")


def slope_x(p, r_a, y_a, r_b, y_b, v0, v1, mats, ext=0.3, name=None):
    """東の辺の板: (r_a, y_a) から (r_b, y_b) へ（内へ傾く）。z は v0..v1。"""
    dr = r_a - r_b
    dy = y_b - y_a
    L = math.hypot(dr, dy)
    ang = math.degrees(math.atan2(dr, dy))
    q = round(ang / 22.5) * 22.5
    assert abs(q - ang) < 1e-6, ang
    p.add([r_a - TH / 2, y_a - ext, v0], [r_a + TH / 2, y_a + L + ext, v1], mats_x(*mats), ("z", q, [r_a, y_a, (v0 + v1) / 2]) if q else None, name)


def chamfer(p, r, y0, y1, c0, mats, ext=0.35, name=None):
    """南東の角の 45° の板: (r, c0) から (c0, r) へ（高さ y0..y1）。"""
    L = (r - c0) * math.sqrt(2) + 2 * ext
    cx = (r + c0) / 2
    p.add([cx - L / 2, y0, cx - TH / 2], [cx + L / 2, y1, cx + TH / 2], mats_z(*mats), ("y", 45, [cx, y0, cx]), name)


def band(p, r_out, r_in, y, c0, mats, name=None):
    """南東の角の段の踏み面（45° の帯）: 面取りの線 U+V=r_out+c0 と U+V=r_in+c0 の間。"""
    L = (r_out - c0) * math.sqrt(2)
    D = (r_out - r_in) / math.sqrt(2)
    m = (r_out + r_in + 2 * c0) / 4  # 帯の中心（対角線上）
    p.add([m - L / 2, y - TH / 2, m - D / 2], [m + L / 2, y + TH / 2, m + D / 2], mats_y(*mats), ("y", 45, [m, y, m]), name)


# ---- 1 段目・2 段目の辺 ----

def side_piece(a, door=None, upper=False, skirt=False):
    """東の辺（マス (2,0) のテント座標で作る。原点 (24, dy*16, -8)）。door='a'（入口が +z 隣）/'b'（-z 隣）。
    skirt=True は地面が低い所の「すそ」（地面での壁の位置にまっすぐ立つ板）。"""
    dy = 1 if upper else 0
    p = Piece(a, (24, 16 * dy, -8))
    if skirt:
        p.add([RG - TH / 2, -0.3, -8], [RG + TH / 2, 16.3, 8], mats_x(*Y), name="skirt")
        return p
    if not upper:
        slope_x(p, RG, 0, R16, 16, -8, 8, ("y_low", "y_in", "y_edge"), name="wall_slope")
    else:
        slope_x(p, R16, 16, R1, 32, -8, 8, Y, name="wall_slope")
    if door:
        # 入口側の縁: オレンジのファスナー（外）と内側の縁取り
        z0, z1 = (6.5, 8) if door == "a" else (-8, -6.5)
        if not upper:
            slope_x(p, RG + 0.65, 0, R16 + 0.65, 16, z0, z1, ("trim", "trim_in", "trim"), ext=0, name="zip")
        else:
            slope_x(p, R16 + 0.65, 16, R1 + 0.65, 32, z0, z1, ("trim", "trim_in", "trim"), ext=0, name="zip")
    return p


def r_at(y):
    if y <= 32:
        return RG - y * T22
    return R1 - (y - 32)


def fp_ring(y):
    """壁の高さ y の外形（Q24 では面取り U+V<=r+24、それ以外は四角）。"""
    r = r_at(y)

    def f(u, v):
        if u >= 24 and v >= 24:
            return u + v <= r + 24
        return u <= r and v <= r
    return f


def fp_roof(r, a):
    def f(u, v):
        return u <= r and v <= r and u + v <= 2 * r - a
    return f


def plates(p, below, above, y, lo, hi, mats_up, mats_down, step=0.5, name="plate"):
    """高さ y の水平の板。below（下の段の外形）にあって above（上の段）に無い所は踏み面（上=外）、
    above にあって below に無い所は張り出しの裏（下=外）。外形は (U,V)→bool。
    0.5px の格子で「少しでもかかるマス」を取り、行ごとの連なりを縦にまとめて長方形にする（穴が出ないよう外へ少し余る）。"""
    n = int(round((hi - lo) / step))
    offs = [0.02, 0.25, 0.5, 0.75, 0.98]

    def any_in(f, i, j):
        u0 = lo + i * step
        v0 = lo + j * step
        return any(f(u0 + a_ * step, v0 + b_ * step) for a_ in offs for b_ in offs)

    def all_in(f, i, j):
        u0 = lo + i * step
        v0 = lo + j * step
        return all(f(u0 + a_ * step, v0 + b_ * step) for a_ in offs for b_ in offs)

    for tag, keep, drop, ms in (("tread", below, above, mats_up), ("under", above, below, mats_down)):
        grid = [[any_in(keep, i, j) and not all_in(drop, i, j) for i in range(n)] for j in range(n)]
        rects = []
        open_runs = {}
        for j in range(n + 1):
            runs = set()
            if j < n:
                i = 0
                while i < n:
                    if grid[j][i]:
                        k = i
                        while k < n and grid[j][k]:
                            k += 1
                        runs.add((i, k))
                        i = k
                    else:
                        i += 1
            for r in list(open_runs):
                if r not in runs:
                    rects.append((r[0], open_runs.pop(r), r[1], j))
            for r in runs:
                if r not in open_runs:
                    open_runs[r] = j
        for idx, (i0, j0, i1, j1) in enumerate(rects):
            dyo = 0.0 if tag == "tread" else -0.06
            p.add([lo + i0 * step, y - TH / 2 + dyo, lo + j0 * step], [lo + i1 * step, y + TH / 2 + dyo, lo + j1 * step], ms,
                  name=f"{name}_{tag}{idx}")


Y_DOWN = ("y_in", "y_out", "y_edge")
GUY_S = 40 - GUY_L / math.sqrt(2)  # 張り綱の上の端（対角線上）


def corner_piece(a, upper=False, skirt=False):
    """南東の角（マス (2,2)、原点 (24, dy*16, 24)）: 4px ごとの段。各段は 45° の面取りの板（段ごとに内へ）。
    段と段のあいだの踏み面、辺（傾いた板）とのすき間のふた（V=24 と U=24 の面）。1 段目には張り綱。"""
    dy = 1 if upper else 0
    p = Piece(a, (24, 16 * dy, 24))
    if skirt:
        chamfer(p, RG, -0.3, 16.3, 24, Y, ext=0.3, name="skirt")
        return p
    for k in range(4):
        y = 16 * dy + 4 * k
        r, rn = r_at(y), r_at(y + 4)
        mats = ("y_low@b", "y_in", "y_edge") if (not upper and k == 0) else Y
        chamfer(p, r, y, y + 4.3, 24, mats, ext=0.3, name=f"step{k}")
        if not (upper and k == 3):
            plates(p, fp_ring(y), fp_ring(y + 4), y + 4, 24, 40, mats_y(*Y), mats_y(*Y_DOWN), name=f"t{k}")
        p.add([rn, y, 24.05], [r + 0.3, y + 4, 24.55], {"south": "y_in", "north": "y_out", "up": "y_edge", "east": "y_edge"}, name=f"cap_v{k}")
        p.add([24.05, y, rn], [24.55, y + 4, r + 0.3], {"east": "y_in", "west": "y_out", "up": "y_edge", "south": "y_edge"}, name=f"cap_u{k}")
    if not upper:
        # 張り綱: 角の段の上 (GUY_S, 15) から外の地面 (40, 0) へ（対角の縦の板に線の絵。両面）＋ペグ
        s_ = GUY_S
        p.add([s_, 0, s_], [s_ + GUY_L, GUY_H, s_], {"south": "guy", "north": "guy"}, ("y", -45, [s_, 0, s_]), "guy_line", flip=("north",))
        p.add([39.4, 0, 39.4], [40.6, 1.6, 40.6], {f: "stake" for f in FACES if f != "down"}, name="stake")
    return p


# ---- 屋根 ----

ROOF_LAYERS = [32, 36, 40]


def top_piece(a):
    """真ん中（マス (0,0)、原点 (-8, 32, -8)）: 平ら＋換気口。"""
    p = Piece(a, (-8, 32, -8))
    p.add([-8, TOP - TH / 2, -8], [8, TOP + TH / 2, 8], mats_y(*O), name="top")
    p.add([-2.5, TOP + TH / 2, -2.5], [2.5, TOP + 1.5, 2.5], {f: "vent" for f in FACES if f != "down"}, name="vent")
    return p


def top_edge_piece(a, door=False):
    """東の辺の屋根（マス (1,0)、原点 (8, 32, -8)）: 45° の板＋平ら。door=True でひさしと巻いた戸。"""
    p = Piece(a, (8, 32, -8))
    slope_x(p, R1, 32, R2, TOP, -8, 8, O, ext=0.45, name="roof_slope")
    p.add([8, TOP - TH / 2, -8], [R2 + 0.6, TOP + TH / 2, 8], mats_y(*O), name="roof_flat")
    if door:
        # ひさし: 入口の上から外へ 22.5° 下がる板（幅 18）
        L = 13.9
        p.add([24.5, 34.6 - TH / 2, -9], [24.5 + L, 34.6 + TH / 2, 9], mats_y(*O), ("z", -22.5, [24.5, 34.6, 0]), "visor")
        # 巻き上げた戸（入口の上端）
        p.add([24.6, 30.6, -7.5], [26.8, 32.4, 7.5], {f: "o_edge" for f in FACES}, name="door_roll")
    return p


ROOF_CHAMFER = [7.0, 8.0, 7.0]  # 屋根の段ごとの面取り（上ほど丸く）


def top_corner_piece(a):
    """南東の角の屋根（マス (1,1)、原点 (8, 32, 8)）: 4px ごとの段。上ほど大きく面取りして丸く。
    y=32 の下の段（2 段目の上）とのあいだ・段と段のあいだ・いちばん上の平らは plates で埋める。辺の 45° の板とのすき間にふた。"""
    p = Piece(a, (8, 32, 8))
    rs = [r_at(y) for y in ROOF_LAYERS] + [R2]
    oy = ("o_in", "o_out", "o_edge")
    ring_top = fp_ring(28)
    for k, y in enumerate(ROOF_LAYERS):
        r, rn, ch = rs[k], rs[k + 1], ROOF_CHAMFER[k]
        c0 = r - ch
        # 立ち上がり: まっすぐの所（U=r と V=r）と 45° の面取り
        p.add([r - TH / 2, y - 0.3, 8], [r + TH / 2, y + 4.3, c0 + 0.3], mats_x(*O), name=f"rise_u{k}")
        p.add([8, y - 0.3, r - TH / 2], [c0 + 0.3, y + 4.3, r + TH / 2], mats_z(*O), name=f"rise_v{k}")
        chamfer(p, r, y - 0.3, y + 4.3, c0, O, ext=0.3, name=f"rise_c{k}")
        below = ring_top if k == 0 else fp_roof(rs[k - 1], ROOF_CHAMFER[k - 1])
        plates(p, below, fp_roof(r, ch), y, 8, 32, mats_y(*O), mats_y(*oy), name=f"t{k}")
        # 辺の 45° の板とのすき間のふた（V=8 と U=8 の面）
        p.add([rn, y, 7.55], [r, y + 4, 8.05], {"north": "o_out", "south": "o_in", "up": "o_edge", "east": "o_edge"}, name=f"cap_v{k}")
        p.add([7.55, y, rn], [8.05, y + 4, r], {"west": "o_out", "east": "o_in", "up": "o_edge", "south": "o_edge"}, name=f"cap_u{k}")
    # いちばん上の平ら（y=44）
    plates(p, fp_roof(rs[2], ROOF_CHAMFER[2]), lambda u, v: False, TOP, 8, 24, mats_y(*O), mats_y(*oy), name="flat")
    return p


# ------------------------------------------------------------------ 書き出し

WALL_PIECES = {
    "side": lambda a: side_piece(a),
    "side_door_a": lambda a: side_piece(a, "a"),
    "side_door_b": lambda a: side_piece(a, "b"),
    "side_upper": lambda a: side_piece(a, upper=True),
    "side_upper_door_a": lambda a: side_piece(a, "a", upper=True),
    "side_upper_door_b": lambda a: side_piece(a, "b", upper=True),
    "corner": lambda a: corner_piece(a),
    "corner_upper": lambda a: corner_piece(a, upper=True),
    "skirt": lambda a: side_piece(a, skirt=True),
    "skirt_corner": lambda a: corner_piece(a, skirt=True),
}
ROOF_PIECES = {
    "top": top_piece,
    "top_edge": lambda a: top_edge_piece(a),
    "top_door": lambda a: top_edge_piece(a, True),
    "top_corner": top_corner_piece,
}
FACING_Y = {"east": 0, "south": 90, "west": 180, "north": 270}


def blockstate(pieces):
    v = {}
    for f, y in FACING_Y.items():
        for name in pieces:
            e = {"model": f"everest:block/tent_{name}"}
            if y:
                e["y"] = y
            v[f"facing={f},piece={name}"] = e
    return {"variants": v}


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as fh:
        json.dump(obj, fh, indent=1, ensure_ascii=False)
        fh.write("\n")


def particle(base, seam, name):
    img = Image.new("RGBA", (16, 16), base + (255,))
    px = img.load()
    for y in range(16):
        for x in range(16):
            if (x * 7 + y * 3) % 11 == 0:
                px[x, y] = mul(base, 0.97) + (255,)
            if y % 8 == 7:
                px[x, y] = mul(base, seam) + (255,)
    img.save(os.path.join(RES, "textures", "block", name + ".png"))


def item_icon():
    """持ち物欄のアイコン（ドーム・入口・張り綱）。縁は黒にせず暗い色。"""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    y_d = mul(YEL, 0.66) + (255,)
    o_d = mul(ORA, 0.62) + (255,)
    rows = {3: (6, 9), 4: (4, 11), 5: (3, 12), 6: (2, 13), 7: (2, 13), 8: (2, 13), 9: (1, 14), 10: (1, 14), 11: (1, 14), 12: (1, 14)}
    for y, (a0, b0) in rows.items():
        for x in range(a0, b0 + 1):
            px[x, y] = (ORA if y <= 6 else YEL) + (255,)
        px[a0, y] = o_d if y <= 6 else y_d
        px[b0, y] = o_d if y <= 6 else y_d
    for x in range(6, 10):
        px[x, 2] = o_d
    for x in range(1, 15):
        px[x, 13] = y_d
    for y in range(8, 13):
        for x in (7, 8):
            px[x, y] = (120, 74, 30, 255)
    for x in range(5, 11):
        px[x, 7] = o_d  # ひさし
    px[0, 14] = (214, 84, 46, 255)
    px[15, 14] = (214, 84, 46, 255)
    img.save(os.path.join(RES, "textures", "item", "tent.png"))


def main():
    a = make_atlas()
    os.makedirs(os.path.join(RES, "textures", "block"), exist_ok=True)
    Image.fromarray(a.px, "RGBA").save(os.path.join(RES, "textures", "block", "tent.png"))
    particle(YEL, 0.9, "tent_wall")
    particle(ORA, 0.9, "tent_roof")
    item_icon()
    mdir = os.path.join(RES, "models", "block")
    for old in os.listdir(mdir):
        if old.startswith("tent_"):
            os.remove(os.path.join(mdir, old))
    for name, fn in WALL_PIECES.items():
        write(os.path.join(mdir, f"tent_{name}.json"), fn(a).model())
    for name, fn in ROOF_PIECES.items():
        m = fn(a).model()
        m["textures"]["particle"] = "everest:block/tent_roof"
        write(os.path.join(mdir, f"tent_{name}.json"), m)
    write(os.path.join(RES, "blockstates", "tent_wall.json"), blockstate(WALL_PIECES))
    write(os.path.join(RES, "blockstates", "tent_roof.json"), blockstate(ROOF_PIECES))
    print("ok", len(WALL_PIECES) + len(ROOF_PIECES), "models")


if __name__ == "__main__":
    main()
