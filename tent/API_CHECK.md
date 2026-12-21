# API_CHECK（tent が使う 26.2 / Fabric API の裏取り）

`/home/claude/apidump`（javap 出力）で、使っている宣言を機械的に照合した結果。NG は 0 件（63 件中 63 件が dump に存在）。

| 宣言クラス | 使っているメンバー（dump の部分一致） | 用途 |
|---|---|---|
| `world.level.block.Block` | `static final int UPDATE_ALL` | setBlock フラグ |
| `world.level.block.state.BlockBehaviour` | `static <B extends net.minecraft.world.level.block.Block> com.mojang.serialization.MapCodec<B> simpleCodec` | codec |
| `world.level.block.state.BlockBehaviour$Properties` | `Properties strength(float, float)` | 壊れない硬さ |
| `world.level.block.state.BlockBehaviour$Properties` | `Properties lightLevel(java.util.function.ToIntFunction` | 屋根の光 |
| `world.level.block.state.BlockBehaviour$Properties` | `Properties setId(` | ID |
| `world.level.block.state.BlockBehaviour$Properties` | `Properties noLootTable()` |  |
| `world.level.block.state.BlockBehaviour$Properties` | `Properties sound(` |  |
| `world.item.Item$Properties` | `Properties stacksTo(int)` |  |
| `world.item.Item$Properties` | `Properties useItemDescriptionPrefix()` | lang キー item.everest.tent |
| `world.item.Item` | `InteractionResult useOn(net.minecraft.world.item.context.UseOnContext)` | 設営 |
| `world.item.context.UseOnContext` | `getClickedPos()` |  |
| `world.item.context.UseOnContext` | `getClickedFace()` |  |
| `world.item.context.UseOnContext` | `getItemInHand()` |  |
| `world.item.context.UseOnContext` | `getPlayer()` |  |
| `world.item.ItemStack` | `void shrink(int)` |  |
| `world.item.ItemStack` | `ItemStack(net.minecraft.world.level.ItemLike)` |  |
| `world.item.ItemStack` | `boolean isEmpty()` |  |
| `world.InteractionResult` | `Success SUCCESS_SERVER` |  |
| `world.InteractionResult` | `Success SUCCESS;` |  |
| `world.InteractionResult` | `Fail FAIL` |  |
| `world.InteractionResult` | `Pass PASS` |  |
| `world.entity.player.Player` | `void sendOverlayMessage(net.minecraft.network.chat.Component)` | アクションバー |
| `world.entity.player.Player` | `boolean isCreative()` |  |
| `world.entity.player.Player` | `ItemEntity drop(net.minecraft.world.item.ItemStack, boolean)` |  |
| `world.entity.player.Inventory` | `boolean add(net.minecraft.world.item.ItemStack)` |  |
| `world.entity.Entity` | `Direction getDirection()` |  |
| `world.entity.Entity` | `boolean isShiftKeyDown()` |  |
| `world.entity.Entity` | `void setShiftKeyDown(boolean)` | gametest |
| `world.entity.Entity` | `void snapTo(double, double, double)` | gametest |
| `server.level.ServerPlayer` | `ServerLevel level()` |  |
| `server.level.ServerLevel` | `SavedDataStorage getDataStorage()` |  |
| `world.level.storage.SavedDataStorage` | `T computeIfAbsent(net.minecraft.world.level.saveddata.SavedDataType<T>)` |  |
| `world.level.saveddata.SavedDataType` | `public net.minecraft.world.level.saveddata.SavedDataType(net.minecraft.resources.Identifier` |  |
| `world.level.saveddata.SavedData` | `void setDirty()` |  |
| `util.datafix.DataFixTypes` | `DataFixTypes LEVEL;` |  |
| `world.level.Level` | `boolean setBlock(net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState, int)` |  |
| `world.level.Level` | `boolean isLoaded(net.minecraft.core.BlockPos)` |  |
| `world.level.Level` | `ResourceKey<net.minecraft.world.level.Level> dimension()` |  |
| `world.level.Level` | `void playSound(net.minecraft.world.entity.Entity, net.minecraft.core.BlockPos, net.minecraft.sounds.SoundEvent, net.minecraft.sounds.SoundSource, float, float)` |  |
| `world.level.LevelHeightAccessor` | `boolean isOutsideBuildHeight(int)` |  |
| `world.level.block.state.BlockBehaviour$BlockStateBase` | `boolean isAir()` |  |
| `world.level.block.state.BlockBehaviour$BlockStateBase` | `boolean isFaceSturdy(net.minecraft.world.level.BlockGetter, net.minecraft.core.BlockPos, net.minecraft.core.Direction)` |  |
| `world.level.block.state.BlockBehaviour$BlockStateBase` | `FluidState getFluidState()` |  |
| `resources.ResourceKey` | `Identifier identifier()` |  |
| `resources.Identifier` | `getNamespace()` |  |
| `resources.Identifier` | `getPath()` |  |
| `resources.Identifier` | `Identifier fromNamespaceAndPath` |  |
| `core.BlockPos` | `Codec<net.minecraft.core.BlockPos> CODEC` |  |
| `core.UUIDUtil` | `Codec<java.util.UUID> CODEC` |  |
| `core.Direction` | `EnumCodec<net.minecraft.core.Direction> CODEC` |  |
| `core.Direction` | `int getStepX()` |  |
| `core.Direction` | `Direction getOpposite()` |  |
| `core.Direction` | `Direction$Axis getAxis()` |  |
| `core.Direction$Axis` | `boolean isVertical()` |  |
| `sounds.SoundEvents` | `SoundEvent WOOL_PLACE` |  |
| `sounds.SoundEvents` | `SoundEvent WOOL_BREAK` |  |
| `network.chat.Component` | `MutableComponent translatable(java.lang.String)` |  |
| `event.player.UseBlockCallback` | `interact(net.minecraft.world.entity.player.Player, net.minecraft.world.level.Level, net.minecraft.world.InteractionHand, net.minecraft.world.phys.BlockHitResult)` |  |
| `world.phys.BlockHitResult` | `BlockHitResult(net.minecraft.world.phys.Vec3, net.minecraft.core.Direction, net.minecraft.core.BlockPos, boolean)` | gametest |
| `world.phys.Vec3` | `Vec3 atCenterOf(net.minecraft.core.Vec3i)` | gametest |
| `gametest.framework.GameTestHelper` | `ServerPlayer makeMockServerPlayerInLevel()` | gametest |
| `nbt.NbtOps` | `NbtOps INSTANCE` | gametest |
| `world.level.block.Blocks` | `Block AIR` |  |

NG: 0

## 自己テスト（javac 単体）
`tent/selftest/TentShapeSelfTest.java` と `TentShape.java`（Minecraft に依存しない形の部品）を javac で通し、入口が空き・中が囲まれ・ブロック数 31・すそ柱 11 を確認済み。

## 未確認
ローカルでは MC をビルドできないため、Java 全体のコンパイルと gametest の実行は CI で確認する。
