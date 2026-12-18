# W4 高度計 API 照合（/home/claude/apidump）

| 使用 API | apidump の場所 | 結果 |
|---|---|---|
| `HudElementRegistry.addLast(Identifier, HudElement)` | fabric/.../client/rendering/v1/hud.txt | 確認 |
| `HudElement.extractRenderState(GuiGraphicsExtractor, DeltaTracker)` | 同上 | 確認 |
| `GuiGraphicsExtractor.text(Font, Component, int, int, int)` | minecraft-client/.../client/gui.txt | 確認 |
| `GuiGraphicsExtractor.fill(int, int, int, int, int)` | 同上 | 確認 |
| `Font.width(String)`, `Font.lineHeight` | minecraft-client/.../client/gui.txt | 確認 |
| `Minecraft.getInstance()`, `.font`, `.level`, `.player` | minecraft-client/.../client.txt | 確認 |
| `Level.dimension()` | minecraft/.../world/level.txt | 確認 |
| `Registries.DIMENSION` | minecraft/.../core/registries.txt | 確認 |
| `ResourceKey.create(ResourceKey<Registry<T>>, Identifier)` | minecraft/.../resources.txt | 確認 |
| `Identifier.fromNamespaceAndPath(String, String)` | minecraft-client/.../resources.txt | 確認 |
| `Component.translatable(String, Object...)`, `Component.literal` | minecraft/.../network/chat.txt | 確認 |
| `ClientCommandRegistrationCallback.EVENT`（`register(CommandDispatcher, CommandBuildContext)`） | fabric/.../client/command/v2.txt | 確認 |
| `ClientCommands.literal(String)` | fabric/.../client/command/v2.txt | 確認 |
| `FabricClientCommandSource.sendFeedback(Component)` | 同上 | 確認 |
| `DeltaTracker` | minecraft-client/.../client.txt | 確認 |

未確認（apidump に無い）:
- `CommandDispatcher.register` / `LiteralArgumentBuilder.then` / `executes`（Brigadier の標準 API。apidump に該当の一覧が無い）
- `Entity.getY()`（バニラの標準 API）
- F1 で HUD が消えること: GuiRenderState に `isHudHidden` があるが、HudElement からは参照できない。Fabric の HUD 描画が隠す前提。
- `config/everest.json` の場所: FabricLoader の API は apidump に無いため、実行ディレクトリ相対の `config/` を使う（gson も使わず手書き）。
