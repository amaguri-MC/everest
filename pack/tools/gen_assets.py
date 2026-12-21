#!/usr/bin/env python3
"""リュック（登山ザック）のテクスチャ 16 色・地面に置いたときのブロックモデル・ブロックステートを作る。

  python3 pack/tools/gen_assets.py

背負った姿は PackModel.java（ModelPart の箱）。箱の寸法・texOffs は下の BOXES と同じにしてある（変えたら両方直す）。
モデル空間（背負い用）: x=プレイヤーの左, y=下, z=前が負（背中側が正）。体の背面は z=+2、スキンの第2層は +2.25。
  リュックは z>=2.4（第2層から 0.15 離す）、腕（第2層 |x|>=3.75）にも頭（第2層の下端 y=0.5）にも入らない。
ブロック空間（地面に立てて置いた姿）: x=東, y=上, z=南。リュックの外側（背中から遠い面）が FACING（北）を向く。
  変換: bx = 8+mx, by = 12-my, bz = 12-mz。
16 色はテクスチャの掛け合わせ: 布の部分は明るさだけの絵（灰色）× 染料の色、ベルト・バックル・ファスナーは掛けない。
"""
import json
import os

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
PACK = os.path.dirname(HERE)
RES = os.path.join(PACK, "src", "main", "resources", "assets", "everest")
TW, TH = 64, 32

# マイクラの染料と同じ名前・色（DyeColor の textureDiffuseColor）
COLORS = [
    ("white", 0xF9FFFE), ("orange", 0xF9801D), ("magenta", 0xC74EBD), ("light_blue", 0x3AB3DA),
    ("yellow", 0xFED83D), ("lime", 0x80C71F), ("pink", 0xF38BAA), ("gray", 0x474F52),
    ("light_gray", 0x9D9D97), ("cyan", 0x169C9C), ("purple", 0x8932B8), ("blue", 0x3C44AA),
    ("brown", 0x835432), ("green", 0x5E7C16), ("red", 0xB02E26), ("black", 0x1D1D21),
]

# 箱: 名前, (x, y, z), (w, h, d), (u, v), 種類。モデル空間・px（PackModel.java と同じ）
BOXES = [
    ("main", (-3.0, 3.0, 2.4), (6, 9, 4), (0, 0), "main"),
    ("lid", (-3.5, 0.6, 2.45), (7, 3, 5), (20, 0), "lid"),
    ("pocket_r", (-3.75, 7.0, 2.6), (1, 4, 3), (44, 0), "pocket"),
    ("pocket_l", (2.75, 7.0, 2.6), (1, 4, 3), (52, 0), "pocket"),
    ("strap_r", (-2.0, 0.5, -2.8), (1, 8.5, 0.5), (0, 14), "strap"),
    ("strap_l", (1.0, 0.5, -2.8), (1, 8.5, 0.5), (4, 14), "strap"),
    ("sternum", (-1.0, 3.0, -2.75), (2, 0.5, 0.4), (8, 14), "strap"),
]
# 置いたときだけの肩ベルト（背中側の面に沿って垂れる）。ブロック空間 from/to と、使う uv（strap_r の前の面）
GROUND_STRAPS = [
    ("ground_strap_r", (6.0, 1.5, 9.6), (7.0, 10.0, 10.1)),
    ("ground_strap_l", (9.0, 1.5, 9.6), (10.0, 10.0, 10.1)),
]

STRAP = (0x3B, 0x42, 0x4A)
STRAP_HI = (0x56, 0x5E, 0x68)
BUCKLE = (0xB8, 0xC0, 0xC8)
ZIP = (0x4A, 0x50, 0x58)


def faces_uv(box):
    """標準の展開での各面の矩形 (u1,v1,u2,v2) px。上・下・右(-x)・前(-z)・左(+x)・後ろ(+z)。"""
    _, _, (w, h, d), (u, v), _ = box
    return {
        "top": (u + d, v, u + d + w, v + d),
        "bottom": (u + d + w, v, u + d + 2 * w, v + d),
        "right": (u, v + d, u + d, v + d + h),
        "front": (u + d, v + d, u + d + w, v + d + h),
        "left": (u + d + w, v + d, u + 2 * d + w, v + d + h),
        "back": (u + 2 * d + w, v + d, u + 2 * d + 2 * w, v + d + h),
    }


# 背負いの面 → 置いたときのブロックの面
TO_BLOCK_FACE = {"top": "up", "bottom": "down", "right": "west", "front": "south", "left": "east", "back": "north"}


def paint():
    """明るさ（布の灰色）・色を掛けない部分（RGB）・掛けるかどうかの印 を返す。"""
    gray = np.zeros((TH, TW), np.float32)
    fixed = np.zeros((TH, TW, 3), np.float32)
    dyed = np.zeros((TH, TW), bool)
    alpha = np.zeros((TH, TW), np.uint8)

    def rect_iter(r):
        u1, v1, u2, v2 = r
        for y in range(int(np.floor(v1)), int(np.ceil(v2))):
            for x in range(int(np.floor(u1)), int(np.ceil(u2))):
                yield x, y, x - int(np.floor(u1)), y - int(np.floor(v1)), int(np.ceil(u2)) - int(np.floor(u1)), int(np.ceil(v2)) - int(np.floor(v1))

    def fab(x, y, g):
        gray[y, x] = g
        dyed[y, x] = True
        alpha[y, x] = 255

    def fix(x, y, c):
        fixed[y, x] = c
        dyed[y, x] = False
        alpha[y, x] = 255

    for box in BOXES:
        name, _, _, _, kind = box
        for face, r in faces_uv(box).items():
            for x, y, i, j, w, h in rect_iter(r):
                edge = i == 0 or j == 0 or i == w - 1 or j == h - 1
                if kind == "strap":
                    fix(x, y, STRAP_HI if (j % 3 == 0 and face == "front") else STRAP)
                    continue
                g = 0.9 if (i * 3 + j) % 5 else 0.86  # 布の目（ごく薄く）
                if kind == "lid":
                    g = 1.0 if (i * 3 + j) % 5 else 0.95  # 雨蓋は少し明るく
                if edge:
                    g = 0.68  # 縁は布の色を暗く（黒にしない）
                fab(x, y, g)
                if kind == "main":
                    if face == "back":
                        # 外側: 雨蓋からのベルト 2 本、下半分に前ポケット（ファスナー）
                        if i in (1, w - 2) and j <= 1:
                            fix(x, y, STRAP)
                        elif i in (1, w - 2) and j == 2:
                            fix(x, y, BUCKLE)
                        elif j == 5 and 0 < i < w - 1:
                            fix(x, y, ZIP)
                        elif j >= 6 and not edge:
                            fab(x, y, 0.8)
                    elif face in ("left", "right"):
                        if j == 3:
                            fix(x, y, STRAP)
                            if i == (1 if face == "right" else w - 2):
                                fix(x, y, BUCKLE)
                    elif face == "front":
                        fab(x, y, 0.6 if not edge else 0.52)  # 背中に当たる当て布（暗め）
                elif kind == "lid":
                    if face == "top" and j == h // 2 and 0 < i < w - 1:
                        fix(x, y, ZIP)
                    elif face == "back" and j == 1 and 1 < i < w - 2:
                        fix(x, y, ZIP)
                    elif face == "back" and i in (1, w - 2) and j >= 1:
                        fix(x, y, STRAP)
                elif kind == "pocket":
                    if j == 0:
                        fix(x, y, (0x8A, 0x92, 0x9C))  # ゴムの口
                    elif not edge:
                        fab(x, y, 0.78 if (i + j) % 2 else 0.72)  # メッシュ
    return gray, fixed, dyed, alpha


def colorize(rgb, gray, fixed, dyed, alpha):
    c = np.array([(rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255], np.float32) / 255.0
    c = 0.14 + 0.86 * c  # 黒の染料でも真っ黒にしない
    img = np.zeros((TH, TW, 4), np.uint8)
    col = np.where(dyed[..., None], gray[..., None] * c[None, None, :], fixed / 255.0)
    img[..., :3] = np.clip(col * 255 + 0.5, 0, 255).astype(np.uint8)
    img[..., 3] = alpha
    return img


def to_block(box):
    _, (ox, oy, oz), (w, h, d), _, _ = box
    return (8 + ox, 12 - (oy + h), 12 - (oz + d)), (8 + ox + w, 12 - oy, 12 - oz)


def r4(v):
    v = round(v, 4)
    return int(v) if v == int(v) else v


def block_model(cid):
    elements = []
    for box in BOXES:
        if box[4] == "strap":
            continue  # 胸のベルトは背負ったときだけ
        fr, to = to_block(box)
        faces = {}
        for face, (u1, v1, u2, v2) in faces_uv(box).items():
            faces[TO_BLOCK_FACE[face]] = {"uv": [r4(u1 * 16 / TW), r4(v1 * 16 / TH), r4(u2 * 16 / TW), r4(v2 * 16 / TH)], "texture": "#0"}
        elements.append({"name": box[0], "from": [r4(v) for v in fr], "to": [r4(v) for v in to], "faces": faces})
    strap = next(b for b in BOXES if b[0] == "strap_r")
    su1, sv1, su2, sv2 = faces_uv(strap)["front"]
    for name, fr, to in GROUND_STRAPS:
        uv = [r4(su1 * 16 / TW), r4(sv1 * 16 / TH), r4(su2 * 16 / TW), r4(sv2 * 16 / TH)]
        faces = {"south": {"uv": uv, "texture": "#0"}, "north": {"uv": uv, "texture": "#0"}}
        # 縁（細い面）も同じベルトの色の所から
        faces["east"] = {"uv": [uv[0], uv[1], r4(uv[0] + 0.5 * 16 / TW), uv[3]], "texture": "#0"}
        faces["west"] = {"uv": [uv[0], uv[1], r4(uv[0] + 0.5 * 16 / TW), uv[3]], "texture": "#0"}
        faces["up"] = {"uv": [uv[0], uv[1], uv[2], r4(uv[1] + 0.5 * 16 / TH)], "texture": "#0"}
        faces["down"] = {"uv": [uv[0], uv[1], uv[2], r4(uv[1] + 0.5 * 16 / TH)], "texture": "#0"}
        elements.append({"name": name, "from": list(fr), "to": list(to), "faces": faces})
    return {
        "textures": {"0": f"everest:block/backpack_{cid}", "particle": f"everest:block/backpack_{cid}"},
        "elements": elements,
    }


def blockstate():
    variants = {}
    rot = {"north": 0, "east": 90, "south": 180, "west": 270}
    for cid, _ in COLORS:
        for facing, y in rot.items():
            v = {"model": f"everest:block/backpack_{cid}"}
            if y:
                v["y"] = y
            variants[f"color={cid},facing={facing}"] = v
    return {"variants": variants}


def java_boxes():
    """PackModel.java に書く行（確認用に表示）。"""
    lines = []
    for name, (x, y, z), (w, h, d), (u, v), _ in BOXES:
        lines.append(f'root.addOrReplaceChild("{name}", CubeListBuilder.create().texOffs({u}, {v}).addBox({x}F, {y}F, {z}F, {w}F, {h}F, {d}F), PartPose.ZERO);')
    return lines


def main():
    os.makedirs(os.path.join(RES, "textures", "block"), exist_ok=True)
    os.makedirs(os.path.join(RES, "models", "block"), exist_ok=True)
    os.makedirs(os.path.join(RES, "blockstates"), exist_ok=True)
    gray, fixed, dyed, alpha = paint()
    # 色を掛ける前の絵（確認用）は保存しない。16 色ぶん
    for cid, rgb in COLORS:
        Image.fromarray(colorize(rgb, gray, fixed, dyed, alpha), "RGBA").save(os.path.join(RES, "textures", "block", f"backpack_{cid}.png"))
        with open(os.path.join(RES, "models", "block", f"backpack_{cid}.json"), "w", encoding="utf-8") as fh:
            json.dump(block_model(cid), fh, indent=1)
            fh.write("\n")
    with open(os.path.join(RES, "blockstates", "backpack.json"), "w", encoding="utf-8") as fh:
        json.dump(blockstate(), fh, indent=1)
        fh.write("\n")
    print("\n".join(java_boxes()))
    print("done:", len(COLORS), "colors")


if __name__ == "__main__":
    main()
