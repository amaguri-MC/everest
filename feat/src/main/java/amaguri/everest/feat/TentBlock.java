package amaguri.everest.feat;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * テントの部品。色は 3 つのブロック（tent_yellow / tent_orange / tent_red）で分け、形は同じクラスを使う。
 * SLOPE は facing 側へ向かって 45 度に立ち上がる三角屋根の半分、RIDGE は 3 張り幅の真ん中。
 */
public class TentBlock extends Block {
	public static final MapCodec<TentBlock> CODEC = simpleCodec(TentBlock::new);

	public static final EnumProperty<TentKind> KIND = EnumProperty.create("kind", TentKind.class);
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	public static final EnumProperty<DoorSide> DOOR = EnumProperty.create("door", DoorSide.class);

	private static final VoxelShape RIDGE_SHAPE = Block.box(0.0, 0.0, 0.0, 16.0, 16.0, 16.0);
	private static final VoxelShape SLOPE_EAST = slope(Direction.EAST);
	private static final VoxelShape SLOPE_SOUTH = slope(Direction.SOUTH);
	private static final VoxelShape SLOPE_WEST = slope(Direction.WEST);
	private static final VoxelShape SLOPE_NORTH = slope(Direction.NORTH);

	public TentBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	/** 4px ずつ 4 段の階段（歩いて乗り越えられる）。 */
	private static VoxelShape slope(Direction up) {
		VoxelShape shape = Shapes.empty();
		for (int i = 0; i < 4; i++) {
			double a = 4.0 * i;
			double b = a + 4.0;
			double h = 4.0 * (i + 1);
			VoxelShape step = switch (up) {
				case EAST -> Block.box(a, 0.0, 0.0, b, h, 16.0);
				case WEST -> Block.box(16.0 - b, 0.0, 0.0, 16.0 - a, h, 16.0);
				case SOUTH -> Block.box(0.0, 0.0, a, 16.0, h, b);
				default -> Block.box(0.0, 0.0, 16.0 - b, 16.0, h, 16.0 - a);
			};
			shape = Shapes.or(shape, step);
		}
		return shape;
	}

	@Override
	protected MapCodec<? extends TentBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(KIND, FACING, DOOR);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		if (state.getValue(KIND) == TentKind.RIDGE) {
			return RIDGE_SHAPE;
		}
		return switch (state.getValue(FACING)) {
			case EAST -> SLOPE_EAST;
			case SOUTH -> SLOPE_SOUTH;
			case WEST -> SLOPE_WEST;
			default -> SLOPE_NORTH;
		};
	}
}
