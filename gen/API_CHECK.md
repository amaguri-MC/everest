# API_CHECK（W2 が使った 26.2 API と apidump の確認）

確認元: /home/claude/apidump（minecraft/, minecraft-client/, fabric/）。✓=存在確認済み。

## ChunkGenerator 周り（minecraft/net/minecraft/world/level/）
- ✓ chunk.ChunkGenerator（abstract: codec, applyCarvers, buildSurface, spawnOriginalMobs, getGenDepth, fillFromNoise, getSeaLevel, getMinY, getBaseHeight, getBaseColumn, addDebugScreenInfo / 通常: getSpawnHeight, コンストラクタ(BiomeSource), フィールド biomeSource）
- ✓ biome.BiomeSource（CODEC）、biome.FixedBiomeSource（データ側 minecraft:fixed）、biome.BiomeManager
- ✓ chunk.ChunkAccess（getPos, getMinY, getHeight, getSection(int), getSectionIndex ← BlockGetter→LevelHeightAccessor の default）
- ✓ chunk.LevelChunkSection#setBlockState(int,int,int,BlockState,boolean)
- ✓ levelgen.Heightmap#primeHeightmaps(ChunkAccess,Set)、Heightmap$Types（WORLD_SURFACE_WG, OCEAN_FLOOR_WG）
- ✓ levelgen.RandomState、levelgen.blending.Blender、StructureManager、server.level.WorldGenRegion
- ✓ NoiseColumn(int, BlockState[])、LevelHeightAccessor（getMinY, getHeight）、ChunkPos#getMinBlockX/getMinBlockZ
- ✓ block.Blocks: STONE ANDESITE TUFF SNOW_BLOCK PACKED_ICE BLUE_ICE GRAVEL COBBLESTONE SANDSTONE BARRIER AIR, DYED_TERRACOTTA(ColorCollection<Block>)#yellow()  ※26.2 は YELLOW_TERRACOTTA が無い
- ✓ net.minecraft.Util#backgroundExecutor()（TracingExecutor implements Executor）
- ✓ core.registries.BuiltInRegistries#CHUNK_GENERATOR、core.Registry#register(Registry,Identifier,T)
- ✓ resources.Identifier#fromNamespaceAndPath、ResourceKey#create / identifier()、core.registries.Registries#DIMENSION
- ✓ BlockState#getBlock、BlockPos、core.BlockPos コンストラクタ(int,int,int)

## スポーン・コマンド
- ✓ server.level.ServerLevel#getChunkSource().getGenerator()、setRespawnData、getGameTime（LevelAccessor）
- ✓ world.level.storage.LevelData$RespawnData#of(ResourceKey<Level>, BlockPos, float, float)
- ✓ Level#OVERWORLD、MinecraftServer#overworld() / getLevel(ResourceKey)
- ✓ fabric: ServerLifecycleEvents#SERVER_STARTED（ServerStarted#onServerStarted）
- ✓ fabric: command.v2.CommandRegistrationCallback#EVENT（register(dispatcher, CommandBuildContext, CommandSelection)）
- ✓ commands.Commands#literal / hasPermission(PermissionCheck) / LEVEL_GAMEMASTERS、CommandSourceStack#getPlayer / getServer / sendSuccess(Supplier,boolean) / sendFailure
- ✓ ServerPlayer#teleportTo(ServerLevel,double,double,double,Set<Relative>,float,float,boolean)、Entity#getYRot/getXRot
- ✓ network.chat.Component#literal

## テスト
- ✓ fabric gametest.v1.GameTest（annotation）、net.minecraft.gametest.framework.GameTestHelper#succeed
- ✓ fabric client.gametest.v1.FabricClientGameTest#runTest(ClientGameTestContext)
- ✓ ClientGameTestContext: worldBuilder, takeScreenshot(String), waitTicks, runOnClient
- ✓ TestWorldBuilder#adjustSettings(Consumer<WorldCreationUiState>)、create() → TestSingleplayerContext（getConnection / getServer）
- ✓ TestServerContext#runCommand、TestServerConnection#waitForChunksDownload / waitForChunksRender
- ✓ WorldCreationUiState#getNormalPresetList / setWorldType、WorldTypeEntry#preset、Holder#unwrapKey
- ✓ Minecraft#options.languageCode、getLanguageManager().setSelected、reloadResourcePacks()

## W8（遠景の合成）で追加
- 追加した Minecraft API は無し。EverestData は JDK のみ（java.nio.ByteBuffer / ByteOrder、java.util.zip.GZIPInputStream）と gson（JsonObject#has / get / getAsInt。MC 同梱で dump 対象外、既存の bounds() が使っていたもの）。
- ChunkGenerator は既存の ChunkAccess / BARRIER のまま（壁の範囲を EverestData#wallBounds に変えただけ）。
- gametest: 既存と同じ GameTest / GameTestHelper#succeed のみ。

## 確認できなかったもの（要ビルドで確認）
- データ json のフィールド名（dimension_type / biome の 26.2 形式）。apidump に json の実例が無いため minecraft.wiki の Dimension_type の記述と 1.21 系の形式から書いた。
- BlockState#is(Block) は dump に見つからなかったので使わず getBlock() で比較。
- gson（com.google.gson）は MC 同梱ライブラリで dump の対象外。
