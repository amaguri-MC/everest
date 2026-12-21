# API_CHECK（body が使う 26.2 / Fabric API の裏取り）

`/home/claude/apidump`（javap 出力）で宣言の存在を確認した。✓=確認済み。

## 体温・属性
- ✓ fabric `attachment.v1.AttachmentRegistry#create(Identifier, Consumer<Builder<A>>)` / `Builder#initializer(Supplier) #persistent(Codec) #copyOnDeath() #syncWith(StreamCodec<? super RegistryFriendlyByteBuf,A>, AttachmentSyncPredicate)`
- ✓ `AttachmentSyncPredicate#targetOnly()`、`AttachmentTarget#getAttachedOrElse / setAttached`（Entity 側）
- ✓ `net.minecraft.network.codec.ByteBufCodecs#DOUBLE / VAR_INT`
- ✓ `LivingEntity#getAttribute(Holder<Attribute>)`、`Attributes#MOVEMENT_SPEED / JUMP_STRENGTH`
- ✓ `AttributeInstance#getModifier(Identifier) / addOrUpdateTransientModifier / removeModifier(Identifier) / hasModifier / getValue / getBaseValue`
- ✓ `AttributeModifier(Identifier, double, Operation)` / `#amount()` / `Operation#ADD_MULTIPLIED_TOTAL`
- ✓ `Player#isCreative / isSpectator / getInventory`、`Inventory#add(ItemStack)`、`Entity#getY / isShiftKeyDown / getUUID / snapTo(double,double,double)`
- ✓ `Level#dimensionTypeRegistration()`、`Holder#is(ResourceKey)`、`Registries#DIMENSION_TYPE`

## 吹雪・通信
- ✓ `PayloadTypeRegistry#clientboundPlay().register(Type, StreamCodec)`、`CustomPacketPayload#codec(StreamMemberEncoder, StreamDecoder)` / `Type(Identifier)`
- ✓ `ServerPlayNetworking#send(ServerPlayer, CustomPacketPayload)`、`ClientPlayNetworking#registerGlobalReceiver(Type, PlayPayloadHandler)`（`receive(T, Context)`）
- ✓ `ServerPlayConnectionEvents#JOIN / DISCONNECT`、`ClientPlayConnectionEvents#DISCONNECT`
- ✓ `ServerTickEvents#END_SERVER_TICK`、`ServerLifecycleEvents#SERVER_STARTING / SERVER_STOPPED`、`ClientTickEvents#END_CLIENT_TICK`
- ✓ `MinecraftServer#getPlayerList().getPlayers() / overworld() / getTickCount()`、`RandomSource` は `Level#getRandom()`
- ✓ `CommandRegistrationCallback#EVENT`、`Commands#literal / argument / hasPermission / LEVEL_GAMEMASTERS`、`CommandSourceStack#getPlayerOrException / sendSuccess(Supplier,boolean) / getServer`
- ✓ `ServerPlayer#sendSystemMessage(Component, boolean)`（true=アクションバー）、`ServerPlayer#connection`

## ブロック・アイテム・スープ
- ✓ `Block`、`BlockBehaviour#useWithoutItem` は使わず `UseBlockCallback#EVENT`（`interact(Player, Level, InteractionHand, BlockHitResult)`）
- ✓ `InteractionResult#SUCCESS / PASS`、`BlockBehaviour$Properties#lightLevel(ToIntFunction) / noOcclusion / strength / sound / setId`
- ✓ `BlockBehaviour#canSurvive(BlockState, LevelReader, BlockPos)`、`BlockStateBase#isFaceSturdy(BlockGetter, BlockPos, Direction)`、`BlockStateProperties#LIT`
- ✓ `Block#animateTick(BlockState, Level, BlockPos, RandomSource)`、`Block#popResource(Level, BlockPos, ItemStack)`
- ✓ `Level#setBlock(BlockPos, BlockState, int)`、`removeBlock(BlockPos, boolean)`、`Block#UPDATE_ALL`
- ✓ `ServerLevel#sendParticles(T, double×3, int, double×4)`、`Level#playSound(Entity, BlockPos/xyz, SoundEvent|Holder, SoundSource, float, float)`
- ✓ `SoundEvents#FLINTANDSTEEL_USE / FIRE_EXTINGUISH / ITEM_PICKUP / GENERIC_DRINK(Holder)`、`SoundEvent#createVariableRangeEvent(Identifier)`、`BuiltInRegistries#SOUND_EVENT`、`Registries#SOUND_EVENT`
- ✓ `ParticleTypes#CLOUD / WHITE_SMOKE / SNOWFLAKE`、`Level#addParticle(ParticleOptions, double×6)`、`Level#playLocalSound(double×3, SoundEvent, SoundSource, float, float, boolean)`
- ✓ `Item$Properties#setId / stacksTo / useBlockDescriptionPrefix`、`BlockItem`、`ItemStack#getItem`
- ✓ `GameTestHelper#makeMockServerPlayerInLevel / absolutePos`

## client の画面
- ✓ `HudElementRegistry#addFirst(Identifier, HudElement)`、`HudElement#extractRenderState(GuiGraphicsExtractor, DeltaTracker)`
- ✓ `GuiGraphicsExtractor#fill(int×5) / guiWidth() / guiHeight()`
- ✓ `FogRenderer#setupFog(Camera, int, DeltaTracker, float, ClientLevel) → FogData`、`FogData` の public float `environmentalStart / environmentalEnd / renderDistanceEnd / skyEnd / cloudEnd` と `Vector4f color`

## 確認できなかったもの（ビルドで確認）
- Brigadier（`DoubleArgumentType` / `IntegerArgumentType`）は dump に入っていない標準 API。
- JOML `Vector4f#x/y/z/w` と `set(float,float,float,float)`（dump 対象外のライブラリ）。
- Mixin（`@Mixin` `@Inject` `@At` `CallbackInfoReturnable`）は dump 対象外。**`src/main/resources/fabric.mod.json` に `"mixins": [{"config": "everest_body.mixins.json", "environment": "client"}]` が必要**（司令塔の担当ファイル）。これが無くても吹雪の霧以外（雪・風・画面の白み）は動く。
- `makeMockServerPlayerInLevel()` の戻りが `connection` を持つか（持たなくても `BodyTemp.actionbar` は送らない。属性の同期が NPE になる場合は gametest が落ちる）。
- W11 の `amaguri.everest.tent.Tents.isSheltered(ServerPlayer)` は直接呼ぶ（BodyTemp / Soup / テスト）。W11 が入るまでコンパイルできない。
