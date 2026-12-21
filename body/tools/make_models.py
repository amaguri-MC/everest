"""コッヘル（アイテムの立体モデル）とガスバーナー（登山用: ガス缶＋五徳のブロックモデル）を作る。

  python3 body/tools/make_models.py

出力: models/item/kocher.json, models/block/gas_burner(_lit).json, models/item/gas_burner.json,
      textures/item/kocher.png, textures/block/gas_burner.png, textures/block/gas_burner_pot.png（コッヘルと同じ絵）
テクスチャは 32x32 の 1 枚に「素材の見本帳」を描き、各面はその素材の場所から面と同じ大きさ（1:1）で切り出す。
縁は黒一色にしない（地の色を暗くした色）。
"""
import json
import os

import numpy as np
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "src/main/resources/assets/everest")
FACES = ("north", "south", "east", "west", "up", "down")


def rgb(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def mul(c, f):
    return tuple(max(0, min(255, int(round(v * f)))) for v in c)


class Atlas:
    """素材ごとの長方形（px）を持つテクスチャ。"""

    def __init__(self, w, h):
        self.w, self.h = w, h
        self.px = np.zeros((h, w, 4), np.uint8)
        self.mats = {}

    def mat(self, name, x, y, w, h, painter):
        self.mats[name] = (x, y, w, h)
        for j in range(h):
            for i in range(w):
                c = painter(i, j, w, h)
                if c is not None:
                    self.px[y + j, x + i] = tuple(c) + (255,) if len(c) == 3 else c

    def uv(self, name, fw, fh, ox=0.0, oy=0.0):
        """素材 name の (ox,oy) から fw x fh px を切り出す uv（0..16）。"""
        x, y, w, h = self.mats[name]
        fw, fh = abs(fw), abs(fh)
        if fw > w + 1e-6 or fh > h + 1e-6:
            raise ValueError(f"素材 {name} が小さい: {fw}x{fh} > {w}x{h}")
        ox = min(ox, w - fw)
        oy = min(oy, h - fh)
        k = 16.0
        return [r6((x + ox) * k / self.w), r6((y + oy) * k / self.h), r6((x + ox + fw) * k / self.w), r6((y + oy + fh) * k / self.h)]

    def image(self):
        return Image.fromarray(self.px, "RGBA")


def r6(v):
    v = round(v, 4)
    return int(v) if v == int(v) else v


def face_dims(fr, to, f):
    dx, dy, dz = (to[i] - fr[i] for i in range(3))
    return {"north": (dx, dy), "south": (dx, dy), "east": (dz, dy), "west": (dz, dy), "up": (dx, dz), "down": (dx, dz)}[f]


def el(atlas, fr, to, mats, tex="#t", name=None, emit=0, skip=(), rot=None, shade=True):
    """mats: 面→素材名 か {"side":..,"up":..,"down":..} の形。"""
    fr = [r6(v) for v in fr]
    to = [r6(v) for v in to]
    faces = {}
    for f in FACES:
        if f in skip:
            continue
        m = mats.get(f) or (mats.get("side") if f in ("north", "south", "east", "west") else None) or mats.get("all")
        if m is None:
            continue
        fw, fh = face_dims(fr, to, f)
        if abs(fw) < 1e-6 or abs(fh) < 1e-6:
            continue
        face = {"uv": atlas.uv(m, fw, fh), "texture": tex}
        if emit:
            face["light_emission"] = emit
        faces[f] = face
    e = {}
    if name:
        e["name"] = name
    e.update({"from": fr, "to": to})
    if rot:
        e["rotation"] = rot
    if not shade:
        e["shade"] = False
    if emit:
        e["light_emission"] = emit
    e["faces"] = faces
    return e


def shift(els, dx=0.0, dy=0.0, dz=0.0):
    out = []
    for e in els:
        e = json.loads(json.dumps(e))
        e["from"] = [r6(e["from"][0] + dx), r6(e["from"][1] + dy), r6(e["from"][2] + dz)]
        e["to"] = [r6(e["to"][0] + dx), r6(e["to"][1] + dy), r6(e["to"][2] + dz)]
        if "rotation" in e:
            o = e["rotation"]["origin"]
            e["rotation"]["origin"] = [r6(o[0] + dx), r6(o[1] + dy), r6(o[2] + dz)]
        out.append(e)
    return out


def retex(els, tex):
    for e in els:
        for f in e["faces"].values():
            f["texture"] = tex
    return els


# ------------------------------------------------------------------ コッヘル

AL_HI, AL, AL_MID, AL_LO = rgb("eef2f5"), rgb("cdd4db"), rgb("aeb7c1"), rgb("8a95a2")
RED, RED_D = rgb("d9473c"), rgb("a8322b")


def kocher_atlas():
    a = Atlas(32, 32)

    def side(i, j, w, h):
        # 胴: 上に縁の光、目盛り、下へ少し暗く。縦の映り込み
        if j == 0:
            return AL_HI
        if j == h - 1:
            return AL_MID
        base = AL if j < h // 2 else mul(AL, 0.96)
        if i % 6 == 1:
            base = mul(base, 1.06)
        if i % 6 == 4 and 1 < j < h - 2:
            base = mul(base, 0.92)
        return base

    a.mat("side", 0, 0, 16, 6, side)

    def bottom(i, j, w, h):
        # すすけた底
        d = abs(i - 3.5) + abs(j - 3.5)
        c = mul(AL_LO, 0.8 if d < 3 else 0.9)
        return c

    a.mat("bottom", 16, 0, 8, 8, bottom)

    def lid(i, j, w, h):
        cx, cy = (w - 1) / 2, (h - 1) / 2
        r = max(abs(i - cx), abs(j - cy))
        if i == 0 or j == 0 or i == w - 1 or j == h - 1:
            return AL_MID
        if abs(r - 2.5) < 0.6:
            return AL_MID
        if i == 2 and j == 2:
            return AL_LO  # 湯気穴
        return AL_HI if (i + j) % 7 == 0 else AL

    a.mat("lid", 0, 8, 10, 10, lid)
    a.mat("lid_edge", 0, 18, 10, 2, lambda i, j, w, h: AL_MID if j == 0 else mul(AL_MID, 0.9))
    a.mat("lid_under", 10, 8, 10, 10, lambda i, j, w, h: mul(AL_MID, 0.92))
    a.mat("knob", 24, 0, 4, 4, lambda i, j, w, h: RED if j < h - 1 else RED_D)
    a.mat("wire", 28, 0, 4, 8, lambda i, j, w, h: rgb("dfe5ea") if (i + j) % 3 else rgb("b8c1ca"))
    a.mat("grip", 20, 8, 8, 6, lambda i, j, w, h: RED if (i + j) % 4 else mul(RED, 0.88))
    a.mat("grip_end", 28, 8, 4, 4, lambda i, j, w, h: RED_D)
    return a


def kocher_elements(a, tex="#t"):
    """鍋（八角の胴）＋ふた＋つまみ＋持ち手（右は開いた形、左は畳んだ形）。底 y=4、中心 x=8,z=8。"""
    S = {"side": "side", "up": "lid_under", "down": "bottom"}
    els = [
        el(a, [4, 4, 5], [12, 10, 11], S, tex, "pot_a", skip=("up",)),
        el(a, [5, 4, 4], [11, 10, 12], S, tex, "pot_b", skip=("up",)),
        el(a, [3.5, 10, 4.75], [12.5, 10.75, 11.25], {"side": "lid_edge", "up": "lid", "down": "lid_under"}, tex, "lid_a"),
        el(a, [4.75, 10, 3.5], [11.25, 10.75, 12.5], {"side": "lid_edge", "up": "lid", "down": "lid_under"}, tex, "lid_b"),
        el(a, [6.5, 10.75, 7.25], [9.5, 12, 8.75], {"all": "knob"}, tex, "knob"),
        # 開いた持ち手（東）: 針金 2 本＋赤い握り
        el(a, [12, 9, 6], [14.25, 9.5, 6.5], {"all": "wire"}, tex, "handle_wire_1"),
        el(a, [12, 9, 9.5], [14.25, 9.5, 10], {"all": "wire"}, tex, "handle_wire_2"),
        el(a, [14, 8.75, 5.75], [15.5, 9.75, 10.25], {"side": "grip", "up": "grip", "down": "grip", "east": "grip"}, tex, "handle_grip"),
        # 畳んだ持ち手（西）: 胴に沿って下向き
        el(a, [3.5, 6, 6], [4, 9.5, 6.5], {"all": "wire"}, tex, "fold_wire_1"),
        el(a, [3.5, 6, 9.5], [4, 9.5, 10], {"all": "wire"}, tex, "fold_wire_2"),
        el(a, [3.25, 5, 5.75], [4, 6.25, 10.25], {"all": "grip"}, tex, "fold_grip"),
    ]
    return els


KOCHER_DISPLAY = {
    # バニラのブロックのアイテム（block/block.json）に合わせた向き。鍋は 1 ブロックより小さいので少し大きめ
    "gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.85, 0.85, 0.85]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
    "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.75, 0.75, 0.75]},
    "head": {"rotation": [0, 0, 0], "translation": [0, 5, 0], "scale": [1, 1, 1]},
    "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.55, 0.55, 0.55]},
    "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.55, 0.55, 0.55]},
    "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 1, 0], "scale": [0.6, 0.6, 0.6]},
    "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 1, 0], "scale": [0.6, 0.6, 0.6]},
}

BLOCK_ITEM_DISPLAY = {
    # block/block.json と同じ（バーナーは背が低いので gui を少し大きく）
    "gui": {"rotation": [30, 225, 0], "translation": [0, 1, 0], "scale": [0.75, 0.75, 0.75]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
    "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.5, 0.5, 0.5]},
    "head": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
    "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
    "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
    "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
    "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
}

# ------------------------------------------------------------------ バーナー

CAN, CAN_D, CAN_L = rgb("2f62a8"), rgb("234b82"), rgb("4c82c8")
LABEL = rgb("eef1f4")
ST_HI, ST, ST_LO = rgb("c7ced6"), rgb("9aa4b0"), rgb("6f7a87")
BRASS = rgb("c9a24a")
FL_O, FL_I = rgb("4f8dff"), rgb("bfe0ff")


def burner_atlas():
    a = Atlas(32, 32)

    def can_side(i, j, w, h):
        # 青いガス缶。白い帯の表示と、縦の光
        if 2 <= j <= 3:
            c = LABEL if i % 5 != 2 else rgb("e0574a")
        else:
            c = CAN
        if i % 8 == 1:
            c = mul(c, 1.12)
        if j == h - 1:
            c = mul(c, 0.8)
        return c

    a.mat("can_side", 0, 0, 16, 6, can_side)
    a.mat("can_top", 16, 0, 8, 8, lambda i, j, w, h: CAN_L if (i in (0, w - 1) or j in (0, h - 1)) else mul(CAN_L, 0.92))
    a.mat("can_bottom", 24, 0, 8, 8, lambda i, j, w, h: CAN_D)
    a.mat("steel", 0, 8, 8, 8, lambda i, j, w, h: ST_HI if j == 0 else (ST if (i + j) % 5 else ST_LO))
    a.mat("dark", 8, 8, 6, 6, lambda i, j, w, h: ST_LO if (i + j) % 2 else mul(ST_LO, 0.85))

    def head_top(i, j, w, h):
        # 火口（穴の並び）
        if (i + j) % 2 == 0 and 0 < i < w - 1 and 0 < j < h - 1:
            return mul(ST_LO, 0.7)
        return ST
    a.mat("head_top", 14, 8, 4, 4, head_top)
    a.mat("brass", 18, 8, 4, 4, lambda i, j, w, h: BRASS if j else mul(BRASS, 1.15))
    a.mat("knob", 22, 8, 2, 2, lambda i, j, w, h: rgb("e07a2c"))
    a.mat("arm", 0, 16, 8, 8, lambda i, j, w, h: ST_HI if (i % 2 == 0) else ST)
    a.mat("arm_tip", 8, 16, 4, 4, lambda i, j, w, h: ST)

    def flame(i, j, w, h):
        cx = (w - 1) / 2
        d = abs(i - cx) / max(1, cx)
        if d < 0.35:
            return FL_I
        return FL_O
    a.mat("flame", 24, 8, 6, 6, flame)
    return a


def octagon(a, x0, x1, z0, z1, y0, y1, inset, mats, tex, name):
    return [
        el(a, [x0, y0, z0 + inset], [x1, y1, z1 - inset], mats, tex, name + "_a"),
        el(a, [x0 + inset, y0, z0], [x1 - inset, y1, z1], mats, tex, name + "_b"),
    ]


def burner_elements(a, tex="#b"):
    E = []
    E += octagon(a, 4, 12, 4, 12, 0, 5, 1, {"side": "can_side", "up": "can_top", "down": "can_bottom"}, tex, "can")
    E += octagon(a, 5, 11, 5, 11, 5, 6, 0.75, {"side": "can_top", "up": "can_top", "down": "can_bottom"}, tex, "can_shoulder")
    E.append(el(a, [7, 6, 7], [9, 7, 9], {"all": "steel"}, tex, "valve_collar"))
    E.append(el(a, [6.5, 7, 6.5], [9.5, 8, 9.5], {"all": "brass"}, tex, "stove_body"))
    E.append(el(a, [7.25, 8, 7.25], [8.75, 9.5, 8.75], {"all": "steel"}, tex, "stem"))
    E.append(el(a, [9.5, 7.25, 7.75], [12.5, 7.75, 8.25], {"all": "steel"}, tex, "valve_wire"))
    E.append(el(a, [12.25, 7, 7.5], [13.25, 8, 8.5], {"all": "knob"}, tex, "valve_knob"))
    E.append(el(a, [6, 9.5, 6], [10, 10.5, 10], {"side": "dark", "up": "head_top", "down": "dark"}, tex, "head"))
    # 五徳（4 本の腕。先が上に曲がる）
    y0, y1 = 10.5, 11.25
    E.append(el(a, [10, y0, 7.6], [13.5, y1, 8.4], {"all": "arm"}, tex, "arm_e"))
    E.append(el(a, [2.5, y0, 7.6], [6, y1, 8.4], {"all": "arm"}, tex, "arm_w"))
    E.append(el(a, [7.6, y0, 10], [8.4, y1, 13.5], {"all": "arm"}, tex, "arm_s"))
    E.append(el(a, [7.6, y0, 2.5], [8.4, y1, 6], {"all": "arm"}, tex, "arm_n"))
    E.append(el(a, [13, y1, 7.6], [13.5, 12.5, 8.4], {"all": "arm_tip"}, tex, "tip_e"))
    E.append(el(a, [2.5, y1, 7.6], [3, 12.5, 8.4], {"all": "arm_tip"}, tex, "tip_w"))
    E.append(el(a, [7.6, y1, 13], [8.4, 12.5, 13.5], {"all": "arm_tip"}, tex, "tip_s"))
    E.append(el(a, [7.6, y1, 2.5], [8.4, 12.5, 3], {"all": "arm_tip"}, tex, "tip_n"))
    # 腕の付け根（火口のまわりの輪）
    E.append(el(a, [6, y0, 7.6], [10, y1, 8.4], {"all": "arm"}, tex, "arm_ring_x"))
    E.append(el(a, [7.6, y0, 6], [8.4, y1, 10], {"all": "arm"}, tex, "arm_ring_z"))
    return E


def burner_lit_elements(a, ka):
    E = burner_elements(a, "#b")
    E.append(el(a, [6.5, 10.5, 6.5], [9.5, 11.25, 9.5], {"all": "flame"}, "#b", "flame", emit=15))
    E.append(el(a, [5.25, 10.6, 7.25], [10.75, 11.25, 8.75], {"side": "flame", "up": "flame"}, "#b", "flame_x", emit=15))
    E.append(el(a, [7.25, 10.6, 5.25], [8.75, 11.25, 10.75], {"side": "flame", "up": "flame"}, "#b", "flame_z", emit=15))
    # 五徳の上にコッヘル（底 y=11.25）
    pot = kocher_elements(ka, "#p")
    E += shift(pot, 0, 11.25 - 4, 0)
    return E


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=1, ensure_ascii=False)
        f.write("\n")


def main():
    ka = kocher_atlas()
    ba = burner_atlas()
    ka.image().save(os.path.join(RES, "textures/item/kocher.png"))
    ka.image().save(os.path.join(RES, "textures/block/gas_burner_pot.png"))
    ba.image().save(os.path.join(RES, "textures/block/gas_burner.png"))
    # 鍋を真ん中に（持ち手で東へ寄るぶん x を -1）
    write(os.path.join(RES, "models/item/kocher.json"), {
        "textures": {"t": "everest:item/kocher", "particle": "everest:item/kocher"},
        "gui_light": "side",
        "elements": shift(kocher_elements(ka, "#t"), -1, 0, 0),
        "display": KOCHER_DISPLAY,
    })
    tex = {"b": "everest:block/gas_burner", "p": "everest:block/gas_burner_pot", "particle": "everest:block/gas_burner"}
    write(os.path.join(RES, "models/block/gas_burner.json"), {"textures": tex, "elements": burner_elements(ba, "#b")})
    write(os.path.join(RES, "models/block/gas_burner_lit.json"), {"textures": tex, "elements": burner_lit_elements(ba, ka)})
    write(os.path.join(RES, "models/item/gas_burner.json"), {"parent": "everest:block/gas_burner", "gui_light": "side", "display": BLOCK_ITEM_DISPLAY})
    print("ok")


if __name__ == "__main__":
    main()
