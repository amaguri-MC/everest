#!/usr/bin/env python3
"""feat のテクスチャ・モデル・blockstate・item・lang を生成する（numpy / Pillow のみ）。
出力先: feat/src/main/resources/assets/everest/
再生成しても同じ内容になる（乱数は固定シード）。
"""
import json, math, os, sys
import numpy as np
from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets', 'everest')
ROOT = os.path.normpath(ROOT)
NS = 'everest'

def w_json(rel, obj):
    p = os.path.join(ROOT, rel)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, 'w', encoding='utf-8') as f:
        json.dump(obj, f, ensure_ascii=False, indent='\t')
        f.write('\n')

def w_png(rel, arr):
    p = os.path.join(ROOT, rel)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    Image.fromarray(np.asarray(arr, dtype=np.uint8), 'RGBA').save(p)

def shade(c, f):
    return tuple(int(max(0, min(255, round(v * f)))) for v in c[:3])

# ---------------------------------------------------------------- textures
ROPE_PAL = {
    'fixed_rope': [(255, 172, 66), (240, 132, 36), (200, 96, 26), (152, 70, 24)],
    'fixed_rope_red': [(238, 92, 72), (210, 56, 48), (164, 40, 40), (122, 32, 36)],
}

def tex_rope(pal):
    a = np.zeros((16, 16, 4), np.uint8)
    for y in range(16):
        for x in range(16):
            i = ((x + 2 * y) // 2) % 4
            if y >= 2:
                i = min(3, i + 1)  # 側面は少し暗い
            a[y, x] = (*pal[i], 255)
    return a

def tex_anchor():
    a = np.zeros((16, 16, 4), np.uint8)
    metal = [(176, 184, 194), (140, 150, 162), (108, 118, 132), (82, 92, 108)]
    ring = [(255, 160, 54), (236, 120, 34), (190, 84, 28), (146, 62, 26)]
    for y in range(16):
        for x in range(16):
            if y < 8:
                i = (x + y // 2) % 4 if x < 8 else 1
                a[y, x] = (*metal[(i + (1 if x % 4 == 3 else 0)) % 4], 255)
            else:
                i = ((x + y) // 2) % 4
                a[y, x] = (*ring[i], 255)
    return a

CLOTH = {'yellow': (238, 196, 52), 'orange': (240, 128, 32), 'red': (200, 50, 46)}

def tex_cloth(base, seed):
    rng = np.random.default_rng(seed)
    a = np.zeros((16, 16, 4), np.uint8)
    for y in range(16):
        for x in range(16):
            f = 1.0 + rng.uniform(-0.06, 0.06)
            if x % 8 == 0:
                f *= 0.80  # パネルの縫い目
            if y % 8 == 0:
                f *= 0.92
            if (x + y) % 2 == 0:
                f *= 0.97
            a[y, x] = (*shade(base, f), 255)
    return a

def tex_door(base, seed, x0, x1, side_frame):
    """端面（三角）の入口。x0..x1 の列、y=4..15 が入口。縁は暗い茶で真っ黒にしない。"""
    a = tex_cloth(base, seed)
    dark = (52, 40, 34)
    frame = shade(base, 0.62)
    for y in range(5, 16):
        for x in range(x0, x1):
            if x not in side_frame:
                a[y, x] = (*dark, 255)
    for x in range(x0, x1):
        a[4, x] = (*frame, 255)
    for y in range(4, 16):
        for fx in side_frame:
            a[y, fx] = (*frame, 255)
    return a

FLAG = {'blue': (40, 102, 196), 'white': (238, 238, 228), 'red': (204, 50, 46), 'green': (60, 152, 72), 'yellow': (238, 198, 50)}

def tex_flag(base, seed):
    rng = np.random.default_rng(seed)
    a = np.zeros((16, 16, 4), np.uint8)
    string = [(214, 184, 132), (176, 142, 96)]
    for y in range(16):
        for x in range(16):
            if y < 2:
                a[y, x] = (*string[(x // 2 + y) % 2], 255)
            else:
                f = 1.0 + rng.uniform(-0.05, 0.05)
                if y >= 9:
                    f *= 0.9
                if x in (3, 12) or y in (3, 9):
                    f *= 0.8  # 縁（黒にしない）
                a[y, x] = (*shade(base, f), 255)
    # 小さな風馬の印
    for (x, y) in [(7, 5), (8, 5), (6, 6), (9, 6), (7, 7), (8, 7)]:
        a[y, x] = (*shade(base, 0.72 if base != FLAG['white'] else 0.7), 255)
    return a

def icon_canvas():
    return np.zeros((16, 16, 4), np.uint8)

def px(a, x, y, c):
    if 0 <= x < 16 and 0 <= y < 16:
        a[y, x] = (*c, 255)

def icon_rope(pal):
    a = icon_canvas()
    for ring, (rx, ry, ox) in enumerate([(6.5, 4.0, 0), (5.0, 3.0, 0), (3.2, 2.0, 0)]):
        for t in range(0, 360, 6):
            x = int(round(7.5 + rx * math.cos(math.radians(t))))
            y = int(round(9.5 + ry * math.sin(math.radians(t))))
            px(a, x, y, pal[(ring + t // 30) % 4])
    for y in range(3, 7):
        px(a, 12 + (y - 3) // 2, y, pal[y % 4])
    return a

def icon_anchor():
    a = icon_canvas()
    metal = [(176, 184, 194), (140, 150, 162), (108, 118, 132), (82, 92, 108)]
    ring = [(255, 160, 54), (236, 120, 34), (190, 84, 28)]
    for y in range(6, 15):
        px(a, 7, y, metal[0]); px(a, 8, y, metal[2])
    for x in range(5, 11):
        px(a, x, 4, ring[1]); px(a, x, 5, ring[2])
    for x in range(6, 10):
        px(a, x, 3, ring[0])
    px(a, 7, 15, metal[3]); px(a, 8, 15, metal[3])
    return a

def icon_flags():
    a = icon_canvas()
    for x in range(1, 15):
        px(a, x, 3 + (1 if 5 <= x <= 10 else 0), (176, 142, 96))
    for i, (name, c) in enumerate(FLAG.items()):
        x0 = 1 + i * 3
        for x in range(x0, x0 + 2):
            for y in range(5, 11):
                px(a, x, y, shade(c, 1.0 if y < 9 else 0.85))
    return a

def icon_tent(base):
    a = icon_canvas()
    edge = shade(base, 0.62)
    for y in range(4, 14):
        half = (y - 4) * 0.8 + 0.8
        for x in range(16):
            d = abs(x - 7.5)
            if d <= half:
                px(a, x, y, shade(base, 1.0 if x < 8 else 0.88))
                if d > half - 1:
                    px(a, x, y, edge)
    for y in range(9, 14):
        for x in (7, 8):
            px(a, x, y, (52, 40, 34))
    for x in range(1, 15):
        px(a, x, 13, shade(base, 0.7))
    return a

# ---------------------------------------------------------------- models
def box(f, t, faces, rot=None):
    e = {'from': f, 'to': t, 'faces': faces}
    if rot:
        e['rotation'] = rot
    return e

def rope_models(tex):
    t = {'rope': f'{NS}:block/{tex}', 'particle': f'{NS}:block/{tex}'}
    H = 1.5

    def seg(length, with_up, diag):
        els = []
        if diag:
            L = 8 * math.sqrt(2)
            els.append(box([8, 0, 7], [8 + L, H, 9], {
                'up': {'uv': [0, 0, L, 2], 'texture': '#rope'},
                'down': {'uv': [0, 0, L, 2], 'texture': '#rope'},
                'north': {'uv': [0, 2, L, 2 + H], 'texture': '#rope'},
                'south': {'uv': [0, 2, L, 2 + H], 'texture': '#rope'},
                'east': {'uv': [0, 2, 2, 2 + H], 'texture': '#rope'}},
                {'origin': [8, 0, 8], 'axis': 'y', 'angle': 45}))
            post = ([14, 0, 0], [16, 17.5, 2])
        else:
            els.append(box([8, 0, 7], [16, H, 9], {
                'up': {'uv': [0, 0, 8, 2], 'texture': '#rope'},
                'down': {'uv': [0, 0, 8, 2], 'texture': '#rope'},
                'north': {'uv': [0, 2, 8, 2 + H], 'texture': '#rope'},
                'south': {'uv': [0, 2, 8, 2 + H], 'texture': '#rope'}}))
            post = ([14, 0, 7], [16, 17.5, 9])
        if with_up:
            els.append(box(post[0], post[1], {
                'up': {'uv': [0, 0, 2, 2], 'texture': '#rope'},
                'north': {'uv': [0, 0, 2, 16], 'texture': '#rope'},
                'south': {'uv': [0, 0, 2, 16], 'texture': '#rope'},
                'east': {'uv': [0, 0, 2, 16], 'texture': '#rope'},
                'west': {'uv': [0, 0, 2, 16], 'texture': '#rope'}}))
        return {'textures': t, 'elements': els}

    node = {'textures': t, 'elements': [box([7, 0, 7], [9, H, 9], {
        'up': {'uv': [0, 0, 2, 2], 'texture': '#rope'},
        'north': {'uv': [0, 2, 2, 2 + H], 'texture': '#rope'},
        'south': {'uv': [0, 2, 2, 2 + H], 'texture': '#rope'},
        'east': {'uv': [0, 2, 2, 2 + H], 'texture': '#rope'},
        'west': {'uv': [0, 2, 2, 2 + H], 'texture': '#rope'}})]}
    return {'node': node, 'e_flat': seg(8, False, False), 'e_up': seg(8, True, False),
            'ne_flat': seg(8, False, True), 'ne_up': seg(8, True, True)}

DIRS = ['n', 'ne', 'e', 'se', 's', 'sw', 'w', 'nw']
DIR_ROT = {'n': ('e', 270), 'ne': ('ne', 0), 'e': ('e', 0), 'se': ('ne', 90),
           's': ('e', 90), 'sw': ('ne', 180), 'w': ('e', 180), 'nw': ('ne', 270)}

def rope_blockstate(prefix):
    parts = [{'apply': {'model': f'{NS}:block/{prefix}_node'}}]
    for d in DIRS:
        base, rot = DIR_ROT[d]
        for conn in ('flat', 'up'):
            ap = {'model': f'{NS}:block/{prefix}_{base}_{conn}'}
            if rot:
                ap['y'] = rot
            parts.append({'when': {d: conn}, 'apply': ap})
    return {'multipart': parts}

def anchor_models():
    t = {'stake': f'{NS}:block/rope_anchor', 'particle': f'{NS}:block/rope_anchor'}
    return {'textures': t, 'elements': [
        box([7, 0, 7], [9, 8, 9], {
            'up': {'uv': [8, 0, 10, 2], 'texture': '#stake'},
            'north': {'uv': [0, 0, 2, 8], 'texture': '#stake'},
            'south': {'uv': [2, 0, 4, 8], 'texture': '#stake'},
            'east': {'uv': [4, 0, 6, 8], 'texture': '#stake'},
            'west': {'uv': [6, 0, 8, 8], 'texture': '#stake'}}),
        box([6, 8, 6], [10, 10, 10], {
            'up': {'uv': [0, 8, 4, 12], 'texture': '#stake'},
            'down': {'uv': [0, 8, 4, 12], 'texture': '#stake'},
            'north': {'uv': [4, 8, 8, 10], 'texture': '#stake'},
            'south': {'uv': [4, 10, 8, 12], 'texture': '#stake'},
            'east': {'uv': [8, 8, 12, 10], 'texture': '#stake'},
            'west': {'uv': [8, 10, 12, 12], 'texture': '#stake'}})]}

def anchor_blockstate():
    parts = [{'apply': {'model': f'{NS}:block/rope_anchor_stake'}},
             {'apply': {'model': f'{NS}:block/fixed_rope_node'}}]
    for d in DIRS:
        base, rot = DIR_ROT[d]
        for conn in ('flat', 'up'):
            ap = {'model': f'{NS}:block/fixed_rope_{base}_{conn}'}
            if rot:
                ap['y'] = rot
            parts.append({'when': {d: conn}, 'apply': ap})
    return {'multipart': parts}

def tent_model(color, kind, door):
    """door: None / 'n'（北面に入口）/ 's'（南面に入口）。kind: slope（東に向かって立ち上がる）/ ridge（立方体）。"""
    t = {'cloth': f'{NS}:block/tent_{color}', 'particle': f'{NS}:block/tent_{color}'}
    els = []
    if kind == 'slope':
        t['door'] = f'{NS}:block/tent_{color}_door_half'
        for i in range(16):
            xa, xb, h = i, i + 1, i + 1
            faces = {'up': {'texture': '#cloth'}, 'west': {'texture': '#cloth'}}
            if i == 15:
                faces['east'] = {'texture': '#cloth', 'cullface': 'east'}
            # 北面: 既定の uv（u = 16 - x）
            faces['north'] = {'texture': '#door' if door == 'n' else '#cloth'}
            if door == 's':
                faces['south'] = {'texture': '#door', 'uv': [16 - xa, 16 - h, 16 - xb, 16]}
            else:
                faces['south'] = {'texture': '#cloth'}
            els.append(box([xa, 0, 0], [xb, h, 16], faces))
    else:
        t['door'] = f'{NS}:block/tent_{color}_door_ridge'
        faces = {'up': {'texture': '#cloth'}, 'west': {'texture': '#cloth', 'cullface': 'west'},
                 'east': {'texture': '#cloth', 'cullface': 'east'},
                 'north': {'texture': '#door' if door == 'n' else '#cloth'},
                 'south': {'texture': '#door' if door == 's' else '#cloth'}}
        els.append(box([0, 0, 0], [16, 16, 16], faces))
    return {'textures': t, 'elements': els}

FACINGS = ['east', 'south', 'west', 'north']      # 東から時計回り
ROT_OF = {'east': 0, 'south': 90, 'west': 180, 'north': 270}
CW = ['north', 'east', 'south', 'west']

def rot_cw(d, k):
    return CW[(CW.index(d) + k) % 4]

def tent_blockstate(color):
    v = {}
    for kind in ('slope', 'ridge'):
        for facing in FACINGS:
            k = FACINGS.index(facing)
            n_dir = rot_cw('north', k)      # モデルの「北面の入口」が回転後に向く方角
            s_dir = rot_cw('south', k)
            for door in ('none', 'north', 'east', 'south', 'west'):
                if door == n_dir:
                    m = f'tent_{color}_{kind}_door'
                elif door == s_dir:
                    m = f'tent_{color}_{kind}_door_s'
                else:
                    m = f'tent_{color}_{kind}'
                ent = {'model': f'{NS}:block/{m}'}
                if ROT_OF[facing]:
                    ent['y'] = ROT_OF[facing]
                v[f'door={door},facing={facing},kind={kind}'] = ent
    return {'variants': v}

def flag_model(color):
    t = {'flag': f'{NS}:block/prayer_flag_{color}', 'particle': f'{NS}:block/prayer_flag_{color}'}
    els = [
        box([0, 13, 7.5], [16, 14.5, 8.5], {
            'up': {'uv': [0, 0, 16, 1], 'texture': '#flag'}, 'down': {'uv': [0, 0, 16, 1], 'texture': '#flag'},
            'north': {'uv': [0, 0, 16, 1.5], 'texture': '#flag'}, 'south': {'uv': [0, 0, 16, 1.5], 'texture': '#flag'},
            'east': {'uv': [0, 0, 1, 1.5], 'texture': '#flag', 'cullface': 'east'},
            'west': {'uv': [0, 0, 1, 1.5], 'texture': '#flag', 'cullface': 'west'}}),
        box([3, 6, 7.75], [13, 13, 8.25], {
            'north': {'uv': [3, 3, 13, 10], 'texture': '#flag'}, 'south': {'uv': [3, 3, 13, 10], 'texture': '#flag'},
            'up': {'uv': [3, 3, 13, 3.5], 'texture': '#flag'}, 'down': {'uv': [3, 3, 13, 3.5], 'texture': '#flag'},
            'east': {'uv': [3, 3, 3.5, 10], 'texture': '#flag'}, 'west': {'uv': [3, 3, 3.5, 10], 'texture': '#flag'}})]
    return {'textures': t, 'elements': els}

def climb_model():
    t = {'rope': f'{NS}:block/fixed_rope', 'particle': f'{NS}:block/fixed_rope'}
    # facing=south（壁は北側 z=0）の向き。太さ 2、全高
    return {'textures': t, 'elements': [box([7, 0, 0], [9, 16, 2], {
        'north': {'uv': [0, 0, 2, 16], 'texture': '#rope'},
        'south': {'uv': [0, 0, 2, 16], 'texture': '#rope'},
        'east': {'uv': [0, 0, 2, 16], 'texture': '#rope'},
        'west': {'uv': [0, 0, 2, 16], 'texture': '#rope'},
        'up': {'uv': [0, 0, 2, 2], 'texture': '#rope'},
        'down': {'uv': [0, 0, 2, 2], 'texture': '#rope'}})]}

def main():
    # ---- textures
    for name, pal in ROPE_PAL.items():
        w_png(f'textures/block/{name}.png', tex_rope(pal))
    w_png('textures/block/rope_anchor.png', tex_anchor())
    for i, (c, base) in enumerate(CLOTH.items()):
        w_png(f'textures/block/tent_{c}.png', tex_cloth(base, 100 + i))
        w_png(f'textures/block/tent_{c}_door_half.png', tex_door(base, 100 + i, 0, 4, [3]))
        w_png(f'textures/block/tent_{c}_door_ridge.png', tex_door(base, 100 + i, 4, 12, [4, 11]))
        w_png(f'textures/item/tent_{c}.png', icon_tent(base))
    for i, (c, base) in enumerate(FLAG.items()):
        w_png(f'textures/block/prayer_flag_{c}.png', tex_flag(base, 200 + i))
    w_png('textures/item/fixed_rope.png', icon_rope(ROPE_PAL['fixed_rope']))
    w_png('textures/item/fixed_rope_red.png', icon_rope(ROPE_PAL['fixed_rope_red']))
    w_png('textures/item/fixed_rope_climb.png', icon_rope(ROPE_PAL['fixed_rope']))
    w_png('textures/item/rope_anchor.png', icon_anchor())
    w_png('textures/item/prayer_flag.png', icon_flags())

    # ---- models / blockstates
    for pre, tex in (('fixed_rope', 'fixed_rope'), ('fixed_rope_red', 'fixed_rope_red')):
        for k, m in rope_models(tex).items():
            w_json(f'models/block/{pre}_{k}.json', m)
        w_json(f'blockstates/{pre}.json', rope_blockstate(pre))
    w_json('models/block/fixed_rope_climb.json', climb_model())
    w_json('blockstates/fixed_rope_climb.json', {'variants': {
        'facing=south': {'model': f'{NS}:block/fixed_rope_climb'},
        'facing=west': {'model': f'{NS}:block/fixed_rope_climb', 'y': 90},
        'facing=north': {'model': f'{NS}:block/fixed_rope_climb', 'y': 180},
        'facing=east': {'model': f'{NS}:block/fixed_rope_climb', 'y': 270}}})
    w_json('models/block/rope_anchor_stake.json', anchor_models())
    w_json('blockstates/rope_anchor.json', anchor_blockstate())
    for c in CLOTH:
        for kind in ('slope', 'ridge'):
            w_json(f'models/block/tent_{c}_{kind}.json', tent_model(c, kind, None))
            w_json(f'models/block/tent_{c}_{kind}_door.json', tent_model(c, kind, 'n'))
            w_json(f'models/block/tent_{c}_{kind}_door_s.json', tent_model(c, kind, 's'))
        w_json(f'blockstates/tent_{c}.json', tent_blockstate(c))
    for c in FLAG:
        w_json(f'models/block/prayer_flag_{c}.json', flag_model(c))
    fv = {}
    for c in FLAG:
        fv[f'axis=x,color={c}'] = {'model': f'{NS}:block/prayer_flag_{c}'}
        fv[f'axis=z,color={c}'] = {'model': f'{NS}:block/prayer_flag_{c}', 'y': 90}
    w_json('blockstates/prayer_flag.json', {'variants': fv})

    # ---- items
    items = ['fixed_rope', 'fixed_rope_red', 'fixed_rope_climb', 'rope_anchor', 'prayer_flag'] + [f'tent_{c}' for c in CLOTH]
    for it in items:
        w_json(f'items/{it}.json', {'model': {'type': 'minecraft:model', 'model': f'{NS}:item/{it}'}})
        w_json(f'models/item/{it}.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{NS}:item/{it}'}})

    # ---- lang（ja_jp / en_us とも日本語）
    lang = {
        'block.everest.fixed_rope': '固定ロープ',
        'block.everest.fixed_rope_red': '固定ロープ（赤）',
        'block.everest.fixed_rope_climb': '固定ロープ（縦）',
        'block.everest.rope_anchor': 'ロープ用アンカー',
        'block.everest.prayer_flag': '祈祷旗',
        'block.everest.tent_yellow': 'テント（黄）',
        'block.everest.tent_orange': 'テント（橙）',
        'block.everest.tent_red': 'テント（赤）',
    }
    for lc in ('ja_jp', 'en_us'):
        w_json(f'lang/{lc}.json', lang)
    print('generated into', ROOT)

if __name__ == '__main__':
    main()
