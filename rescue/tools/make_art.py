#!/usr/bin/env python3
"""応急キット（赤十字のポーチ）の 16x16 テクスチャと見本画像を作る。引数: [見本の出力先フォルダ]"""
import sys
from pathlib import Path
from PIL import Image

PAL = {
    '.': (0, 0, 0, 0),
    'e': (112, 24, 28, 255),   # 縁（赤を暗くした色）
    'r': (190, 44, 46, 255),   # 本体
    'l': (222, 74, 70, 255),   # 明るい面
    's': (150, 32, 36, 255),   # 影
    'w': (244, 240, 232, 255), # 十字
    'g': (204, 198, 190, 255), # 十字の影
    'h': (86, 82, 80, 255),    # 持ち手
    'z': (222, 190, 96, 255),  # ファスナー
}
ART = [
    "................",
    "................",
    ".....hhhhhh.....",
    ".....h....h.....",
    "..eeeeeeeeeeee..",
    ".ellllllllllllle"[:15] + ".",
    ".ezzzzzzzzzzzze.",
    ".elrrrrwwrrrrse.",
    ".elrrrrwwrrrrse.",
    ".elrrwwwwwwrrse.",
    ".elrrwwwwwgrrse.",
    ".elrrrrwgrrrrse.",
    ".elrrrrwgrrrrse.",
    ".esssssssssssse.",
    "..eeeeeeeeeeee..",
    "................",
]
ART[5] = ".ellllllllllsse."

assert len(ART) == 16 and all(len(row) == 16 for row in ART)
img = Image.new('RGBA', (16, 16))
for y, row in enumerate(ART):
    for x, c in enumerate(row):
        img.putpixel((x, y), PAL[c])
root = Path(__file__).resolve().parents[1]
img.save(root / 'src/main/resources/assets/everest/textures/item/first_aid_kit.png')
if len(sys.argv) > 1:
    big = img.resize((256, 256), Image.NEAREST)
    sheet = Image.new('RGBA', (256 * 2 + 48, 288), (198, 198, 198, 255))
    sheet.paste(big, (16, 16), big)
    sheet.paste((60, 60, 60, 255), (272, 0, 560, 288))
    sheet.paste(big, (288, 16), big)
    sheet.save(Path(sys.argv[1]) / 'preview_first_aid_kit.png')
