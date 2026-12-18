#!/usr/bin/env python3
"""feat の参照漏れ検査: blockstate→model→texture、ブロック登録→blockstate/lang/item、プロパティ名と値が Java と一致。
問題があれば 1 を返す。"""
import json, os, re, sys
HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.normpath(os.path.join(HERE, '..', 'src', 'main', 'resources', 'assets', 'everest'))
JAVA = os.path.normpath(os.path.join(HERE, '..', 'src', 'main', 'java', 'amaguri', 'everest', 'feat'))
errs = []

def rd(p):
    return json.load(open(p, encoding='utf-8'))

def exists(rel):
    return os.path.exists(os.path.join(RES, rel))

def ref(r):
    ns, p = r.split(':') if ':' in r else ('minecraft', r)
    return ns, p

def check_model(name, seen=None):
    p = f'models/{name}.json'
    if not exists(p):
        errs.append(f'モデルが無い: {name}'); return
    m = rd(os.path.join(RES, p))
    tex = m.get('textures', {})
    if 'parent' in m:
        ns, pp = ref(m['parent'])
        if ns == 'everest':
            check_model(pp)
    def resolve(t, depth=0):
        while t.startswith('#'):
            if t[1:] not in tex:
                return None
            t = tex[t[1:]]
        return t
    for k, t in tex.items():
        r = resolve(t)
        if r is None:
            errs.append(f'{name}: テクスチャ変数が未解決 {k}={t}')
            continue
        ns, pp = ref(r)
        if ns == 'everest' and not exists(f'textures/{pp}.png'):
            errs.append(f'{name}: テクスチャが無い {r}')
    for e in m.get('elements', []):
        for fn, fd in e['faces'].items():
            t = fd['texture']
            if t.startswith('#') and t[1:] not in tex:
                errs.append(f'{name}: 面 {fn} が未定義のテクスチャ変数 {t}')

# ---- Java 側の登録名とプロパティ
mb = open(os.path.join(JAVA, 'ModBlocks.java'), encoding='utf-8').read()
blocks = re.findall(r'register\("(\w+)"', mb)
def enum_names(fn):
    s = open(os.path.join(JAVA, fn), encoding='utf-8').read()
    return re.findall(r'^\t\w+\("(\w+)"\)', s, re.M)
rope_vals = set(enum_names('RopeConn.java'))
kinds = set(enum_names('TentKind.java'))
doors = set(enum_names('DoorSide.java'))
colors = set(enum_names('FlagColor.java'))
facings = {'north', 'south', 'east', 'west'}
dirs = set(re.findall(r'EnumProperty\.create\("(\w+)", RopeConn', open(os.path.join(JAVA, 'FixedRopeBlock.java'), encoding='utf-8').read()))
if dirs != {'n', 'ne', 'e', 'se', 's', 'sw', 'w', 'nw'}:
    errs.append(f'ロープの方向プロパティが想定と違う: {dirs}')

lang = {lc: rd(os.path.join(RES, 'lang', f'{lc}.json')) for lc in ('ja_jp', 'en_us')}
if lang['ja_jp'].keys() != lang['en_us'].keys():
    errs.append('ja_jp と en_us のキーが違う')

for b in blocks:
    if not exists(f'blockstates/{b}.json'):
        errs.append(f'blockstate が無い: {b}'); continue
    for lc, l in lang.items():
        if f'block.everest.{b}' not in l:
            errs.append(f'lang({lc}) に block.everest.{b} が無い')
    if not exists(f'items/{b}.json'):
        errs.append(f'items/{b}.json が無い')
    else:
        im = rd(os.path.join(RES, f'items/{b}.json'))['model']['model']
        check_model(ref(im)[1])
    if not exists(f'textures/item/{b}.png'):
        errs.append(f'アイテムのテクスチャが無い: {b}')
    bs = rd(os.path.join(RES, f'blockstates/{b}.json'))
    used = []
    if 'variants' in bs:
        for key, v in bs['variants'].items():
            for kv in key.split(','):
                k, val = kv.split('=')
                if b.startswith('tent_'):
                    ok = {'kind': kinds, 'facing': facings, 'door': doors}.get(k)
                else:
                    ok = {'axis': {'x', 'z'}, 'color': colors}.get(k)
                if ok is None or val not in ok:
                    errs.append(f'{b}: 不正なプロパティ {kv}')
            for vv in (v if isinstance(v, list) else [v]):
                used.append(vv['model'])
        if b.startswith('tent_'):
            n = len(kinds) * len(facings) * len(doors)
            if len(bs['variants']) != n:
                errs.append(f'{b}: variant 数 {len(bs["variants"])} != {n}')
        else:
            if len(bs['variants']) != 2 * len(colors):
                errs.append(f'{b}: variant 数が合わない')
    else:
        for part in bs['multipart']:
            for k, val in part.get('when', {}).items():
                if k not in dirs or val not in rope_vals:
                    errs.append(f'{b}: 不正な when {k}={val}')
            used.append(part['apply']['model'])
    for m in used:
        ns, pp = ref(m)
        if ns != 'everest':
            errs.append(f'{b}: 他の名前空間のモデル {m}')
        else:
            check_model(pp)
# lang にあるが登録の無いキー
for lc, l in lang.items():
    for k in l:
        m = re.fullmatch(r'block\.everest\.(\w+)', k)
        if m and m.group(1) not in blocks:
            errs.append(f'lang({lc}) {k} に対応するブロックが無い')
# 使われていないテクスチャ
used_tex = set()
for dp, _, fs in os.walk(os.path.join(RES, 'models')):
    for f in fs:
        m = rd(os.path.join(dp, f))
        for t in m.get('textures', {}).values():
            if not t.startswith('#'):
                used_tex.add(ref(t)[1])
for dp, _, fs in os.walk(os.path.join(RES, 'textures')):
    for f in fs:
        rel = os.path.relpath(os.path.join(dp, f), os.path.join(RES, 'textures'))[:-4]
        if rel not in used_tex:
            errs.append(f'どのモデルからも使われていないテクスチャ: {rel}')
# テクスチャが真っ黒な縁を持たない（暗すぎる不透明ピクセルが縁に並ぶ）か
from PIL import Image
import numpy as np
for dp, _, fs in os.walk(os.path.join(RES, 'textures')):
    for f in fs:
        a = np.asarray(Image.open(os.path.join(dp, f)).convert('RGBA'))
        if a.shape[:2] != (16, 16):
            errs.append(f'{f}: 16x16 ではない')
        op = a[..., 3] > 0
        if (a[..., :3].max(axis=2)[op] < 16).any():
            errs.append(f'{f}: ほぼ黒のピクセルがある')

if errs:
    print('NG'); [print(' -', e) for e in errs]; sys.exit(1)
print(f'OK: ブロック {len(blocks)} 個 / blockstate・model・texture・item・lang の参照に漏れなし')
