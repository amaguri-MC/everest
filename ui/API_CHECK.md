# W13 API 照合（/home/claude/apidump）

| 使用 API | apidump の場所 | 結果 |
|---|---|---|
| `HudElementRegistry.replaceElement(Identifier, Function<HudElement,HudElement>)` / `addLast` | fabric/.../client/rendering/v1/hud.txt | 確認 |
| `VanillaHudElements.HOTBAR / HEALTH_BAR / FOOD_BAR / ARMOR_BAR / INFO_BAR / EXPERIENCE_LEVEL` | 同上 | 確認 |
| `GuiGraphicsExtractor.blitSprite(RenderPipeline, Identifier, int×4)` / `(…, int×8)` / `(…, int×9 色付き)` | minecraft-client/.../client/gui.txt | 確認 |
| `GuiGraphicsExtractor.blit(RenderPipeline, Identifier, int,int,float,float,int,int,int,int,int)` | 同上 | 確認 |
| `GuiGraphicsExtractor.item(LivingEntity, ItemStack, int, int, int)` / `itemDecorations(Font, ItemStack, int, int)` | 同上 | 確認 |
| `GuiGraphicsExtractor.text(Font, Component/String, int, int, int, boolean)` / `fill` / `guiWidth` / `guiHeight` | 同上 | 確認 |
| `RenderPipelines.GUI_TEXTURED` | minecraft-client/.../client/renderer.txt | 確認 |
| `Minecraft.gui`（`Gui.hud`）・`Hud.isHidden()`（F1） | client.txt / client/gui.txt | 確認 |
| `Minecraft.gameMode.getPlayerMode()`・`GameType` | client/multiplayer.txt / world/level.txt | 確認 |
| `Inventory.getSelectedSlot()` / `getItem(int)` | world/entity/player.txt | 確認 |
| `Level.dimensionTypeRegistration()` | world/level.txt | 確認 |
| `Identifier.withDefaultNamespace(String)` | resources.txt | 確認 |
| `AbstractContainerScreen.leftPos/topPos/extractBackground/extractLabels` | client/gui/screens/inventory.txt | 確認 |
| `DyeColor.byId` / `getTextureDiffuseColor` | world/item.txt | 確認 |
| `ChatFormatting` の色 | minecraft.txt | **26.2 には色を返すメソッドが無い** → バニラの RGB 値を UiModel に定数で持つ |

未確認:
- スプライト名の文字列（ui/SPRITES.md）。
- `blitSprite(…, int×8)` の引数順は 1.21 と同じ (texW, texH, u, v, x, y, w, h[, color]) と見ている。スクショで確認。
- Fabric の HUD 要素が F1 で自動で隠れるか → 自前で `Hud.isHidden()` を見ている（二重でも害なし）。

## W17 追記

| 使用 API | apidump の場所 | 結果 |
|---|---|---|
| `GuiGraphicsExtractor.blitSprite(RenderPipeline, Identifier, int×4)`（ハート） | minecraft-client/.../client/gui.txt | 確認 |
| `Component.keybind(String)` | minecraft/.../network/chat.txt | 確認 |
| `LivingEntity.getHealth()` | minecraft/.../world/entity.txt | 確認 |
| `Inventory.SLOT_OFFHAND` | world/entity/player.txt | 確認 |

未確認: ハートのスプライト名 `hud/heart/container|full|half`（dump には文字列が出ない。スクショで確認）。
