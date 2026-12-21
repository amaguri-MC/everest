# W12 リュック API 照合（/home/claude/apidump の javap 出力で確認）

確認済み（宣言が存在することを dump で見た）:

| 使用 API | dump の場所 |
|---|---|
| `AttachmentRegistry.create(Identifier, Consumer<Builder>)`、`Builder.persistent/copyOnDeath/initializer/syncWith`、`AttachmentSyncPredicate.all()` | fabric/.../attachment/v1.txt |
| `AttachmentTarget.getAttachedOrElse/getAttachedOrCreate/setAttached/hasAttached` | 同上 |
| `DyeColor.CODEC / STREAM_CODEC / byName / byId / getId / getSerializedName / getTextureDiffuseColor` | minecraft/.../world/item.txt |
| `ExtendedMenuType(ExtendedFactory, StreamCodec)`、`ExtendedMenuProvider.getScreenOpeningData` | fabric/.../menu/v1.txt |
| `ServerPlayer.openMenu(MenuProvider)` → OptionalInt、`sendOverlayMessage(Component)` | minecraft/.../server/level.txt |
| `AbstractContainerMenu(MenuType, int)`、`addSlot`、`moveItemStackTo`、`quickMoveStack`、`stillValid`、`checkContainerSize` | minecraft/.../world/inventory.txt |
| `Slot(Container,int,int,int)`、`setByPlayer`、`SimpleContainer(int)`、`Container` の全メソッド、`ContainerHelper.removeItem/takeItem` | 同上 / world.txt |
| `FabricBlockEntityTypeBuilder.create(Factory, Block...)`、`BuiltInRegistries.BLOCK_ENTITY_TYPE / MENU` | fabric/.../block/entity.txt, core/registries.txt |
| `BlockEntity.saveAdditional(ValueOutput)` / `loadAdditional(ValueInput)`、`ValueOutput.store(String,Codec,T)`、`ValueInput.read(String,Codec)` | world/level/block/entity.txt, storage.txt |
| `UUIDUtil.CODEC`、`ItemStack.OPTIONAL_CODEC`、`ItemStack.isSameItemSameComponents / matches` | core.txt, world/item.txt |
| `BlockBehaviour.Properties.strength(float,float) / pushReaction / noLootTable / setId`、`PushReaction.BLOCK`、`BlockState.canBeReplaced()` | world/level/block/state.txt |
| `EnumProperty.create(String, Class)`、`BlockStateProperties.HORIZONTAL_FACING`、`EntityBlock.newBlockEntity` | 同上 |
| `UseBlockCallback` / `UseEntityCallback` / `PlayerBlockBreakEvents.BEFORE` | fabric/.../event/player.txt |
| `ServerPlayConnectionEvents.JOIN`（`onPlayReady(ServerGamePacketListenerImpl, PacketSender, MinecraftServer)`）、`ServerTickEvents.START_SERVER_TICK` | fabric/.../networking/v1.txt, event/lifecycle/v1.txt |
| `Inventory.getItem/setItem/getContainerSize/getSelectedSlot/setSelectedSlot/add`、`ItemEntity.setPickUpDelay/setNoPickUpDelay/hasPickUpDelay` | world/entity/player.txt, world/entity/item.txt |
| `LivingEntity.yBodyRot`、`Entity.level()`（ServerPlayer は ServerLevel）、`getDirection()`、`isShiftKeyDown()` | world/entity.txt, server/level.txt |
| `LivingEntityRenderLayerRegistrationCallback`（ミックスイン不要でレイヤー追加）、`ModelLayerRegistry.registerModelLayer` | fabric/.../client/rendering/v1.txt |
| `RenderLayer.submit(PoseStack, SubmitNodeCollector, int, S, float, float)`、`getParentModel()`、`OrderedSubmitNodeCollector.submitModel(Model, S, PoseStack, Identifier, int, int, int, CrumblingOverlay)` | minecraft-client/.../renderer/entity/layers.txt, renderer.txt |
| `HumanoidModel.body`、`ModelPart.translateAndRotate`、`EntityModel(ModelPart)`、`CubeListBuilder.texOffs/addBox`、`LayerDefinition.create`、`ModelLayerLocation(Identifier,String)` | minecraft-client/.../model.txt, model/geom.txt |
| `AvatarRenderState.id / isSpectator`、`EntityRenderState.isInvisible / outlineColor`、`EntityRendererProvider$Context.bakeLayer` | minecraft-client/.../renderer/entity/state.txt, entity.txt |
| `AbstractContainerScreen(T, Inventory, Component, int, int)`、`extractBackground / extractLabels`、`GuiGraphicsExtractor.fill / text` | minecraft-client/.../gui/screens/inventory.txt, gui |
| `Minecraft.gameMode.getPlayerMode()`、`ClientTickEvents.END_CLIENT_TICK`、`InventoryScreen` | minecraft-client |
| `GameTestHelper.makeMockServerPlayerInLevel / absolutePos / absoluteVec`、`ServerPlayer.setGameMode(GameType)` | minecraft/.../gametest/framework.txt, server/level.txt |

不確か（dump だけでは裏が取れない・環境依存）:
- `MenuScreens.register` は dump では private、`ScreenConstructor` は package-private。Fabric の transitive access widener で公開される前提。コンパイルが通らなければ BackpacksClient の 1 行だけを直す。
- `submitModel` の 3 つの int は (light, overlay, outlineColor) と解釈（dump に引数名なし）。
- モデルの UV 展開（上・下・左・前・右・後）と見本画像の対応は、バニラの標準展開を前提にした。実機で上下の向きだけ確認。
- gametest のモックプレイヤーで同期つき attachment を設定できるか（Fabric の同期処理がモックの接続で落ちないか）。
- ブロック破壊禁止は PlayerBlockBreakEvents.BEFORE。爆発などは強度 -1 の耐性（3600000）で防ぐ。

## W17（両手・倒れた本人のリュック）追記

| 使用 API | dump の場所 |
|---|---|
| `Inventory.SLOT_OFFHAND / getSelectedSlot / setSelectedSlot` | minecraft/.../world/entity/player.txt |
| `ClientboundSetHeldSlotPacket(int)`、`ServerPlayer.connection`、`ServerGamePacketListenerImpl.send(Packet)` | network/protocol/game.txt, server/level.txt, server/network.txt |
| `AbstractContainerMenu.clicked(int,int,ContainerInput,Player)`、`ContainerInput.SWAP`、`Slot.getContainerSlot` | world/inventory.txt |
| `GlobalPos.of / CODEC / dimension / pos`、`MinecraftServer.getLevel`、`ServerLevel.getServer` | core.txt, server.txt, server/level.txt |
| `AttachmentSyncPredicate.targetOnly()`、`getAttached / removeAttached` | fabric/.../attachment/v1.txt |
| `ClientTickEvents.START_CLIENT_TICK`、`ClientPacketListener.sendCommand(String)` | fabric lifecycle, minecraft-client/.../multiplayer.txt |

未確認: `rescue`（W16 が並行作成）の `Rescue.isDowned(Player)` / `canOpenOwnPack(ServerPlayer)` は CONTRACT の形で呼んでいる。
