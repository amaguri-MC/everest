package amaguri.everest.feat;

import com.mojang.serialization.MapCodec;
import java.util.Map;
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
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 壁に沿って縦に張った固定ロープ。climbable タグに入れて、つかんで登れる（当たり判定なし）。
 * FACING は、ロープから見て壁から離れる向き（バニラのはしごと同じ）。ロープは壁側の面に寄る。
 */
public class FixedRopeClimbBlock extends Block {
	public static final MapCodec<FixedRopeClimbBlock> CODEC = simpleCodec(FixedRopeClimbBlock::new);
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

	private static final Map<Direction, VoxelShape> SHAPES = Map.of(
		Direction.SOUTH, Block.box(7.0, 0.0, 0.0, 9.0, 16.0, 2.0),
		Direction.NORTH, Block.box(7.0, 0.0, 14.0, 9.0, 16.0, 16.0),
		Direction.EAST, Block.box(0.0, 0.0, 7.0, 2.0, 16.0, 9.0),
		Direction.WEST, Block.box(14.0, 0.0, 7.0, 16.0, 16.0, 9.0));

	public FixedRopeClimbBlock(BlockBehaviour.Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected MapCodec<? extends FixedRopeClimbBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPES.get(state.getValue(FACING));
	}
}
