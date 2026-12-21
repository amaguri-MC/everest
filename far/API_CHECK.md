# far/ で使う 26.2 API（apidump での確認）

apidump = javap の出力（minecraft-client/, fabric/）。行番号はその時点のもの。

| 使い方 | API | apidump |
|---|---|---|
| 描くタイミング | `LevelRenderEvents.BEFORE_TRANSLUCENT_TERRAIN` | fabric/.../rendering/v1/level.txt:86 |
| コールバック | `LevelRenderEvents$BeforeTranslucentTerrain.beforeTranslucentTerrain(LevelRenderContext)` | 同 :63 |
| 提出先 | `LevelRenderContext.submitNodeCollector()` / `poseStack()` | 同 :34, :35 |
| カメラ | `AbstractLevelRenderContext.levelState()` → `LevelRenderState.cameraRenderState` | 同 :5 / minecraft-client/.../renderer/state/level.txt:84 |
| カメラ位置・向き | `CameraRenderState.pos`(Vec3) / `xRot` / `yRot` | state/level.txt:54–56 |
| 投影の奥行き上限 | `CameraRenderState.depthFar` | state/level.txt:66 |
| 画角（円錐の間引き） | `CameraRenderState.projectionMatrix`（JOML `Matrix4f.m00()/m11()`） | state/level.txt:67 |
| Vec3 の成分 | `Vec3.x / y / z`（public final double） | world/phys.txt:176– |
| ジオメトリの提出 | `OrderedSubmitNodeCollector.submitCustomGeometry(PoseStack, RenderType, SubmitNodeCollector$CustomGeometryRenderer)`（SubmitNodeCollector が継承） | renderer.txt:896, :1937 |
| 頂点を出す関数 | `SubmitNodeCollector$CustomGeometryRenderer.render(PoseStack$Pose, VertexConsumer)` | renderer.txt:1934 |
| 頂点 | `VertexConsumer.addVertex(PoseStack$Pose, float, float, float)` / `setColor(int)`（ARGB） | com/mojang/blaze3d/vertex.txt:485, :471 |
| PoseStack | `pushPose()` / `popPose()` | vertex.txt:234, :235 |
| RenderType | `RenderTypes.debugFilledBox()` | renderer/rendertype.txt:266 |
| 描画距離 | `Minecraft.getInstance()` / `Minecraft.options` / `Options.getEffectiveRenderDistance()` | client.txt:762, :569, :1697 |
| 次元の判定 | `Minecraft.level` / `Level.dimensionTypeRegistration()` / `Holder.is(ResourceKey)` | client.txt:613 / world/level.txt:742 / core.txt:838 |
| 次元タイプのキー | `ResourceKey.create` / `Registries.DIMENSION_TYPE` / `Identifier.fromNamespaceAndPath` | resources.txt:441 / core/registries.txt:286 / resources.txt:143 |
| 昼夜の明るさ | `Level.getSkyDarken()` | world/level.txt:738 |

ログは slf4j（`org.slf4j.LoggerFactory`、Minecraft と Fabric Loader に同梱のライブラリ。apidump の対象外）。

## RenderType の選び方

- `debugFilledBox()` を使う。位置＋頂点色だけでテクスチャ不要、26.2 で `submitCustomGeometry` から四角形（4頂点ずつ）を出して描けた実績がある。
- 候補の `debugQuads()`（rendertype.txt:268）も位置＋色だが、26.2 で描けた実績が無いので使わない。javap にはパイプラインの中身（頂点の並べ方・カリング・深度書き込み）が出ないので、どちらも実機のスクショで確かめる。
- 表裏は両方出す（カリングの向きに頼らない）。`FarTerrain.renderType()` の1か所で差し替えられる。

## 奥行き上限について

遠景は数 km〜数十 km 先にあり、投影の奥行き上限（`depthFar`）より遠い。各頂点をカメラからの光線に沿って `depthFar` の 0.92 倍以内へ近づける
（境目までは等倍、その先は対数で単調に圧縮）。同じ光線上なので画面上の形は変わらず、奥行きの順も保たれる。
頂点色のシェーダーなのでバニラの霧はかからない想定で、空気遠近は頂点色に焼き込む。

## シェーダー（Iris）対応（W15, 2026-12-21）

シェーダーパック（Iris）はデバッグ用の描き方（`debugFilledBox`）を gbuffers で捨てる/上書きするので、パック有効時だけエンティティ用の描き方に切り替える。
シェーダー無し（バニラ、Iris ありでもパック無効）は従来の `debugFilledBox` のまま（頂点の並び・色は従来と同一をローカルで確認）。

| 使い方 | API | apidump |
|---|---|---|
| シェーダー時の RenderType | `RenderTypes.entitySolid(Identifier)` | minecraft-client/.../renderer/rendertype.txt:220 |
| 頂点の属性 | `VertexConsumer.setUv(float,float)` / `setOverlay(int)` / `setLight(int)` / `setNormal(PoseStack$Pose,float,float,float)` | com/mojang/blaze3d/vertex.txt:472, :480, :479, :488 |
| overlay なし | `OverlayTexture.NO_OVERLAY` | renderer/texture.txt:88 |
| 明るさ（空が見えている最大・ブロック光 0） | `net.minecraft.util.LightCoordsUtil.FULL_SKY` | minecraft-client/net/minecraft/util.txt:1770 |
| 1×1 白テクスチャ | `NativeImage(int,int,boolean)` / `setPixel(int,int,int)` | com/mojang/blaze3d/platform.txt:542, :562 |
| 動的テクスチャ | `DynamicTexture(Supplier<String>, NativeImage)` / `upload()` | renderer/texture.txt:29, :34 |
| 登録 | `Minecraft.getTextureManager()` / `TextureManager.register(Identifier, AbstractTexture)` | client.txt:774 / renderer/texture.txt:441 |
| Iris の有無 | `FabricLoader.getInstance().isModLoaded("iris")`（Fabric Loader。apidump の対象外） | — |
| パック有効か | `net.irisshaders.iris.api.v0.IrisApi.getInstance().isShaderPackInUse()` をリフレクションで呼ぶ（Iris にコンパイル依存しない＝build.gradle 変更なし） | Iris 公開 API v0（apidump の対象外） |

- テクスチャは assets に置かず、描画スレッドで初回に `everest:far_white` として動的に登録する（far/ に resources の srcDir が無く、build.gradle を変えずに済むため）。
- シェーダー時の頂点: 色＝分類色（陰影・空気遠近・昼夜は焼き込まない＝シェーダーに任せる）、UV＝(0.5,0.5)、overlay＝NO_OVERLAY、light＝FULL_SKY、法線＝格子の中心差分による面の向き（裏面は逆向き、縁の帯は上の点の法線）。
- 奥行きの圧縮（depthFar の 0.92 倍以内）は両方の描き方で同じ。シェーダーパックの霧は圧縮後の距離で掛かる。
- 注意: Complementary などの「描画距離の端の霧（Border Fog）」は描画距離より先を空の色で塗るので、描き方を変えても遠景が隠れうる。iris.yml は初期設定と BORDER_FOG=false の両方を撮る。
- Distant Horizons（mod id `distanthorizons`）が入っていれば `FarTerrain.init()` は何もしない（遠景は DH の LOD に任せ、二重描画しない）。判定は `FabricLoader.isModLoaded`。
- DH の公開 API（world generator override で far.bin から LOD を渡す案）は未使用。iris.yml が DH の jar を javap して shots-iris の `dh-api/api.txt` に出すので、それを見てから書く。
