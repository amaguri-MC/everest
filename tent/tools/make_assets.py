"""テントのテクスチャ（16x16）を作る。縁は黒にせず、隣の色を暗くした色。"""
import os
from PIL import Image

RES = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "everest")


def shade(c, f):
    return tuple(max(0, min(255, int(v * f))) for v in c) + (255,)


def fabric(base, seam, name):
    img = Image.new("RGBA", (16, 16), base + (255,))
    px = img.load()
    for y in range(16):
        for x in range(16):
            # 生地の織り目（ごく薄い市松）
            if (x + y) % 2 == 0:
                px[x, y] = shade(base, 0.96)
            # 縫い目（縦に 1 本、横に 1 本）
            if x == 7 or y == 7:
                px[x, y] = shade(seam, 1.0)
    # 縁: 生地色を暗くした色
    edge = shade(base, 0.72)
    for i in range(16):
        for (x, y) in ((i, 0), (i, 15), (0, i), (15, i)):
            px[x, y] = edge
    img.save(os.path.join(RES, "textures", "block", name + ".png"))


def item_icon():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    yellow = (244, 196, 48)
    orange = (230, 120, 24)
    dark_o = shade(orange, 0.62)
    dark_y = shade(yellow, 0.62)
    # ドーム: 下が幅 14、上へ丸く
    rows = {
        3: (6, 9), 4: (4, 11), 5: (3, 12), 6: (2, 13), 7: (2, 13), 8: (1, 14),
        9: (1, 14), 10: (1, 14), 11: (1, 14), 12: (1, 14),
    }
    for y, (a, b) in rows.items():
        for x in range(a, b + 1):
            col = orange if y <= 6 else yellow
            px[x, y] = col + (255,)
        px[a, y] = dark_o if y <= 6 else dark_y
        px[b, y] = dark_o if y <= 6 else dark_y
    for x in range(6, 10):
        px[x, 3] = dark_o
    for x in range(1, 15):
        px[x, 13] = dark_y
    # 入口（暗い茶、黒ではない）
    door = (96, 56, 20, 255)
    for y in range(9, 13):
        for x in (6, 7, 8, 9):
            px[x, y] = door
    # 骨組みの線
    for y in range(4, 8):
        px[7, y] = dark_o
    img.save(os.path.join(RES, "textures", "item", "tent.png"))


if __name__ == "__main__":
    os.makedirs(os.path.join(RES, "textures", "block"), exist_ok=True)
    os.makedirs(os.path.join(RES, "textures", "item"), exist_ok=True)
    fabric((246, 198, 40), (214, 160, 20), "tent_wall")
    fabric((236, 122, 28), (196, 90, 14), "tent_roof")
    item_icon()
    print("ok")
