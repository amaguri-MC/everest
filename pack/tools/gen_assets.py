#!/usr/bin/env python3
"""リュック（登山ザック）のテクスチャ・ブロックモデル・ブロックステート・見本画像を作る。

  python3 pack/tools/gen_assets.py [--preview-dir DIR]

モデル空間（背負い用・ModelPart と同じ）: x=プレイヤーの左, y=下, z=前が負（背中側が正）。体の背面は z=+2。
ブロック空間（置いた姿）: x=東, y=上, z=南。リュックの外側（背中側）が FACING を向く。
変換: bx = 8+mx, by = 12-my, bz = 12-mz（ここだけ z が反転）。
テクスチャは 64x32 の 1 枚で、箱ごとに標準の展開（上・下・左・前・右・後）。16 色ぶん作る。
"""
import json
import os
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
PACK = os.path.dirname(HERE)
RES = os.path.join(PACK, "src", "main", "resources", "assets", "everest")
TW, TH = 64, 32

# マイクラの染料と同じ名前・色味（DyeColor の textureDiffuseColor）。(id, 日本語, RGB)
COLORS = [
    ("white", "白", 0xF9FFFE), ("orange", "オレンジ", 0xF9801D), ("magenta", "赤紫", 0xC74EBD),
    ("light_blue", "空色", 0x3AB3DA), ("yellow", "黄", 0xFED83D), ("lime", "黄緑", 0x80C71F),
    ("pink", "ピンク", 0xF38BAA), ("gray", "灰", 0x474F52), ("light_gray", "薄灰", 0x9D9D97),
    ("cyan", "青緑", 0x169C9C), ("purple", "紫", 0x8932B8), ("blue", "青", 0x3C44AA),
    ("brown", "茶", 0x835432), ("green", "緑", 0x5E7C16), ("red", "赤", 0xB02E26),
    ("black", "黒", 0x1D1D21),
]

# 箱: (名前, (ox,oy,oz), (w,h,d), (u,v), 種類)  モデル空間・px。z は体(z=2)から 0.05 離す。
Z0 = 2.05
BOXES = [
    ("main", (-3, 1, Z0), (6, 9, 4), (0, 0), "main"),
    ("lid", (-3.5, -1, Z0), (7, 3, 5), (22, 0), "lid"),
    ("pocket_r", (-5, 4, Z0), (2, 5, 3), (46, 0), "pocket"),
    ("pocket_l", (3, 4, Z0), (2, 5, 3), (0, 14), "pocket"),
    ("roll", (-3.5, 10, Z0), (7, 2, 3), (12, 14), "roll"),
]
ROLL_RGB = (0x6E, 0x7C, 0x88)


def faces_uv(box):
    """各面の uv 矩形 (u1,v1,u2,v2)（px）。上・下・北(外側=後)・南(前)・東・西。"""
    _, _, (w, h, d), (u, v), _ = box
    return {
        "up": (u + d, v, u + d + w, v + d),
        "down": (u + d + w, v, u + d + 2 * w, v + d),
        "west": (u, v + d, u + d, v + d + h),
        "south": (u + d, v + d, u + d + w, v + d + h),
        "east": (u + d + w, v + d, u + 2 * d + w, v + d + h),
        "north": (u + 2 * d + w, v + d, u + 2 * d + 2 * w, v + d + h),
    }


def mix(c, f):
    return tuple(int(max(0, min(255, round(x * f)))) for x in c)


def lerp(a, b, t):
    return tuple(int(round(x * (1 - t) + y * t)) for x, y in zip(a, b))


def lum(c):
    return (0.3 * c[0] + 0.59 * c[1] + 0.11 * c[2]) / 255.0


def accent(c, amount=0.28):
    """地の色より少し明るい／暗い差し色（暗い色は明るく、明るい色は暗く）。"""
    if lum(c) < 0.45:
        return lerp(c, (255, 255, 255), amount)
    return mix(c, 1.0 - amount)


def paint_atlas(rgb):
    base = ((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255)
    img = np.zeros((TH, TW, 4), dtype=np.uint8)
    shade = {"up": 1.06, "down": 0.78, "north": 1.0, "south": 0.9, "east": 0.94, "west": 0.94}
    for box in BOXES:
        kind = box[4]
        if kind == "main":
            col = base
        elif kind == "lid":
            col = mix(base, 0.9)
        elif kind == "pocket":
            col = mix(base, 0.96)
        else:
            col = ROLL_RGB
        for fname, (u1, v1, u2, v2) in faces_uv(box).items():
            fc = mix(col, shade[fname])
            edge = mix(col, shade[fname] * 0.7)  # 縁は黒でなく、地の色を暗くした色
            for y in range(int(v1), int(v2)):
                for x in range(int(u1), int(u2)):
                    c = fc
                    # 生地の織り目（ごく弱い市松）
                    if (x + y) % 2 == 0:
                        c = mix(c, 0.975)
                    on_edge = x in (int(u1), int(u2) - 1) or y in (int(v1), int(v2) - 1)
                    if on_edge:
                        c = edge
                    img[y, x] = (*c, 255)
        paint_details(img, box, base, shade)
    return img


def put(img, x, y, c):
    img[int(y), int(x)] = (*c, 255)


def paint_details(img, box, base, shade):
    kind = box[4]
    fu = faces_uv(box)
    acc = accent(base)
    if kind == "main":
        # 背中側（北）: 横のベルト＋バックル、下に小さなポケットの縫い目
        u1, v1, u2, v2 = [int(t) for t in fu["north"]]
        band = mix(acc, shade["north"])
        for x in range(u1 + 1, u2 - 1):
            put(img, x, v1 + 3, band)
            put(img, x, v1 + 4, band)
        buckle = (0xD8, 0xD2, 0xBE)
        put(img, (u1 + u2) // 2 - 1, v1 + 3, buckle)
        put(img, (u1 + u2) // 2, v1 + 3, buckle)
        put(img, (u1 + u2) // 2 - 1, v1 + 4, mix(buckle, 0.8))
        put(img, (u1 + u2) // 2, v1 + 4, mix(buckle, 0.8))
        stitch = mix(acc, 0.9)
        for x in range(u1 + 1, u2 - 1, 2):
            put(img, x, v2 - 3, stitch)
        # 側面にコンプレッションストラップ
        for key in ("east", "west"):
            a1, b1, a2, b2 = [int(t) for t in fu[key]]
            for x in range(a1 + 1, a2 - 1):
                put(img, x, b1 + 3, mix(acc, shade[key]))
    elif kind == "lid":
        u1, v1, u2, v2 = [int(t) for t in fu["up"]]
        for y in range(v1 + 1, v2 - 1):
            put(img, (u1 + u2) // 2, y, mix(acc, shade["up"]))
        u1, v1, u2, v2 = [int(t) for t in fu["north"]]
        for x in range(u1 + 1, u2 - 1, 2):
            put(img, x, v2 - 2, mix(acc, shade["north"]))
        # 雨蓋の留め具（前側へ垂れる）
        put(img, (u1 + u2) // 2, v2 - 1, (0xD8, 0xD2, 0xBE))
    elif kind == "pocket":
        u1, v1, u2, v2 = [int(t) for t in fu["north"]]
        for x in range(u1 + 1, u2 - 1):
            put(img, x, v1 + 1, mix(acc, shade["north"]))
        for key in ("east", "west"):
            a1, b1, a2, b2 = [int(t) for t in fu[key]]
            for y in range(b1 + 1, b2 - 1):
                put(img, (a1 + a2) // 2, y, mix(acc, shade[key] * 0.95))
    elif kind == "roll":
        # 銀マット: 端面に渦、側に帯
        for key in ("east", "west"):
            a1, b1, a2, b2 = [int(t) for t in fu[key]]
            put(img, (a1 + a2) // 2, (b1 + b2) // 2, mix(ROLL_RGB, 0.7))
        u1, v1, u2, v2 = [int(t) for t in fu["north"]]
        for x in range(u1 + 1, u2 - 1):
            put(img, x, (v1 + v2) // 2, mix(ROLL_RGB, 0.82))


# ---- ブロックモデル ----
def to_block(box):
    _, (ox, oy, oz), (w, h, d), _, _ = box
    return (8 + ox, 12 - (oy + h), 12 - (oz + d)), (8 + ox + w, 12 - oy, 12 - oz)


def block_model(color_id):
    elements = []
    for box in BOXES:
        (x1, y1, z1), (x2, y2, z2) = to_block(box)
        faces = {}
        for fname, (u1, v1, u2, v2) in faces_uv(box).items():
            faces[fname] = {
                "uv": [round(u1 * 16 / TW, 4), round(v1 * 16 / TH, 4), round(u2 * 16 / TW, 4), round(v2 * 16 / TH, 4)],
                "texture": "#0",
            }
        elements.append({"name": box[0], "from": [x1, y1, z1], "to": [x2, y2, z2], "faces": faces})
    return {
        "texture_size": [TW, TH],
        "textures": {"0": f"everest:block/backpack_{color_id}", "particle": f"everest:block/backpack_{color_id}"},
        "elements": elements,
    }


def blockstate():
    variants = {}
    rot = {"north": 0, "east": 90, "south": 180, "west": 270}
    for cid, _, _ in COLORS:
        for facing, y in rot.items():
            v = {"model": f"everest:block/backpack_{cid}"}
            if y:
                v["y"] = y
            variants[f"color={cid},facing={facing}"] = v
    return {"variants": variants}


# ---- 見本画像（光線で箱を描く簡易レンダラ。ブロック空間）----
class Part:
    def __init__(self, lo, hi, uvs=None, atlas=None, flat=None):
        self.lo = np.array(lo, float)
        self.hi = np.array(hi, float)
        self.uvs = uvs
        self.atlas = atlas
        self.flat = flat


FACE_N = {"up": (0, 1, 0), "down": (0, -1, 0), "north": (0, 0, -1), "south": (0, 0, 1), "east": (1, 0, 0), "west": (-1, 0, 0)}
LIGHT = {"up": 1.0, "down": 0.8, "north": 0.97, "south": 0.97, "east": 0.9, "west": 0.9}


def pack_parts(atlas):
    parts = []
    for box in BOXES:
        lo, hi = to_block(box)
        parts.append(Part(lo, hi, faces_uv(box), atlas))
    return parts


def mannequin_parts(jacket=(0x3F, 0x5F, 0x8F), pants=(0x2E, 0x34, 0x3E), skin=(0xC8, 0xA0, 0x80), hat=(0xD9, 0x6A, 0x2B)):
    """顔なしのマネキン（見本用。モデル空間 → ブロック空間 bx=8+mx, by=12-my, bz=12-mz）。"""
    def box(ox, oy, oz, w, h, d, c):
        return Part((8 + ox, 12 - (oy + h), 12 - (oz + d)), (8 + ox + w, 12 - oy, 12 - oz), flat=c)
    return [
        box(-4, 0, -2, 8, 12, 4, jacket), box(-8, 0, -2, 4, 12, 4, jacket), box(4, 0, -2, 4, 12, 4, jacket),
        box(-4, 12, -2, 4, 12, 4, pants), box(0, 12, -2, 4, 12, 4, pants),
        box(-4, -8, -4, 8, 8, 8, skin), box(-4.3, -9, -4.3, 8.6, 3, 8.6, hat),
    ]


def face_tex(part, fname, p, t=None):
    """面上の点 p（Nx3）から uv(px) を引く。ブロックモデルの面向きの規約。"""
    u1, v1, u2, v2 = part.uvs[fname]
    lo, hi = part.lo, part.hi
    def frac(a, a0, a1):
        return (a - a0) / (a1 - a0)
    if fname == "north":
        s, t_ = 1 - frac(p[:, 0], lo[0], hi[0]), 1 - frac(p[:, 1], lo[1], hi[1])
    elif fname == "south":
        s, t_ = frac(p[:, 0], lo[0], hi[0]), 1 - frac(p[:, 1], lo[1], hi[1])
    elif fname == "east":
        s, t_ = 1 - frac(p[:, 2], lo[2], hi[2]), 1 - frac(p[:, 1], lo[1], hi[1])
    elif fname == "west":
        s, t_ = frac(p[:, 2], lo[2], hi[2]), 1 - frac(p[:, 1], lo[1], hi[1])
    elif fname == "up":
        s, t_ = frac(p[:, 0], lo[0], hi[0]), frac(p[:, 2], lo[2], hi[2])
    else:
        s, t_ = frac(p[:, 0], lo[0], hi[0]), 1 - frac(p[:, 2], lo[2], hi[2])
    u = np.clip(u1 + s * (u2 - u1), u1, u2 - 1e-3)
    v = np.clip(v1 + t_ * (v2 - v1), v1, v2 - 1e-3)
    return u.astype(int), v.astype(int)


def render(parts, azim_deg, elev_deg, size=360, ppu=8.0, target=(8, 8, 8), bg=(0xE9, 0xEE, 0xF2), ground=None):
    """光線で描く。azim: 0=北から見る, 90=東から見る。ppu: 1 単位あたり画素。"""
    az, el = np.radians(azim_deg), np.radians(elev_deg)
    w = np.array([np.sin(az) * np.cos(el), np.sin(el), -np.cos(az) * np.cos(el)])  # 対象 → 視点
    d = -w
    up = np.array([0, 1.0, 0])
    r = np.cross(d, up)
    r /= np.linalg.norm(r)
    s = np.cross(r, d)
    s /= np.linalg.norm(s)
    ys, xs = np.mgrid[0:size, 0:size]
    sx = (xs - size / 2 + 0.5) / ppu
    sy = -(ys - size / 2 + 0.5) / ppu
    org = np.array(target, float)[None, None, :] + r * sx[..., None] + s * sy[..., None] + w * 200
    img = np.zeros((size, size, 3), float)
    img[:] = bg
    zbuf = np.full((size, size), np.inf)
    allparts = list(parts)
    if ground is not None:
        allparts.append(ground)
    for part in allparts:
        with np.errstate(divide="ignore", invalid="ignore"):
            inv = np.where(np.abs(d) > 1e-9, 1.0 / d, 1e9)
            t1 = (part.lo - org) * inv
            t2 = (part.hi - org) * inv
        tmin = np.minimum(t1, t2)
        tmax = np.maximum(t1, t2)
        tn = tmin.max(axis=2)
        tf = tmax.min(axis=2)
        hit = (tf >= tn) & (tn > 0) & (tn < zbuf)
        if not hit.any():
            continue
        axis = tmin.argmax(axis=2)
        pts = org + d * tn[..., None]
        for ax in range(3):
            m = hit & (axis == ax)
            if not m.any():
                continue
            sign = -1 if d[ax] > 0 else 1
            fname = {(0, 1): "east", (0, -1): "west", (1, 1): "up", (1, -1): "down", (2, 1): "south", (2, -1): "north"}[(ax, sign)]
            p = pts[m]
            if part.flat is not None:
                col = np.tile(np.array(part.flat, float), (p.shape[0], 1))
            else:
                u, v = face_tex(part, fname, p)
                px = part.atlas[v, u]
                col = px[:, :3].astype(float)
                a = px[:, 3] > 0
                col[~a] = np.array(part.flat if part.flat is not None else (255, 0, 255))
            col = col * LIGHT[fname]
            img[m] = col
            zbuf[m] = tn[m]
    return Image.fromarray(np.clip(img, 0, 255).astype(np.uint8), "RGB")


def font(size):
    for p in ("/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc", "/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc"):
        if os.path.exists(p):
            return ImageFont.truetype(p, size)
    return ImageFont.load_default()


def previews(outdir, atlas_red, atlases):
    os.makedirs(outdir, exist_ok=True)
    ground = Part((-40, -2, -40), (56, 0, 56), flat=(0xB9, 0xC7, 0xD3))
    # 1) 背負った後ろ姿（北から見る = プレイヤーが南向きで背中が北側）
    worn = mannequin_parts() + pack_parts(atlas_red)
    a = render(worn, 0, 12, size=420, ppu=9.0, target=(8, 6, 8))
    b = render(worn, 125, 14, size=420, ppu=9.0, target=(8, 6, 8))
    c = render(worn, 90, 4, size=420, ppu=9.0, target=(8, 6, 8))
    sheet = Image.new("RGB", (420 * 3, 450), (0xE9, 0xEE, 0xF2))
    for i, im in enumerate((a, b, c)):
        sheet.paste(im, (420 * i, 30))
    dr = ImageDraw.Draw(sheet)
    f = font(18)
    for i, t in enumerate(("後ろ姿", "斜め後ろ", "横")):
        dr.text((420 * i + 12, 4), t, fill=(60, 70, 80), font=f)
    sheet.save(os.path.join(outdir, "preview_worn.png"))
    # 2) 地面に置いた姿（4 方向）
    placed = pack_parts(atlas_red)
    shots = [render(placed, az, 28, size=300, ppu=14.0, target=(8, 5, 8), ground=ground) for az in (0, 90, 180, 270)]
    sheet = Image.new("RGB", (300 * 4, 330), (0xE9, 0xEE, 0xF2))
    dr = ImageDraw.Draw(sheet)
    for i, (im, t) in enumerate(zip(shots, ("外側（北から）", "東から", "前（南から）", "西から"))):
        sheet.paste(im, (300 * i, 30))
        dr.text((300 * i + 10, 4), t, fill=(60, 70, 80), font=f)
    sheet.save(os.path.join(outdir, "preview_placed.png"))
    # 3) 16 色
    cell = 190
    sheet = Image.new("RGB", (cell * 4, (cell + 26) * 4), (0xE9, 0xEE, 0xF2))
    dr = ImageDraw.Draw(sheet)
    f2 = font(16)
    for i, (cid, ja, _) in enumerate(COLORS):
        im = render(pack_parts(atlases[cid]), 335, 24, size=cell, ppu=9.5, target=(8, 6, 8))
        x, y = (i % 4) * cell, (i // 4) * (cell + 26)
        sheet.paste(im, (x, y + 26))
        dr.text((x + 8, y + 3), f"{ja}  {cid}", fill=(40, 50, 60), font=f2)
    sheet.save(os.path.join(outdir, "preview_colors.png"))


def main():
    outdir = "/home/claude/agent/tasks/W12"
    if "--preview-dir" in sys.argv:
        outdir = sys.argv[sys.argv.index("--preview-dir") + 1]
    os.makedirs(os.path.join(RES, "textures", "block"), exist_ok=True)
    os.makedirs(os.path.join(RES, "models", "block"), exist_ok=True)
    os.makedirs(os.path.join(RES, "blockstates"), exist_ok=True)
    atlases = {}
    for cid, _, rgb in COLORS:
        atlas = paint_atlas(rgb)
        atlases[cid] = atlas
        Image.fromarray(atlas, "RGBA").save(os.path.join(RES, "textures", "block", f"backpack_{cid}.png"))
        with open(os.path.join(RES, "models", "block", f"backpack_{cid}.json"), "w", encoding="utf-8") as fh:
            json.dump(block_model(cid), fh, indent=1)
    with open(os.path.join(RES, "blockstates", "backpack.json"), "w", encoding="utf-8") as fh:
        json.dump(blockstate(), fh, indent=1)
    previews(outdir, atlases["red"], atlases)
    print("done:", len(COLORS), "colors")


if __name__ == "__main__":
    main()
