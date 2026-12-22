package amaguri.greatwall.plants;

import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FlowerBedBlock;
import net.minecraft.world.level.block.LeafLitterBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SegmentableBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** PlantPlan の結果を BlockState にして置く。自分のチャンクしか読み書きしない。 */
public final class Plants {
	private Plants() {}

	private record Put(int x, int y, int z, PlantPlan.Mat mat, int data) {}

	public static void placeInChunk(ChunkAccess chunk) {
		ChunkPos pos = chunk.getPos();
		int x0 = pos.getMinBlockX(), z0 = pos.getMinBlockZ();
		List<Put> puts = new ArrayList<>();
		PlantPlan.plan(x0, z0, x0 + 15, z0 + 15, (x, y, z, m, d) -> puts.add(new Put(x, y, z, m, d)));
		// 下から置く（二段草の下半分を先に）
		puts.sort(Comparator.comparingInt(Put::y));
		for (Put p : puts) {
			BlockState at = get(chunk, p.x, p.y, p.z);
			if (at == null || !at.isAir()) continue;
			if (p.mat.ground() && !supported(chunk, p)) continue;
			set(chunk, p.x, p.y, p.z, state(p.mat, p.data));
		}
	}

	private static boolean supported(ChunkAccess chunk, Put p) {
		BlockState below = get(chunk, p.x, p.y - 1, p.z);
		if (below == null) return false;
		if (p.mat.tall() && p.data == 1) return below.is(state(p.mat, 0).getBlock());
		if (p.mat.tall()) {
			BlockState above = get(chunk, p.x, p.y + 1, p.z);
			if (above == null || !above.isAir()) return false;
		}
		return switch (p.mat) {
			case SHORT_DRY_GRASS, TALL_DRY_GRASS, DEAD_BUSH -> below.is(BlockTags.SUPPORTS_DRY_VEGETATION);
			case LEAF_LITTER -> below.isSolidRender();
			default -> below.is(BlockTags.SUPPORTS_VEGETATION);
		};
	}

	private static BlockState get(ChunkAccess chunk, int x, int y, int z) {
		int i = chunk.getSectionIndex(y);
		if (i < 0 || i >= chunk.getSections().length) return null;
		return chunk.getSection(i).getBlockState(x & 15, y & 15, z & 15);
	}

	private static void set(ChunkAccess chunk, int x, int y, int z, BlockState s) {
		LevelChunkSection sec = chunk.getSection(chunk.getSectionIndex(y));
		sec.setBlockState(x & 15, y & 15, z & 15, s, false);
	}

	private static BlockState log(Block b, int axis) {
		return b.defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis == 1 ? Direction.Axis.X : axis == 2 ? Direction.Axis.Z : Direction.Axis.Y);
	}

	private static BlockState leaves(Block b) {
		return b.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
	}

	private static BlockState tall(Block b, int upper) {
		return b.defaultBlockState().setValue(DoublePlantBlock.HALF, upper == 1 ? DoubleBlockHalf.UPPER : DoubleBlockHalf.LOWER);
	}

	private static BlockState state(PlantPlan.Mat m, int data) {
		Direction dir = Direction.from2DDataValue(data & 3);
		int amount = 1 + (data >> 2);
		return switch (m) {
			case OAK_LOG -> log(Blocks.OAK_LOG, data);
			case BIRCH_LOG -> log(Blocks.BIRCH_LOG, data);
			case PINE_LOG -> log(Blocks.SPRUCE_LOG, data);
			case DEAD_LOG -> log(Blocks.ACACIA_WOOD, data);
			case OAK_LEAVES -> leaves(Blocks.OAK_LEAVES);
			case BIRCH_LEAVES -> leaves(Blocks.BIRCH_LEAVES);
			case DARK_LEAVES -> leaves(Blocks.DARK_OAK_LEAVES);
			case PINE_LEAVES -> leaves(Blocks.SPRUCE_LEAVES);
			case AZALEA_LEAVES -> leaves(Blocks.AZALEA_LEAVES);
			case FLOWER_LEAVES -> leaves(Blocks.FLOWERING_AZALEA_LEAVES);
			case DRY_ROOTS -> Blocks.MANGROVE_ROOTS.defaultBlockState();
			case SHORT_GRASS -> Blocks.SHORT_GRASS.defaultBlockState();
			case TALL_GRASS -> tall(Blocks.TALL_GRASS, data);
			case FERN -> Blocks.FERN.defaultBlockState();
			case LARGE_FERN -> tall(Blocks.LARGE_FERN, data);
			case BUSH -> Blocks.BUSH.defaultBlockState();
			case FIREFLY_BUSH -> Blocks.FIREFLY_BUSH.defaultBlockState();
			case SHORT_DRY_GRASS -> Blocks.SHORT_DRY_GRASS.defaultBlockState();
			case TALL_DRY_GRASS -> Blocks.TALL_DRY_GRASS.defaultBlockState();
			case DEAD_BUSH -> Blocks.DEAD_BUSH.defaultBlockState();
			case DANDELION -> Blocks.DANDELION.defaultBlockState();
			case POPPY -> Blocks.POPPY.defaultBlockState();
			case OXEYE -> Blocks.OXEYE_DAISY.defaultBlockState();
			case CORNFLOWER -> Blocks.CORNFLOWER.defaultBlockState();
			case AZURE_BLUET -> Blocks.AZURE_BLUET.defaultBlockState();
			case ALLIUM -> Blocks.ALLIUM.defaultBlockState();
			case WILDFLOWERS -> Blocks.WILDFLOWERS.defaultBlockState()
					.setValue(FlowerBedBlock.FACING, dir).setValue(FlowerBedBlock.AMOUNT, amount);
			case LEAF_LITTER -> Blocks.LEAF_LITTER.defaultBlockState()
					.setValue(LeafLitterBlock.FACING, dir).setValue(SegmentableBlock.AMOUNT, amount);
		};
	}
}
