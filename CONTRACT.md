# 3c_Great Wall 取り決め
海（老龍頭）から砂漠（嘉峪関）まで 54,000 ブロックをただ歩く Fabric MOD（Minecraft 26.2, Java 25）。mod id `greatwall`、パッケージ `amaguri.greatwall`。
Y = 実際の標高(m)。X=東, Z=南。世界の高さ -64〜2031（26.2 の上限。道から5km以上離れた1976m超の山だけ平らに切る）。道は東→西。

## データ（CI が `terrain/world.py` で作り jar の `gw_data/` に入れる）
- すべて little endian・gzip。読むのは `core/`（GwData, GwRoute）だけ。各担当は core の API だけを使う。
- grid.bin: int32 w,h,x0,z0,cell / int16 標高×8（行ごと差分） / int16 水面×8（行ごと差分, -32768=無し） / uint8 種類（0草 1岩 2黄土 3砂 4水底 5枯れ草）
- route.bin: int32 n / float32 x[n], z[n], deck[n], ground[n] / uint8 style[n], ruin[n]
- towers.json, meta.json（区間）
- far.bin: int32 w,h / float32 x0,z0,cell(32) / int16 高さ(m, 水面は水面の高さ) / uint8 種類（上と同じ＋6=水面）

## 地面の決まり
- `Grid.surfaceY(x,z)` が一番上の地面ブロック。**削らない・盛らない**（本物の地形を守る）。水は `waterY` 以下〜地面の上を満たす。
- deck は足が乗る面の高さ（ブロックの上面）。deck=100.5 なら Y=100 に下付きハーフ。塔の前後8ブロックは整数で平ら。

## チャンク生成の順（gen/ が呼ぶ）
1. 地面と水 2. `wall.WallBuilder.placeInChunk(ChunkAccess)` 3. `plants.Plants.placeInChunk(ChunkAccess)`
- 2 と 3 は「列ごとの純粋な計算」にする: 結果は座標だけで決まり、隣のチャンクを読まない・書かない（はみ出す物は隣のチャンク側でも同じ計算をして自分の分だけ置く）。
- 複数スレッドから呼ばれる。共有の可変状態を持たない。ブロックの書き込みは `chunk.getSection(chunk.getSectionIndex(y)).setBlockState(x&15, y&15, z&15, state, false)`。

## フォルダと担当
core/ 司令塔 ・ gen/ W1 ・ wall/ W2 ・ far/ hud/ W3 ・ plants/ W4 ・ src/ test/ terrain/ .github/ 司令塔（W1 は GenGameTest、W2 は WallGameTest だけ test/ に置く）
入口: `gen.GwGen.init()`、`far.FarTerrain.init()`、`hud.WalkHud.init()`。

## 共通の API の注意（26.2）
- API は必ず /home/claude/apidump（javap の出力）で確かめる。流用元の実績コードは /home/claude/everest（`git show origin/main:<path>`）。
- 色つきブロックは `Blocks.DYED_TERRACOTTA.yellow()` 等の形。`Identifier.fromNamespaceAndPath`。HUD は everest の hud/Altimeter.java の登録方法を写す。
- 画面の文字は英語設定でも日本語。
