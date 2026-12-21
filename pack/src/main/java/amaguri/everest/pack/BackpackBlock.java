package amaguri.everest.pack;

import com.mojang.serialization.MapCodec;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 地面に下ろしたリュック。FACING はリュックの外側（背中側の面）が向く方向。COLOR は 16 色。
 * 当たり判定なし（上に立っても引っかからない）、壊せない。開く・背負い直すは UseBlockCallback（PackEvents）が処理する。
 */
public class BackpackBlock extends Block implements EntityBlock {
	public static final MapCodec<BackpackBlock> CODEC = simpleCodec(BackpackBlock::new);
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	public static final EnumProperty<DyeColor> COLOR = EnumProperty.create("color", DyeColor.class);

	// モデルの外形（北向き）: x 3..13, y 0..13, z 5..10 を向きに合わせて回したもの
	private static final Map<Direction, VoxelShape> SHAPES = Map.of(
		Direction.NORTH, Block.box(3.0, 0.0, 5.0, 13.0, 13.0, 10.0),
		Direction.EAST, Block.box(6.0, 0.0, 3.0, 11.0, 13.0, 13.0),
		Direction.SOUTH, Block.box(3.0, 0.0, 6.0, 13.0, 13.0, 11.0),
		Direction.WEST, Block.box(5.0, 0.0, 3.0, 10.0, 13.0, 13.0));

	public BackpackBlock(BlockBehaviour.Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(COLOR, DyeColor.RED));
	}

	@Override
	protected MapCodec<? extends BackpackBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, COLOR);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPES.get(state.getValue(FACING));
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new BackpackBlockEntity(pos, state);
	}
}
