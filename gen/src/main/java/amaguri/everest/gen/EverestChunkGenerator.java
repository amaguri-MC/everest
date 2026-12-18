package amaguri.everest.gen;

import amaguri.everest.feat.EverestFeatures;
import com.google.gson.JsonObject;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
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
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** 実寸エベレストの ChunkGenerator。地表 y までを分類ごとのブロックで埋める。洞窟・鉱石・構造物・mob なし。 */
public class EverestChunkGenerator extends ChunkGenerator {
	public static final MapCodec<EverestChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
		BiomeSource.CODEC.fieldOf("biome_source").forGetter(g -> g.biomeSource)
	).apply(i, EverestChunkGenerator::new));

	public static final int MIN_Y = -2032;
	public static final int HEIGHT = 4064;
	public static final int MAX_Y = MIN_Y + HEIGHT - 1;

	public EverestChunkGenerator(BiomeSource biomeSource) {
		super(biomeSource);
	}

	@Override
	protected MapCodec<? extends ChunkGenerator> codec() {
		return CODEC;
	}

	public static BlockState state(EverestColumn.Mat m) {
		return switch (m) {
			case STONE -> Blocks.STONE.defaultBlockState();
			case ANDESITE -> Blocks.ANDESITE.defaultBlockState();
			case TUFF -> Blocks.TUFF.defaultBlockState();
			case SNOW_BLOCK -> Blocks.SNOW_BLOCK.defaultBlockState();
			case PACKED_ICE -> Blocks.PACKED_ICE.defaultBlockState();
			case BLUE_ICE -> Blocks.BLUE_ICE.defaultBlockState();
			case GRAVEL -> Blocks.GRAVEL.defaultBlockState();
			case COBBLESTONE -> Blocks.COBBLESTONE.defaultBlockState();
			case YELLOW_TERRACOTTA -> Blocks.DYED_TERRACOTTA.yellow().defaultBlockState();
			case SANDSTONE -> Blocks.SANDSTONE.defaultBlockState();
			case BARRIER -> Blocks.BARRIER.defaultBlockState();
		};
	}

	/** meta.json のデータ範囲 {xMin,xMax,zMin,zMax}。無ければ null。 */
	static int[] bounds(EverestData d) {
		JsonObject m = d.meta();
		if (!m.has("x_min") || !m.has("x_max") || !m.has("z_min") || !m.has("z_max")) return null;
		return new int[] {m.get("x_min").getAsInt(), m.get("x_max").getAsInt(), m.get("z_min").getAsInt(), m.get("z_max").getAsInt()};
	}

	/** (x,z) の周り8近傍の最低地表（データのある列のみ。無ければ MAX_VALUE）。 */
	static int minNeighbor(EverestData d, int x, int z) {
		int min = Integer.MAX_VALUE;
		for (int dz = -1; dz <= 1; dz++) {
			for (int dx = -1; dx <= 1; dx++) {
				if (dx == 0 && dz == 0) continue;
				int s = d.surfaceY(x + dx, z + dz);
				if (s != EverestData.NO_Y && s < min) min = s;
			}
		}
		return min;
	}

	@Override
	public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState randomState, StructureManager structureManager, ChunkAccess chunk) {
		return CompletableFuture.supplyAsync(() -> {
			fill(chunk);
			Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.WORLD_SURFACE_WG, Heightmap.Types.OCEAN_FLOOR_WG));
			EverestFeatures.placeInChunk(chunk);
			return chunk;
		}, Util.backgroundExecutor());
	}

	private static void fill(ChunkAccess chunk) {
		EverestData d = EverestData.get();
		int[] b = bounds(d);
		ChunkPos cp = chunk.getPos();
		int x0 = cp.getMinBlockX();
		int z0 = cp.getMinBlockZ();
		int minY = chunk.getMinY();
		int maxY = minY + chunk.getHeight() - 1;
		BlockState[] cache = new BlockState[EverestColumn.Mat.values().length];
		for (int lz = 0; lz < 16; lz++) {
			for (int lx = 0; lx < 16; lx++) {
				int x = x0 + lx;
				int z = z0 + lz;
				if (b != null && EverestColumn.isWall(x, z, b[0], b[1], b[2], b[3])) {
					for (int y = minY; y <= maxY; y++) set(chunk, lx, y, lz, cache, EverestColumn.Mat.BARRIER);
					continue;
				}
				int surface = d.surfaceY(x, z);
				if (surface == EverestData.NO_Y) continue;
				int cls = d.cls(x, z);
				int bottom = EverestColumn.bottomY(surface, minNeighbor(d, x, z), minY);
				int top = Math.min(surface, maxY);
				for (int y = bottom; y <= top; y++) {
					set(chunk, lx, y, lz, cache, EverestColumn.blockAt(surface, cls, bottom, x, y, z));
				}
			}
		}
	}

	private static void set(ChunkAccess chunk, int lx, int y, int lz, BlockState[] cache, EverestColumn.Mat m) {
		if (m == null) return;
		BlockState s = cache[m.ordinal()];
		if (s == null) {
			s = state(m);
			cache[m.ordinal()] = s;
		}
		LevelChunkSection sec = chunk.getSection(chunk.getSectionIndex(y));
		sec.setBlockState(lx, y & 15, lz, s, false);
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
		return HEIGHT;
	}

	@Override
	public int getSeaLevel() {
		return MIN_Y;
	}

	@Override
	public int getMinY() {
		return MIN_Y;
	}

	@Override
	public int getSpawnHeight(LevelHeightAccessor level) {
		int s = EverestData.get().surfaceY(0, 0);
		return s == EverestData.NO_Y ? level.getMinY() : s + 1;
	}

	@Override
	public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState randomState) {
		int s = EverestData.get().surfaceY(x, z);
		return s == EverestData.NO_Y ? level.getMinY() : s + 1;
	}

	@Override
	public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState randomState) {
		EverestData d = EverestData.get();
		int minY = level.getMinY();
		BlockState[] col = new BlockState[level.getHeight()];
		BlockState air = Blocks.AIR.defaultBlockState();
		int surface = d.surfaceY(x, z);
		int cls = d.cls(x, z);
		int bottom = surface == EverestData.NO_Y ? 0 : EverestColumn.bottomY(surface, minNeighbor(d, x, z), minY);
		for (int i = 0; i < col.length; i++) {
			EverestColumn.Mat m = EverestColumn.blockAt(surface, cls, bottom, x, minY + i, z);
			col[i] = m == null ? air : state(m);
		}
		return new NoiseColumn(minY, col);
	}

	@Override
	public void addDebugScreenInfo(List<String> info, RandomState randomState, BlockPos pos) {
		int s = EverestData.get().surfaceY(pos.getX(), pos.getZ());
		info.add("Everest surfaceY: " + (s == EverestData.NO_Y ? "-" : String.valueOf(s)));
	}
}
