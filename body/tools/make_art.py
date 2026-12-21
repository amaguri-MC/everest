"""体温まわりのドット絵・音・見本画像を作る（Pillow / numpy / ffmpeg）。
  python3 body/tools/make_art.py [preview の出力先]
出力: body/src/main/resources/assets/everest/{textures,sounds}、見本 preview_*.png
縁は黒一色にしない（隣の色を暗くした色）。"""
import os, sys, math, wave, subprocess, struct
import numpy as np
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "src/main/resources/assets/everest")
PREV = sys.argv[1] if len(sys.argv) > 1 else "/home/claude/agent/tasks/W10"


def rgb(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def dark(c, f=0.55):
    return tuple(max(8, int(v * f)) for v in c)


class Img:
    def __init__(self, w=16, h=16):
        self.w, self.h = w, h
        self.px = [[None] * w for _ in range(h)]

    def set(self, x, y, c):
        if 0 <= x < self.w and 0 <= y < self.h:
            self.px[y][x] = c

    def rect(self, x0, y0, x1, y1, cols):
        """x0..x1, y0..y1（両端含む）。cols は列ごとの色（長さ x1-x0+1）か単色。"""
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                c = cols[x - x0] if isinstance(cols, list) else cols
                self.set(x, y, c)

    def outline(self, f=0.55):
        """形の外側 1 マスに、隣の色を暗くした縁を付ける（黒一色にしない）。"""
        add = {}
        for y in range(self.h):
            for x in range(self.w):
                if self.px[y][x] is not None:
                    continue
                best = None
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    nx, ny = x + dx, y + dy
                    if 0 <= nx < self.w and 0 <= ny < self.h and self.px[ny][nx] is not None:
                        c = self.px[ny][nx]
                        if best is None or sum(c) < sum(best):
                            best = c
                if best is not None:
                    add[(x, y)] = dark(best, f)
        for (x, y), c in add.items():
            self.px[y][x] = c

    def image(self):
        im = Image.new("RGBA", (self.w, self.h), (0, 0, 0, 0))
        for y in range(self.h):
            for x in range(self.w):
                c = self.px[y][x]
                if c is not None:
                    im.putpixel((x, y), c + (255,))
        return im


# ---- パレット ----
AL = [rgb("e6eaee"), rgb("c9d0d8"), rgb("aab3be"), rgb("8d97a5")]      # アルミ（明→暗）
STEEL = [rgb("b9c0c8"), rgb("98a1ac"), rgb("78828f")]
RED = [rgb("e0584a"), rgb("bf4036"), rgb("96302b")]
YEL = [rgb("f4c542"), rgb("e0a52e"), rgb("bd8424")]
BLUE = [rgb("4f7fc0"), rgb("3c64a0")]
FLAME_O = rgb("ff9a2e")
FLAME_Y = rgb("ffd75a")
FLAME_B = rgb("6fb3ff")


def kocher_item():
    im = Img()
    # つまみ
    im.rect(7, 2, 8, 3, [RED[0], RED[1]])
    # ふた
    im.rect(3, 4, 12, 5, [AL[0], AL[0], AL[1], AL[1], AL[1], AL[1], AL[2], AL[2], AL[3], AL[3]])
    # 本体
    body = [AL[0], AL[1], AL[1], AL[1], AL[1], AL[1], AL[2], AL[2], AL[3], AL[3]]
    im.rect(3, 6, 12, 12, body)
    for x in range(3, 13):
        im.set(x, 6, AL[3] if x > 9 else AL[2])
    # 取っ手（赤）
    im.rect(0, 7, 2, 8, RED[0])
    im.rect(0, 9, 2, 9, RED[1])
    # 底
    im.rect(4, 13, 11, 13, AL[3])
    # ふたの隙間の光
    for x in range(4, 8):
        im.set(x, 8, AL[0])
    im.outline()
    return im


def burner_item():
    im = Img()
    # ゴトク（鍋を載せる 3 つの爪）
    for x in (2, 3):
        im.set(x, 3, STEEL[0])
    for x in (7, 8):
        im.set(x, 3, STEEL[0])
    for x in (12, 13):
        im.set(x, 3, STEEL[1])
    im.rect(2, 4, 13, 4, [STEEL[0]] * 6 + [STEEL[1]] * 4 + [STEEL[2]] * 2 + [STEEL[2]] * 0 if False else
            [STEEL[0], STEEL[0], STEEL[0], STEEL[1], STEEL[1], STEEL[1], STEEL[1], STEEL[1], STEEL[1], STEEL[2], STEEL[2], STEEL[2]])
    # バーナーヘッド
    im.rect(5, 5, 10, 6, [STEEL[0], STEEL[1], rgb("56606c"), rgb("56606c"), STEEL[1], STEEL[2]])
    # 首
    im.rect(7, 7, 8, 8, [STEEL[1], STEEL[2]])
    # ボンベ
    can = [YEL[0], YEL[0], YEL[1], YEL[1], YEL[2], YEL[2]]
    im.rect(5, 9, 10, 14, can)
    im.rect(5, 11, 10, 11, [BLUE[0]] * 3 + [BLUE[1]] * 3)
    im.rect(5, 14, 10, 14, [YEL[2]] * 6)
    # つまみ（赤）
    im.rect(11, 8, 13, 9, [RED[0], RED[1], RED[2]])
    im.set(11, 7, STEEL[1])
    im.outline()
    return im


def burner_block_tex():
    """16x16。領域: A(0-5,0-5)=ボンベ側面, B(6-11,0-5)=ヘッド, C(12-15,0-5)=炎, D(0-15,7-9)=ゴトク, E(0-15,10-15)=つまみ"""
    im = Img()
    # A ボンベ
    can_cols = [YEL[0], YEL[0], YEL[1], YEL[1], YEL[2], YEL[2]]
    im.rect(0, 0, 5, 5, can_cols)
    im.rect(0, 0, 5, 0, [STEEL[0]] * 3 + [STEEL[1]] * 3)       # キャップ
    im.rect(0, 3, 5, 3, [BLUE[0]] * 3 + [BLUE[1]] * 3)         # 青い帯
    im.rect(0, 5, 5, 5, [YEL[2]] * 6)
    # B ヘッド（穴のある金属）
    im.rect(6, 0, 11, 5, STEEL[1])
    for y in range(6):
        for x in range(6):
            if (x + y) % 2 == 0:
                im.set(6 + x, y, STEEL[0])
    for (x, y) in ((1, 1), (3, 1), (2, 3), (4, 3), (1, 4)):
        im.set(6 + x, y, rgb("56606c"))
    # C 炎（下が青、上が橙〜黄）
    for y in range(6):
        for x in range(4):
            if y <= 1:
                c = FLAME_Y
            elif y <= 3:
                c = FLAME_O
            else:
                c = FLAME_B
            im.set(12 + x, y, c)
    # D ゴトク
    for y in range(7, 10):
        for x in range(16):
            im.set(x, y, STEEL[0] if y == 7 else STEEL[1] if y == 8 else STEEL[2])
    # E つまみ（赤）
    for y in range(10, 16):
        for x in range(16):
            im.set(x, y, RED[0] if y < 12 else RED[1] if y < 14 else RED[2])
    return im


def pot_block_tex():
    """16x16。領域: 本体(0-7,0-7)=アルミ+輪, ふた(8-15,0-7), 取っ手(0-3,8-11)=赤, つまみ(4-7,8-11)=濃い灰"""
    im = Img()
    for y in range(8):
        for x in range(8):
            c = AL[1] if y % 4 != 3 else AL[2]
            if x == 0:
                c = AL[0]
            if x >= 6:
                c = AL[3] if y % 4 == 3 else AL[2]
            im.set(x, y, c)
    for y in range(8):
        for x in range(8):
            c = AL[0] if (x + y) % 5 else AL[1]
            if x >= 6:
                c = AL[2]
            im.set(8 + x, y, c)
    for (x, y) in ((11, 3), (12, 3), (11, 4), (12, 4)):
        im.set(x, y, rgb("6b7580"))     # ふたの蒸気穴
    for y in range(8, 12):
        for x in range(4):
            im.set(x, y, RED[0] if y < 10 else RED[1])
    for y in range(8, 12):
        for x in range(4, 8):
            im.set(x, y, rgb("6b7580") if x < 6 else rgb("56606c"))
    return im


def frost_icon_unused():
    pass


# ---- 簡易の立体プレビュー（箱を斜めから見る）----
def box_faces(frm, to, faces):
    return (frm, to, faces)


def render_boxes(boxes, texs, scale=14, size=(26, 26)):
    """boxes: [(from, to, {face: (tex名, [u0,v0,u1,v1])})]。上・南・東の 3 面だけを等角で描く。"""
    W, H = size[0] * scale, size[1] * scale
    img = Image.new("RGBA", (W, H), (48, 56, 68, 255))
    zbuf = {}
    cx, cy = W // 2, H * 0.62

    def proj(x, y, z):
        # 等角: x は右下、z は左下、y は上
        sx = (x - z) * 0.866
        sy = (x + z) * 0.5 - y
        return cx + sx * scale * 0.9, cy + sy * scale * 0.9

    shade = {"up": 1.0, "south": 0.82, "east": 0.68}
    for frm, to, faces in boxes:
        x0, y0, z0 = frm
        x1, y1, z1 = to
        for face, (tn, uv) in faces.items():
            if face not in shade:
                continue
            tex = texs[tn]
            u0, v0, u1, v1 = uv
            n = 48
            for i in range(n):
                for j in range(n):
                    a = (i + 0.5) / n
                    b = (j + 0.5) / n
                    if face == "up":
                        x, y, z = x0 + (x1 - x0) * a, y1, z0 + (z1 - z0) * b
                        ua, vb = a, b
                    elif face == "south":
                        x, y, z = x0 + (x1 - x0) * a, y1 - (y1 - y0) * b, z1
                        ua, vb = a, b
                    else:
                        x, y, z = x1, y1 - (y1 - y0) * b, z0 + (z1 - z0) * a
                        ua, vb = a, b
                    tx = int(u0 + (u1 - u0) * ua)
                    ty = int(v0 + (v1 - v0) * vb)
                    tx = min(15, max(0, tx))
                    ty = min(15, max(0, ty))
                    p = tex.getpixel((tx, ty))
                    if p[3] == 0:
                        continue
                    px, py = proj(x, y, z)
                    depth = x + z + y * 0.01
                    f = shade[face]
                    col = (int(p[0] * f), int(p[1] * f), int(p[2] * f), 255)
                    for dx in range(-1, 2):
                        for dy in range(-1, 2):
                            qx, qy = int(px) + dx, int(py) + dy
                            if 0 <= qx < W and 0 <= qy < H:
                                if zbuf.get((qx, qy), -1e9) <= depth:
                                    zbuf[(qx, qy)] = depth
                                    img.putpixel((qx, qy), col)
    return img


def burner_boxes(lit):
    A = (0, 0, 5, 5)
    B = (6, 0, 12, 6)
    C = (12, 0, 16, 6)
    D = (0, 7, 16, 10)
    E = (0, 10, 4, 14)
    def all6(tn, uv):
        return {f: (tn, uv) for f in ("up", "south", "east")}
    boxes = [
        ((5, 0, 5), (11, 5, 11), all6("b", A)),
        ((6, 5, 6), (10, 6.5, 10), all6("b", B)),
        ((3, 6.5, 7.5), (13, 7.5, 8.5), all6("b", D)),
        ((7.5, 6.5, 3), (8.5, 7.5, 13), all6("b", D)),
        ((10.5, 2, 7), (12.5, 4, 9), all6("b", E)),
    ]
    if lit:
        boxes.append(((6.5, 6.5, 6.5), (9.5, 8.5, 9.5), all6("b", C)))
        boxes += [
            ((4, 7.5, 4), (12, 12.5, 12), all6("p", (0, 0, 8, 8))),
            ((4.5, 12.5, 4.5), (11.5, 13.5, 11.5), all6("p", (8, 0, 16, 8))),
            ((7, 13.5, 7), (9, 14.5, 9), all6("p", (4, 8, 8, 12))),
            ((2, 10, 7), (4, 11, 9), all6("p", (0, 8, 4, 12))),
        ]
    return boxes


# ---- 音 ----
def write_wav(path, data, sr=44100):
    d = np.clip(data, -1, 1)
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(sr)
        w.writeframes((d * 32767).astype("<i2").tobytes())


def to_ogg(wav, ogg):
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-ac", "1", "-c:a", "libvorbis", "-q:a", "4", ogg], check=True)


def make_sounds(outdir):
    sr = 44100
    rng = np.random.default_rng(1221)
    # 吹雪の風: 10 秒、うねる帯域ノイズ、両端 1.5 秒で溶ける
    n = sr * 10
    t = np.arange(n) / sr
    white = rng.standard_normal(n)
    # 1 次の IIR で低域を作る
    def lp(x, a):
        y = np.zeros_like(x)
        s = 0.0
        for i, v in enumerate(x):
            s += a * (v - s)
            y[i] = s
        return y
    low = lp(white, 0.02)
    mid = lp(white, 0.12) - lp(white, 0.015)
    gust = 0.55 + 0.25 * np.sin(2 * np.pi * 0.23 * t + 1.0) + 0.2 * np.sin(2 * np.pi * 0.57 * t)
    whistle = 0.05 * np.sin(2 * np.pi * (520 + 60 * np.sin(2 * np.pi * 0.15 * t)) * t) * (0.5 + 0.5 * np.sin(2 * np.pi * 0.31 * t))
    wind = (low * 7.0 + mid * 4.5) * gust + whistle
    wind /= np.max(np.abs(wind)) * 1.15
    fade = np.minimum(1.0, np.minimum(t / 1.5, (10 - t) / 1.5))
    wind *= fade ** 1.5 * 0.9
    os.makedirs(outdir, exist_ok=True)
    write_wav("/tmp/_wind.wav", wind)
    to_ogg("/tmp/_wind.wav", os.path.join(outdir, "blizzard_wind.ogg"))
    # コトコト: 2 秒、小さな炎の音 + ふたのカタカタ + 泡
    n = sr * 2
    t = np.arange(n) / sr
    hiss = lp(rng.standard_normal(n), 0.35) * 0.05
    hiss -= lp(hiss, 0.01)
    out = hiss.copy()
    for k in range(9):
        t0 = 0.08 + k * 0.21 + rng.uniform(-0.04, 0.04)
        f = rng.uniform(700, 1300)
        i0 = int(t0 * sr)
        m = int(0.045 * sr)
        tt = np.arange(m) / sr
        click = np.sin(2 * np.pi * f * tt) * np.exp(-tt * 110) * rng.uniform(0.25, 0.45)
        out[i0:i0 + m] += click[: max(0, min(m, n - i0))]
    for k in range(6):
        t0 = rng.uniform(0.0, 1.8)
        i0 = int(t0 * sr)
        m = int(0.09 * sr)
        tt = np.arange(m) / sr
        f = 280 + 900 * tt / 0.09
        bub = np.sin(2 * np.pi * np.cumsum(f) / sr) * np.exp(-tt * 40) * 0.2
        out[i0:i0 + m] += bub[: max(0, min(m, n - i0))]
    fade = np.minimum(1.0, np.minimum(t / 0.1, (2 - t) / 0.15))
    out *= fade
    out /= np.max(np.abs(out)) * 1.3
    write_wav("/tmp/_simmer.wav", out)
    to_ogg("/tmp/_simmer.wav", os.path.join(outdir, "kocher_simmer.ogg"))


# ---- 凍った画面の見本（FrostLayout.java と同じ手順）----
class Lcg:
    def __init__(self, s):
        self.s = s

    def next(self):
        self.s = (self.s * 1103515245 + 12345) & 0x7fffffff
        return self.s / 2147483648.0


def frost_rects(w, h, strength):
    if strength <= 0:
        return []
    bs = max(3, round(h / 135.0))
    depth_steps = max(4, round((0.08 + 0.20 * strength) * min(w, h) / bs))
    out = []
    def argb(a, r, g, b):
        return (int(round(max(0, min(1, a)) * 255)), r, g, b)
    for k in range(depth_steps):
        f = 1.0 - k / depth_steps
        a = min(1.0, strength * 1.0 * f ** 1.5)
        m = k / depth_steps
        c = argb(a, int(150 + 72 * m), int(195 + 45 * m), int(232 + 23 * m))
        x0, x1, y0, y1 = k * bs, w - k * bs, k * bs, h - k * bs
        if x1 - x0 <= 2 * bs or y1 - y0 <= 2 * bs:
            break
        out += [(x0, y0, x1, y0 + bs, c), (x0, y1 - bs, x1, y1, c), (x0, y0 + bs, x0 + bs, y1 - bs, c), (x1 - bs, y0 + bs, x1, y1 - bs, c)]
    r = Lcg(20261221)
    count = int(40 + 230 * strength)
    depth_px = depth_steps * bs
    for _ in range(count):
        side = int(r.next() * 4)
        along = r.next()
        corner = r.next()
        u = corner ** 1.5 * 0.5
        t = u if along < 0.5 else 1.0 - u
        depth = r.next() ** 2.0
        plus = r.next() < 0.25
        c = argb((0.45 + 0.5 * (1 - depth)) * strength, 244, 251, 255)
        d = int(depth * depth_px) // bs * bs
        if side == 0:
            px, py = int(t * w) // bs * bs, d
        elif side == 1:
            px, py = int(t * w) // bs * bs, h - bs - d
        elif side == 2:
            px, py = d, int(t * h) // bs * bs
        else:
            px, py = w - bs - d, int(t * h) // bs * bs
        out.append((px, py, px + bs, py + bs, c))
        if plus:
            out += [(px - bs, py, px, py + bs, c), (px + bs, py, px + 2 * bs, py + bs, c), (px, py - bs, px + bs, py, c), (px, py + bs, px + bs, py + 2 * bs, c)]
    return out


def frost_preview(path):
    W, H = 640, 360
    # 背景: 雪山っぽい色の簡易グラデ（人物は描かない）
    tiles = []
    for temp in (60, 50, 25, 0):
        s = 0.0 if temp > 50 else 0.25 + 0.75 * (1 - temp / 50.0)
        im = Image.new("RGBA", (W, H))
        for y in range(H):
            for x in range(W):
                v = y / H
                im.putpixel((x, y), (int(120 + 70 * (1 - v)), int(150 + 60 * (1 - v)), int(190 + 40 * (1 - v)), 255))
        for (x0, y0, x1, y1, (a, r, g, b)) in frost_rects(W, H, s):
            x0, y0 = max(0, x0), max(0, y0)
            x1, y1 = min(W, x1), min(H, y1)
            if x1 <= x0 or y1 <= y0:
                continue
            ov = Image.new("RGBA", (x1 - x0, y1 - y0), (r, g, b, a))
            im.alpha_composite(ov, (x0, y0))
        tiles.append(im)
    sheet = Image.new("RGBA", (W * 2 + 10, H * 2 + 10), (30, 30, 34, 255))
    for i, im in enumerate(tiles):
        sheet.paste(im, ((i % 2) * (W + 10), (i // 2) * (H + 10)))
    sheet.save(path)


def main():
    os.makedirs(os.path.join(RES, "textures/item"), exist_ok=True)
    os.makedirs(os.path.join(RES, "textures/block"), exist_ok=True)
    k = kocher_item().image()
    b = burner_item().image()
    bt = burner_block_tex().image()
    pt = pot_block_tex().image()
    k.save(os.path.join(RES, "textures/item/kocher.png"))
    b.save(os.path.join(RES, "textures/item/gas_burner.png"))
    bt.save(os.path.join(RES, "textures/block/gas_burner.png"))
    pt.save(os.path.join(RES, "textures/block/gas_burner_pot.png"))
    make_sounds(os.path.join(RES, "sounds"))
    os.makedirs(PREV, exist_ok=True)
    # 見本 1: アイテムとテクスチャ（16 倍・格子つき）
    sheet = Image.new("RGBA", (16 * 16 * 4 + 50, 16 * 16 + 20), (62, 70, 82, 255))
    for i, im in enumerate((k, b, bt, pt)):
        big = im.resize((256, 256), Image.NEAREST)
        sheet.alpha_composite(big, (10 + i * 266, 10))
    sheet.save(os.path.join(PREV, "preview_textures.png"))
    # 見本 2: ブロックの立体（消えているとき・調理中）
    texs_off = {"b": bt, "p": pt}
    off = render_boxes(burner_boxes(False), texs_off)
    on = render_boxes(burner_boxes(True), texs_off)
    both = Image.new("RGBA", (off.width * 2 + 10, off.height), (30, 30, 34, 255))
    both.paste(off, (0, 0))
    both.paste(on, (off.width + 10, 0))
    both.save(os.path.join(PREV, "preview_block.png"))
    frost_preview(os.path.join(PREV, "preview_frost.png"))
    print("done")


if __name__ == "__main__":
    main()
