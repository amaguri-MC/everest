package amaguri.greatwall.gen;

import amaguri.greatwall.core.GwData;
import amaguri.greatwall.plants.Plants;
import amaguri.greatwall.wall.WallBuilder;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** 地面と水 → 長城 → 植物 の順に作る。洞窟・鉱石・構造物なし。 */
public class GwChunkGenerator extends ChunkGenerator {
	public static final MapCodec<GwChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			BiomeSource.CODEC.fieldOf("biome_source").forGetter(g -> g.biomeSource)
	).apply(i, GwChunkGenerator::new));

	public GwChunkGenerator(BiomeSource biomeSource) {
		super(biomeSource);
	}

	@Override
	protected MapCodec<? extends ChunkGenerator> codec() {
		return CODEC;
	}

	public static BlockState state(GwColumn.Mat m) {
		return switch (m) {
			case STONE -> Blocks.STONE.defaultBlockState();
			case ANDESITE -> Blocks.ANDESITE.defaultBlockState();
			case TUFF -> Blocks.TUFF.defaultBlockState();
			case GRASS_BLOCK -> Blocks.GRASS_BLOCK.defaultBlockState();
			case DIRT -> Blocks.DIRT.defaultBlockState();
			case COARSE_DIRT -> Blocks.COARSE_DIRT.defaultBlockState();
			case PACKED_MUD -> Blocks.PACKED_MUD.defaultBlockState();
			case YELLOW_TERRACOTTA -> Blocks.DYED_TERRACOTTA.yellow().defaultBlockState();
			case WHITE_TERRACOTTA -> Blocks.DYED_TERRACOTTA.white().defaultBlockState();
			case TERRACOTTA -> Blocks.TERRACOTTA.defaultBlockState();
			case SAND -> Blocks.SAND.defaultBlockState();
			case SANDSTONE -> Blocks.SANDSTONE.defaultBlockState();
			case GRAVEL -> Blocks.GRAVEL.defaultBlockState();
			case WATER -> Blocks.WATER.defaultBlockState();
		};
	}

	@Override
	public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState randomState, StructureManager structureManager, ChunkAccess chunk) {
		return CompletableFuture.supplyAsync(() -> {
			fill(chunk);
			WallBuilder.placeInChunk(chunk);
			Plants.placeInChunk(chunk);
			Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.WORLD_SURFACE_WG, Heightmap.Types.OCEAN_FLOOR_WG));
			return chunk;
		}, Util.backgroundExecutor());
	}

	private static void fill(ChunkAccess chunk) {
		GwData.Grid g = GwData.grid();
		ChunkPos cp = chunk.getPos();
		int x0 = cp.getMinBlockX(), z0 = cp.getMinBlockZ();
		int minY = chunk.getMinY(), maxY = minY + chunk.getHeight() - 1;
		// 周り1列を含む地表（近傍の最低を何度も計算しないため）
		int[] s = new int[18 * 18];
		for (int j = 0; j < 18; j++) {
			for (int i = 0; i < 18; i++) s[j * 18 + i] = g.surfaceY(x0 + i - 1, z0 + j - 1);
		}
		GwColumn.Mat[] mats = GwColumn.Mat.values();
		BlockState[] states = new BlockState[mats.length];
		for (GwColumn.Mat m : mats) states[m.ordinal()] = state(m);
		BlockState barrier = Blocks.BARRIER.defaultBlockState();
		for (int lz = 0; lz < 16; lz++) {
			for (int lx = 0; lx < 16; lx++) {
				int x = x0 + lx, z = z0 + lz;
				if (!g.inside(x, z)) continue;
				if (g.border(x, z)) {
					for (int y = minY; y <= maxY; y++) set(chunk, lx, y, lz, barrier);
					continue;
				}
				int k = (lz + 1) * 18 + lx + 1;
				int min = Math.min(Math.min(Math.min(s[k - 19], s[k - 18]), Math.min(s[k - 17], s[k - 1])),
						Math.min(Math.min(s[k + 1], s[k + 17]), Math.min(s[k + 18], s[k + 19])));
				GwColumn.Column c = GwColumn.column(g, x, z, s[k], min);
				int top = Math.min(maxY, c.top());
				for (int y = Math.max(minY, c.bottom()); y <= top; y++) {
					GwColumn.Mat m = GwColumn.blockAt(c, x, y, z);
					if (m != null) set(chunk, lx, y, lz, states[m.ordinal()]);
				}
			}
		}
	}

	private static void set(ChunkAccess chunk, int lx, int y, int lz, BlockState s) {
		chunk.getSection(chunk.getSectionIndex(y)).setBlockState(lx, y & 15, lz, s, false);
	}

	@Override
	public void applyCarvers(WorldGenRegion region, long seed, RandomState randomState, BiomeManager biomeManager, StructureManager structureManager, ChunkAccess chunk) {
	}

	@Override
	public void buildSurface(WorldGenRegion region, StructureManager structureManager, RandomState randomState, ChunkAccess chunk) {
	}

	@Override
	public void spawnOriginalMobs(WorldGenRegion region) {
	}

	@Override
	public int getGenDepth() {
		return GwData.HEIGHT;
	}

	@Override
	public int getSeaLevel() {
		return 2031; // 高さによる寒さ(雪・凍結)が起きないように。水は自前で置く
	}

	@Override
	public int getMinY() {
		return GwData.MIN_Y;
	}

	@Override
	public int getSpawnHeight(LevelHeightAccessor level) {
		return (int) Math.ceil(amaguri.greatwall.wall.WallPlan.get().deck(GwGen.SPAWN_S));
	}

	/** 地形だけの高さ（長城と植物は含まない）。 */
	@Override
	public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState randomState) {
		GwData.Grid g = GwData.grid();
		if (!g.inside(x, z)) return level.getMinY();
		if (g.border(x, z)) return level.getMinY() + level.getHeight();
		boolean floor = type == Heightmap.Types.OCEAN_FLOOR || type == Heightmap.Types.OCEAN_FLOOR_WG;
		return (floor ? g.surfaceY(x, z) : Math.max(g.surfaceY(x, z), g.waterY(x, z))) + 1;
	}

	@Override
	public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState randomState) {
		GwData.Grid g = GwData.grid();
		int minY = level.getMinY();
		BlockState[] col = new BlockState[level.getHeight()];
		BlockState air = Blocks.AIR.defaultBlockState();
		BlockState barrier = Blocks.BARRIER.defaultBlockState();
		boolean inside = g.inside(x, z), border = g.border(x, z);
		GwColumn.Column c = inside && !border ? GwColumn.column(g, x, z) : null;
		for (int i = 0; i < col.length; i++) {
			GwColumn.Mat m = c == null ? null : GwColumn.blockAt(c, x, minY + i, z);
			col[i] = border ? barrier : m == null ? air : state(m);
		}
		return new NoiseColumn(minY, col);
	}

	@Override
	public void addDebugScreenInfo(List<String> info, RandomState randomState, BlockPos pos) {
		info.add("GreatWall surfaceY: " + GwData.grid().surfaceY(pos.getX(), pos.getZ()));
	}
}
