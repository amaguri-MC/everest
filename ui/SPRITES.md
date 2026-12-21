# W13 が使うバニラのスプライト / テクスチャ（26.2）

ローカルには 26.2 の client jar が無い（/home/claude/shots/vanilla はデータだけ）。apidump では「その定数がある」ことまでしか分からず、文字列の値は見えない。
下の名前は 1.20.2 以降の GUI スプライト方式の名前で、26.2 でも同じと見ている。**client gametest のスクショで確認する前提**（違えば紫黒のミッシングテクスチャで一目で分かる）。

| 使う所 | 名前 | 根拠（apidump） | 大きさ |
|---|---|---|---|
| 両手のマス（左右に 2 枠） | `minecraft:hud/hotbar`（左 21px と右端 1px を切り出し） | `Hud.HOTBAR_SPRITE` がある | 182×22 |
| 体力 | `minecraft:hud/heart/container` `full` `half` | `Hud$HeartType` がある（名前の文字列は未確認） | 9×9 |
| 体温バー（背景） | `minecraft:boss_bar/white_background`（左 90px＋右端 1px） | `BossHealthOverlay` の色別スプライト（white を含む 7 色） | 182×5 |
| 体温バー（中身） | `minecraft:boss_bar/white_progress` を温度の色で染める（blitSprite の色付き版） | 同上 | 182×5 |
| 霜（W10 FrostHud） | `minecraft:textures/misc/powder_snow_outline.png`（テクスチャ。スプライトではない） | `Hud.POWDER_SNOW_OUTLINE_LOCATION` がある | 画面全体に引き伸ばし |

スプライトを使わないもの（崩れようがない）:
- ザック画面のパネルとスロット: バニラのコンテナ背景と同じ色（#C6C6C6・白・#555555・黒の外枠、スロット #373737/#8B8B8B/白）を fill で描く。
- 吹雪の「❄」: バニラのフォント（unifont のフォールバックに U+2744 がある）の文字。
- 標高・体温の数字: バニラのフォント。数字は経験値レベルと同じ「黒で 4 方向にずらして描いてから色」。

スクショで見る所: ①両手の枠の右端が欠けていない ②ハートが出る ③体温バーの右端 ④白いボスバーが染まっている（染まらない場合は色別スプライト red/yellow/blue に切り替える: UiModel.barTint の代わりに温度でスプライト名を選ぶ）。
