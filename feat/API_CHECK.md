# API_CHECK（feat が使う 26.2 / Fabric API の裏取り）

`/home/claude/apidump`（javap 出力）で、使っている宣言がすべて存在することを確認した結果。
宣言クラスごとに 1 行。NG があれば末尾の件数が 0 でない。

| 宣言クラス | 使っているメンバー（dump の行） | 用途 |
|---|---|---|
| `world.level.block.Block` | `public net.minecraft.world.level.block.Block(net.minecraft.world.level.block.state.BlockBehaviour$Properties)` | ブロックの基底（コンストラクタ） |
| `world.level.block.Block` | `public static final int UPDATE_NONE` | placeInChunk の setBlockState フラグ |
| `world.level.block.Block` | `public final net.minecraft.world.level.block.state.BlockState defaultBlockState()` | 状態の生成 |
| `world.level.block.Block` | `public net.minecraft.world.level.block.state.StateDefinition<net.minecraft.world.level.block.Block, net.minecraft.world.level.block.state.BlockState> getStateDefinition()` | プロパティ名の引き |
| `world.level.block.Block` | `public static net.minecraft.world.phys.shapes.VoxelShape box(double, double, double, double, double, double)` | 当たり判定・選択枠 |
| `world.level.block.state.BlockBehaviour` | `public static <B extends net.minecraft.world.level.block.Block> com.mojang.serialization.MapCodec<B> simpleCodec(java.util.function.Function<net.minecraft.world.level.block.state.BlockBehaviour$Properties, B>)` | codec |
| `world.level.block.state.BlockBehaviour` | `protected abstract com.mojang.serialization.MapCodec<? extends net.minecraft.world.level.block.Block> codec()` | codec の上書き |
| `world.level.block.Block` | `protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition$Builder<net.minecraft.world.level.block.Block, net.minecraft.world.level.block.state.BlockState>)` | プロパティの宣言 |
| `world.level.block.state.BlockBehaviour` | `protected net.minecraft.world.phys.shapes.VoxelShape getShape(net.minecraft.world.level.block.state.BlockState, net.minecraft.world.level.BlockGetter, net.minecraft.core.BlockPos, net.minecraft.world.phys.shapes.CollisionContext)` | 形の上書き |
| `world.level.block.state.BlockBehaviour$Properties` | `public static net.minecraft.world.level.block.state.BlockBehaviour$Properties of()` |  |
| `world.level.block.state.BlockBehaviour$Properties` | `public net.minecraft.world.level.block.state.BlockBehaviour$Properties noCollision()` | 当たり判定なし |
| `world.level.block.state.BlockBehaviour$Properties` | `public net.minecraft.world.level.block.state.BlockBehaviour$Properties noOcclusion()` |  |
| `world.level.block.state.BlockBehaviour$Properties` | `public net.minecraft.world.level.block.state.BlockBehaviour$Properties instabreak()` |  |
| `world.level.block.state.BlockBehaviour$Properties` | `public net.minecraft.world.level.block.state.BlockBehaviour$Properties strength(float)` |  |
| `world.level.block.state.BlockBehaviour$Properties` | `public net.minecraft.world.level.block.state.BlockBehaviour$Properties sound(net.minecraft.world.level.block.SoundType)` |  |
| `world.level.block.state.BlockBehaviour$Properties` | `public net.minecraft.world.level.block.state.BlockBehaviour$Properties noLootTable()` |  |
| `world.level.block.state.BlockBehaviour$Properties` | `public net.minecraft.world.level.block.state.BlockBehaviour$Properties setId(net.minecraft.resources.ResourceKey<net.minecraft.world.level.block.Block>)` | ブロック ID（26.x で必須） |
| `world.level.block.SoundType` | `public static final net.minecraft.world.level.block.SoundType WOOL` |  |
| `world.level.block.SoundType` | `public static final net.minecraft.world.level.block.SoundType METAL` |  |
| `world.level.block.state.StateDefinition$Builder` | `public net.minecraft.world.level.block.state.StateDefinition$Builder<O, S> add(net.minecraft.world.level.block.state.properties.Property<?>...)` |  |
| `world.level.block.state.StateDefinition` | `public net.minecraft.world.level.block.state.properties.Property<?> getProperty(java.lang.String)` |  |
| `world.level.block.state.properties.Property` | `public abstract java.util.Optional<T> getValue(java.lang.String)` | 値の文字列→値 |
| `world.level.block.state.properties.EnumProperty` | `public static <T extends java.lang.Enum<T> & net.minecraft.util.StringRepresentable> net.minecraft.world.level.block.state.properties.EnumProperty<T> create(java.lang.String, java.lang.Class<T>)` |  |
| `world.level.block.state.properties.BlockStateProperties` | `public static final net.minecraft.world.level.block.state.properties.EnumProperty<net.minecraft.core.Direction> HORIZONTAL_FACING` |  |
| `world.level.block.state.properties.BlockStateProperties` | `public static final net.minecraft.world.level.block.state.properties.EnumProperty<net.minecraft.core.Direction$Axis> HORIZONTAL_AXIS` |  |
| `world.level.block.state.StateHolder` | `public <T extends java.lang.Comparable<T>, V extends T> S setValue(net.minecraft.world.level.block.state.properties.Property<T>, V)` | BlockState.setValue |
| `world.level.block.state.StateHolder` | `public <T extends java.lang.Comparable<T>> T getValue(net.minecraft.world.level.block.state.properties.Property<T>)` | BlockState.getValue |
| `world.level.block.state.BlockBehaviour$BlockStateBase` | `public net.minecraft.world.level.block.Block getBlock()` |  |
| `util.StringRepresentable` | `public abstract java.lang.String getSerializedName()` | enum プロパティ |
| `world.phys.shapes.Shapes` | `public static net.minecraft.world.phys.shapes.VoxelShape or(net.minecraft.world.phys.shapes.VoxelShape, net.minecraft.world.phys.shapes.VoxelShape)` |  |
| `world.phys.shapes.Shapes` | `public static net.minecraft.world.phys.shapes.VoxelShape empty()` |  |
| `core.BlockPos` | `public net.minecraft.core.BlockPos(int, int, int)` |  |
| `core.BlockPos$MutableBlockPos` | `public net.minecraft.core.BlockPos$MutableBlockPos set(int, int, int)` |  |
| `core.Registry` | `public static <V, T extends V> T register(net.minecraft.core.Registry<V>, net.minecraft.resources.ResourceKey<V>, T)` | ブロック/アイテム登録 |
| `core.registries.BuiltInRegistries` | `public static final net.minecraft.core.DefaultedRegistry<net.minecraft.world.level.block.Block> BLOCK` |  |
| `core.registries.BuiltInRegistries` | `public static final net.minecraft.core.DefaultedRegistry<net.minecraft.world.item.Item> ITEM` |  |
| `core.registries.Registries` | `public static final net.minecraft.resources.ResourceKey<net.minecraft.core.Registry<net.minecraft.world.level.block.Block>> BLOCK` |  |
| `core.registries.Registries` | `public static final net.minecraft.resources.ResourceKey<net.minecraft.core.Registry<net.minecraft.world.item.Item>> ITEM` |  |
| `core.DefaultedRegistry` | `public abstract T getValue(net.minecraft.resources.Identifier)` | Registry.getValue(Identifier) |
| `core.Registry` | `public abstract T getValue(net.minecraft.resources.Identifier)` |  |
| `resources.ResourceKey` | `public static <T> net.minecraft.resources.ResourceKey<T> create(net.minecraft.resources.ResourceKey<? extends net.minecraft.core.Registry<T>>, net.minecraft.resources.Identifier)` |  |
| `resources.ResourceKey` | `public net.minecraft.resources.Identifier identifier()` | dimension の判定 |
| `resources.Identifier` | `public static net.minecraft.resources.Identifier fromNamespaceAndPath(java.lang.String, java.lang.String)` |  |
| `resources.Identifier` | `public static net.minecraft.resources.Identifier parse(java.lang.String)` |  |
| `world.item.Item$Properties` | `public net.minecraft.world.item.Item$Properties setId(net.minecraft.resources.ResourceKey<net.minecraft.world.item.Item>)` |  |
| `world.item.Item$Properties` | `public net.minecraft.world.item.Item$Properties useBlockDescriptionPrefix()` | block.everest.* の名前を使う |
| `world.item.BlockItem` | `public net.minecraft.world.item.BlockItem(net.minecraft.world.level.block.Block, net.minecraft.world.item.Item$Properties)` |  |
| `world.level.chunk.ChunkAccess` | `public abstract net.minecraft.world.level.block.state.BlockState setBlockState(net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState, int)` | placeInChunk の書き込み |
| `world.level.chunk.ChunkAccess` | `public net.minecraft.world.level.ChunkPos getPos()` |  |
| `world.level.chunk.ChunkAccess` | `public int getMinY()` |  |
| `world.level.chunk.ChunkAccess` | `public int getHeight()` |  |
| `world.level.chunk.LevelChunk` | `public net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos)` |  |
| `world.level.chunk.LevelChunk` | `public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(net.minecraft.core.BlockPos)` | 看板のブロックエンティティ |
| `world.level.ChunkPos` | `public int getMinBlockX()` |  |
| `world.level.ChunkPos` | `public int getMinBlockZ()` |  |
| `world.level.block.entity.SignBlockEntity` | `public boolean setText(net.minecraft.world.level.block.entity.SignText, boolean)` |  |
| `world.level.block.entity.SignBlockEntity` | `public boolean isWaxed()` | 看板の「済み」記録 |
| `world.level.block.entity.SignBlockEntity` | `public boolean setWaxed(boolean)` |  |
| `world.level.block.entity.SignText` | `public net.minecraft.world.level.block.entity.SignText(net.minecraft.network.chat.Component[], net.minecraft.network.chat.Component[], net.minecraft.world.item.DyeColor, boolean)` |  |
| `world.level.block.SignBlock` | `public abstract class SignBlock extends net.minecraft.world.level.block.BaseEntityBlock implements net.minecra` |  |
| `world.item.DyeColor` | `public static final net.minecraft.world.item.DyeColor BLACK` |  |
| `network.chat.Component` | `public static net.minecraft.network.chat.MutableComponent literal(java.lang.String)` |  |
| `server.level.ServerLevel` | `public class ServerLevel extends net.minecraft.world.level.Level implements net.minecraft.world.level.WorldGen` |  |
| `world.level.Level` | `public net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension()` |  |
| `fabric.event.lifecycle.v1.ServerChunkEvents` | `public static final net.fabricmc.fabric.api.event.Event<net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents$Load> CHUNK_LOAD` |  |
| `fabric.event.lifecycle.v1.ServerChunkEvents$Load` | `public abstract void onChunkLoad(net.minecraft.server.level.ServerLevel, net.minecraft.world.level.chunk.LevelChunk, boolean)` |  |
| `fabric.event.Event` | `public abstract void register(T)` |  |
| `fabric.gametest.v1.GameTest` | `public interface GameTest extends java.lang.annotation.Annotation` |  |
| `gametest.framework.GameTestHelper` | `public net.minecraft.server.level.ServerLevel getLevel()` |  |
| `gametest.framework.GameTestHelper` | `public void fail(java.lang.String)` |  |
| `gametest.framework.GameTestHelper` | `public void succeed()` |  |
| `world.level.Level` | `public net.minecraft.world.level.chunk.LevelChunk getChunk(int, int)` | テストでチャンク取得 |
| `world.level.BlockGetter` | `public abstract net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos)` |  |
| `world.level.block.Blocks` | `public static final net.minecraft.world.level.block.Block LADDER` | （旧: バニラ ladder。現在は everest:fixed_rope_climb を使う） |
| `world.level.block.LadderBlock` | `public static final net.minecraft.world.level.block.state.properties.EnumProperty<net.minecraft.core.Direction> FACING` | はしごの向き（プロパティ名 facing、値は north/south/east/west） |
| `core.Direction` | `public static net.minecraft.core.Direction valueOf(java.lang.String)` | gametest で facing 名から Direction |
| `core.BlockPos` | `public net.minecraft.core.BlockPos relative(net.minecraft.core.Direction)` | gametest で壁の位置 |
| `core.Direction` | `public net.minecraft.core.Direction getOpposite()` | 同上 |
| `world.level.Level` | `public boolean setBlock(net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState, int)` | gametest で壁を立てる |
| `world.level.block.Blocks` | `public static final net.minecraft.world.level.block.Block STONE` | 同上 |
| `world.level.block.state.BlockState` | `public boolean canSurvive(net.minecraft.world.level.LevelReader, net.minecraft.core.BlockPos)` | はしごが壁に付いているかの検査 |
| `tags.BlockTags` | `public static final net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> CLIMBABLE` | climbable タグ（LivingEntity.onClimbable が見る） |
| `world.level.block.state.properties.BlockStateProperties` | `public static final EnumProperty<net.minecraft.core.Direction> HORIZONTAL_FACING` | 縦ロープの向き |
| `world.entity.LivingEntity` | `public boolean onClimbable()` | 登れる判定の本体（タグ参照） |
| `core.TypedInstance` | `public default boolean is(net.minecraft.tags.TagKey<T>)` | BlockState.is(BlockTags.CLIMBABLE) |

## dump の対象外（ライブラリ）

- `com.mojang.serialization.MapCodec`: DFU（MC 同梱）。apidump の対象外
- `com.google.gson.JsonObject / JsonArray / JsonElement`: Gson（MC 同梱）。W2 の EverestData.features() の戻り値型。apidump の対象外

## コンパイル検査

dump から型だけの stub を自動生成し（全 7,558 クラスの public/protected メンバー）、feat の全ソースと gametest を javac で通した（feat・test のエラー 0）。
`feat/tools/` の gen_assets.py（アセット生成）と check_refs.py（参照漏れ検査）はこのリポジトリ内で再実行できる。

## 結果: NG 0 件
