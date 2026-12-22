package amaguri.greatwall.wall;

import amaguri.greatwall.wall.Blk.Form;
import amaguri.greatwall.wall.Blk.Mat;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.ChunkAccess;

/** WallPlan の結果を BlockState にしてチャンクに書く。 */
public final class WallBuilder {
	private WallBuilder() {}

	private static final Direction[] DIR = {Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH};

	/** 全部の指定 → BlockState（最初に作り、以後読むだけ）。 */
	private static final class States {
		static final BlockState[] ALL = new BlockState[Mat.values().length << 8];

		static {
			for (Mat m : Mat.values()) {
				ALL[Blk.full(m)] = full(m).defaultBlockState();
				if (slab(m) != null) {
					BlockState s = slab(m).defaultBlockState();
					ALL[Blk.of(m, Form.SLAB_BOTTOM, 0)] = s.setValue(SlabBlock.TYPE, SlabType.BOTTOM);
					ALL[Blk.of(m, Form.SLAB_TOP, 0)] = s.setValue(SlabBlock.TYPE, SlabType.TOP);
				}
				if (stairs(m) != null) {
					for (int d = 0; d < 4; d++) {
						BlockState s = stairs(m).defaultBlockState().setValue(StairBlock.FACING, DIR[d]);
						ALL[Blk.of(m, Form.STAIR, d)] = s.setValue(StairBlock.HALF, Half.BOTTOM);
						ALL[Blk.of(m, Form.STAIR_TOP, d)] = s.setValue(StairBlock.HALF, Half.TOP);
					}
				}
			}
			for (int d = 0; d < 4; d++) ALL[Blk.of(Mat.LADDER, Form.LADDER, d)] = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, DIR[d]);
			for (int r = 0; r < 16; r++) ALL[Blk.of(Mat.SIGN, Form.SIGN, r)] = Blocks.SPRUCE_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, r);
		}
	}

	/** Blk の指定を BlockState に。 */
	public static BlockState state(int b) {
		return States.ALL[b];
	}

	/** 地面と水の後に呼ぶ。このチャンクの範囲だけに書く。 */
	public static void placeInChunk(ChunkAccess chunk) {
		ChunkPos cp = chunk.getPos();
		int min = chunk.getMinY(), max = min + chunk.getHeight() - 1;
		WallPlan.get().chunk(cp.getMinBlockX() >> 4, cp.getMinBlockZ() >> 4, (x, y, z, b) -> {
			if (y >= min && y <= max) chunk.getSection(chunk.getSectionIndex(y)).setBlockState(x & 15, y & 15, z & 15, States.ALL[b], false);
		});
	}

	private static Block full(Mat m) {
		return switch (m) {
			case AIR -> Blocks.AIR;
			case STONE_BRICKS -> Blocks.STONE_BRICKS;
			case CRACKED_STONE_BRICKS -> Blocks.CRACKED_STONE_BRICKS;
			case MOSSY_STONE_BRICKS -> Blocks.MOSSY_STONE_BRICKS;
			case POLISHED_ANDESITE -> Blocks.POLISHED_ANDESITE;
			case ANDESITE -> Blocks.ANDESITE;
			case COBBLESTONE -> Blocks.COBBLESTONE;
			case MOSSY_COBBLESTONE -> Blocks.MOSSY_COBBLESTONE;
			case DEEPSLATE_TILES -> Blocks.DEEPSLATE_TILES;
			case MUD_BRICKS -> Blocks.MUD_BRICKS;
			case PACKED_MUD -> Blocks.PACKED_MUD;
			case SANDSTONE -> Blocks.SANDSTONE;
			case SMOOTH_SANDSTONE -> Blocks.SMOOTH_SANDSTONE;
			case RED_TERRACOTTA -> Blocks.DYED_TERRACOTTA.red();
			case GREEN_TERRACOTTA -> Blocks.DYED_TERRACOTTA.green();
			case DARK_OAK_PLANKS -> Blocks.DARK_OAK_PLANKS;
			case SPRUCE_PLANKS -> Blocks.SPRUCE_PLANKS;
			case GRASS_BLOCK -> Blocks.GRASS_BLOCK;
			case COARSE_DIRT -> Blocks.COARSE_DIRT;
			case SHORT_GRASS -> Blocks.SHORT_GRASS;
			case BUSH -> Blocks.BUSH;
			case SHORT_DRY_GRASS -> Blocks.SHORT_DRY_GRASS;
			case LADDER -> Blocks.LADDER;
			case SIGN -> Blocks.SPRUCE_SIGN;
		};
	}

	private static Block slab(Mat m) {
		return switch (m) {
			case STONE_BRICKS -> Blocks.STONE_BRICK_SLAB;
			case MOSSY_STONE_BRICKS -> Blocks.MOSSY_STONE_BRICK_SLAB;
			case POLISHED_ANDESITE -> Blocks.POLISHED_ANDESITE_SLAB;
			case ANDESITE -> Blocks.ANDESITE_SLAB;
			case COBBLESTONE -> Blocks.COBBLESTONE_SLAB;
			case MOSSY_COBBLESTONE -> Blocks.MOSSY_COBBLESTONE_SLAB;
			case DEEPSLATE_TILES -> Blocks.DEEPSLATE_TILE_SLAB;
			case MUD_BRICKS -> Blocks.MUD_BRICK_SLAB;
			case SANDSTONE -> Blocks.SANDSTONE_SLAB;
			case SMOOTH_SANDSTONE -> Blocks.SMOOTH_SANDSTONE_SLAB;
			default -> null;
		};
	}

	private static Block stairs(Mat m) {
		return switch (m) {
			case STONE_BRICKS -> Blocks.STONE_BRICK_STAIRS;
			case MOSSY_STONE_BRICKS -> Blocks.MOSSY_STONE_BRICK_STAIRS;
			case POLISHED_ANDESITE -> Blocks.POLISHED_ANDESITE_STAIRS;
			case ANDESITE -> Blocks.ANDESITE_STAIRS;
			case COBBLESTONE -> Blocks.COBBLESTONE_STAIRS;
			case MOSSY_COBBLESTONE -> Blocks.MOSSY_COBBLESTONE_STAIRS;
			case DEEPSLATE_TILES -> Blocks.DEEPSLATE_TILE_STAIRS;
			case MUD_BRICKS -> Blocks.MUD_BRICK_STAIRS;
			case SANDSTONE -> Blocks.SANDSTONE_STAIRS;
			case SMOOTH_SANDSTONE -> Blocks.SMOOTH_SANDSTONE_STAIRS;
			default -> null;
		};
	}
}
