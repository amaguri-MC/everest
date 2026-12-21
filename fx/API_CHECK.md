# fx/ で使う 26.2 API（apidump での確認）

apidump = javap の出力（minecraft-client/, fabric/）。行番号はその時点のもの。
本体 jar の assets/minecraft/post_effect・shaders/post の実物はローカルに無い（apidump/files は lang と recipe だけ）。
JSON とシェーダーの書き方は下の「未確認」を CI の書き出しで確かめる。

| 使い方 | API | apidump |
|---|---|---|
| 掛けるタイミング | `LevelRenderEvents.END_MAIN`（`EndMain.endMain(LevelRenderContext)`） | fabric/.../rendering/v1/level.txt:88, :70 |
| カメラ・空の状態 | `AbstractLevelRenderContext.levelState()` → `LevelRenderState.cameraRenderState` / `skyRenderState` | level.txt:5 / minecraft-client/.../renderer/state/level.txt:84, :92 |
| 投影・視線の行列 | `CameraRenderState.projectionMatrix` / `viewRotationMatrix`（JOML Matrix4f）/ `depthFar` / `fogType` | state/level.txt:66–68, :63 |
| 太陽の角度 | `SkyRenderState.sunAngle`（float。度かラジアンかは javap で分からない → 時計から近い方を選ぶ） | state/level.txt:173 |
| 時計 | `Level.getDefaultClockTime()` | minecraft-client/.../world/level.txt:714 |
| 昼夜 | `Level.getSkyDarken()`（far/ と同じ式） | world/level.txt:738 |
| 水・溶岩・粉雪の中 | `FogType.WATER / LAVA / POWDER_SNOW` | world/level/material.txt:186– |
| post effect の取得 | `Minecraft.getShaderManager()` → `ShaderManager.getPostChain(Identifier, Set<Identifier>)` | client.txt:775 / renderer.txt:1635 |
| 外から渡せるターゲット | `LevelTargetBundle.MAIN_TARGETS` | renderer.txt:713 |
| 掛ける | `PostChain.process(RenderTarget, GraphicsResourceAllocator)` | renderer.txt:993 |
| 画面のターゲット | `GameRenderer.mainRenderTarget()`（Minecraft には getMainRenderTarget が無い） | renderer.txt:385 |
| 一時バッファの確保 | `new CrossFrameResourcePool(int)` / `endFrame()` | com/mojang/blaze3d/resource.txt:13–14 |
| JSON の形 | `PostChainConfig(targets, passes)`、`$InternalTarget(width?, height?, persistent, clearColor)`、`$Pass(vertex_shader, fragment_shader, inputs, output, uniforms)`、`$TargetInput(sampler_name, target, use_depth_buffer, bilinear)`、`$TextureInput(sampler_name, location, width, height, bilinear)` | renderer.txt:1010–1108 |
| 毎フレームの値 | `DynamicTexture(Supplier<String>, NativeImage)` / `upload()`、`NativeImage(int,int,boolean)` / `setPixel(int,int,int)`、`TextureManager.register(Identifier, AbstractTexture)` | renderer/texture.txt:29, :34 / blaze3d/platform.txt:542, :562 / texture.txt:441 |
| コマンド | `ClientCommandRegistrationCallback.EVENT`、`ClientCommands.literal`、`FabricClientCommandSource.sendFeedback` | fabric/.../command/v2.txt:14, :19 |
| Iris | far/ と同じ（`isModLoaded("iris")` ＋ `IrisApi.isShaderPackInUse()` をリフレクション） | — |
| 吹雪 | `amaguri.everest.body.client.BlizzardClient.intensity()`（W10） | 同じ jar |

## 毎フレーム変わる値の渡し方

post effect の uniform は JSON の固定値だけ（`Pass.uniforms` は `Map<String, List<UniformValue>>`、値はレコードで不変）。
太陽の画面位置・吹雪・昼夜・奥行きの上限・画角は、16×1 の動的テクスチャ `everest:textures/effect/fx_params.png` に
1 画素 1 値（R=上位 8bit, G=下位 8bit）で入れ、シェーダーで `texelFetch` して読む（`FxParams` が詰め方の正本、fsh の `param(i)` と番号を合わせる）。
JSON の `"location": "everest:fx_params"` を本体が `textures/effect/<名前>.png` に読み替える前提（1.21.2 以降の書き方）。
動的テクスチャはチェーンを初めて読み込む前に登録する。同じパスに全部 0 の PNG も同梱（効き 0 = 素通し）。

## 未確認（CI の本体 jar で確かめる）

1. 頂点シェーダー: 本体の post 用 vsh（`minecraft:post/blit` か `minecraft:core/screenquad` か）が分からないので、自前の
   `everest:post/fx_screen`（`gl_VertexID` で画面全体の三角形。3 頂点でも四角形 0,1,2/2,3,0 でも全体を覆う）を使う。
   ProjMat・SamplerInfo のブロックは宣言しない（本体が渡しても使わないだけ、の想定）。
2. サンプラー名: JSON の `sampler_name: "In"` → GLSL `uniform sampler2D InSampler;`（1.21.5 以降の書き方の想定）。
3. 奥行き: OpenGL の 0〜1（クリア 1.0、`depth*2-1` が NDC）、near=0.05 の想定。遠景（far/）は `depthFar` の 0.92 倍までに
   縮めてあるので、空（1.0）とは `depth >= 0.9999995` で分けられる。
4. `SkyRenderState.sunAngle` の単位と、空の回転（Y −90° → X a）が従来どおりか。違っても光の筋は
   「太陽の位置が明るい空か」を画面で確かめてから出すので、外れたら筋が出ないだけ。
5. END_MAIN（フレームグラフの main パスの中）から別のフレームグラフ（`process`）を回してよいか。駄目なら例外を記録して以後は掛けない。

CI の「vanilla」書き出しに足してほしいもの: `assets/minecraft/post_effect/*.json`, `assets/minecraft/shaders/post/*`,
`assets/minecraft/shaders/core/screenquad.vsh`（あれば）, `assets/minecraft/shaders/include/*.glsl`。

## 重さ（目安）

全画面の処理は 2 回（仕上げ・書き戻し）だけ。ブルームは 480×270 で 3 回（明るい所の取り出し・横・縦）、
光の筋は 320×180 で 2 回（空の明るい所・32 サンプルの放射ぼかし。太陽が画面外・吹雪・夜は先頭で打ち切り）。
1080p で 1 ms 前後の想定（実測は未）。
