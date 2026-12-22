#!/usr/bin/env python3
"""PlantDump の出力を斜め上から描く: render.py in.txt out.png [倍率] [左上x,z,幅]"""
import sys
from PIL import Image, ImageDraw

COL = {
	'OAK_LOG': (105, 82, 50), 'BIRCH_LOG': (215, 213, 205), 'PINE_LOG': (66, 45, 26), 'DEAD_LOG': (118, 108, 98),
	'OAK_LEAVES': (72, 122, 40), 'BIRCH_LEAVES': (112, 142, 72), 'DARK_LEAVES': (50, 100, 30), 'PINE_LEAVES': (44, 80, 52),
	'AZALEA_LEAVES': (100, 130, 45), 'FLOWER_LEAVES': (150, 125, 100), 'DRY_ROOTS': (92, 70, 45),
	'SHORT_GRASS': (100, 160, 62), 'TALL_GRASS': (90, 150, 55), 'FERN': (70, 135, 60), 'LARGE_FERN': (60, 125, 55), 'BUSH': (85, 140, 45),
	'FIREFLY_BUSH': (150, 160, 60), 'SHORT_DRY_GRASS': (196, 170, 100), 'TALL_DRY_GRASS': (185, 155, 90), 'DEAD_BUSH': (130, 92, 48),
	'DANDELION': (240, 210, 40), 'POPPY': (200, 40, 30), 'OXEYE': (232, 232, 220), 'CORNFLOWER': (80, 110, 220), 'AZURE_BLUET': (200, 215, 235),
	'ALLIUM': (180, 110, 210), 'WILDFLOWERS': (220, 200, 90), 'LEAF_LITTER': (140, 112, 62),
}
GROUND = [(108, 140, 66), (132, 132, 130), (190, 150, 92), (214, 196, 148), (150, 135, 100), (150, 138, 84)]
SMALL = set(list(COL)[11:])

def shade(c, f):
	return tuple(max(0, min(255, int(v * f))) for v in c)

def main():
	src, out = sys.argv[1], sys.argv[2]
	a = int(sys.argv[3]) if len(sys.argv) > 3 else 6
	crop = [int(v) for v in sys.argv[4].split(',')] if len(sys.argv) > 4 else None
	cols, blocks = {}, []
	for line in open(src):
		p = line.split()
		if p[0] == 'C':
			cols[(int(p[1]), int(p[2]))] = tuple(int(v) for v in p[3:])
		else:
			blocks.append((int(p[1]), int(p[2]), int(p[3]), p[4], int(p[5])))
	if crop:
		x0, z0, n = crop
		cols = {(x - x0, z - z0): v for (x, z), v in cols.items() if x0 <= x < x0 + n and z0 <= z < z0 + n}
		blocks = [(x - x0, y, z - z0, m, d) for x, y, z, m, d in blocks if x0 <= x < x0 + n and z0 <= z < z0 + n]
	items = []
	for (x, z), (y, cls, water, wall) in cols.items():
		low = min(cols.get((x + 1, z), (y - 2,))[0], cols.get((x, z + 1), (y - 2,))[0], y - 1)
		f = 0.93 + ((x * 7919 + z * 104729) % 11) / 80
		if water > y:
			items.append((x, z, water, water - 1, (60, 100, 170), 'cube'))
		else:
			items.append((x, z, y, low, shade(GROUND[cls], f), 'cube'))
		if wall > -999:
			for h in range(y + 1, max(y + 2, wall)):
				items.append((x, z, h, h - 1, shade((150, 148, 142), f), 'cube'))
	for x, y, z, m, d in blocks:
		f = 0.86 + ((x * 31 + y * 17 + z * 57) % 13) / 46
		items.append((x, z, y, y - 1, shade(COL[m], f), 'small' if m in SMALL else 'cube'))

	def pt(x, z, y):
		return ((x - z) * a, (x + z) * a / 2 - y * a)

	xs, ys = [], []
	for x, z, y, low, c, kind in items:
		for px, pz, py in ((x, z, y + 1), (x + 1, z + 1, low + 1), (x + 1, z, y), (x, z + 1, y)):
			u, v = pt(px, pz, py)
			xs.append(u)
			ys.append(v)
	mx, my = min(xs) - 4, min(ys) - 4
	img = Image.new('RGB', (int(max(xs) - mx) + 4, int(max(ys) - my) + 4), (188, 212, 240))
	d = ImageDraw.Draw(img)

	def poly(pts, c):
		d.polygon([(u - mx, v - my) for u, v in pts], fill=c)

	items.sort(key=lambda i: (i[0] + i[1], i[2]))
	for x, z, y, low, c, kind in items:
		if kind == 'small':
			# 十字の草は細い筋で表す
			u, v = pt(x + 0.5, z + 0.5, y)
			u, v = u - mx, v - my
			if COL['LEAF_LITTER'] and c[0] > c[1] > c[2] and c[0] < 170 and c[1] > 90:
				d.ellipse([u - a * 0.6, v - a * 0.25, u + a * 0.6, v + a * 0.25], fill=c)
			else:
				for k, hh in ((-0.5, 0.6), (0, 0.9), (0.45, 0.55)):
					d.line([(u + k * a * 0.5, v), (u + k * a, v - hh * a)], fill=c, width=max(1, a // 4))
			continue
		top = y + 1
		poly([pt(x, z, top), pt(x + 1, z, top), pt(x + 1, z + 1, top), pt(x, z + 1, top)], shade(c, 1.12))
		poly([pt(x, z + 1, top), pt(x + 1, z + 1, top), pt(x + 1, z + 1, low + 1), pt(x, z + 1, low + 1)], shade(c, 0.82))
		poly([pt(x + 1, z, top), pt(x + 1, z + 1, top), pt(x + 1, z + 1, low + 1), pt(x + 1, z, low + 1)], shade(c, 0.64))
	img.save(out)
	print(out, img.size)

main()
