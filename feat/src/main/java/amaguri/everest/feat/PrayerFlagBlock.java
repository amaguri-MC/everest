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
import net.minecraft.world.phys.shapes.VoxelShape;

/** 祈祷旗（タルチョ）の小さな旗つきロープ。軸（x か z）に沿って並べて張る。当たり判定なし。 */
public class PrayerFlagBlock extends Block {
	public static final MapCodec<PrayerFlagBlock> CODEC = simpleCodec(PrayerFlagBlock::new);

	public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
	public static final EnumProperty<FlagColor> COLOR = EnumProperty.create("color", FlagColor.class);

	private static final VoxelShape SHAPE_X = Block.box(0.0, 6.0, 7.0, 16.0, 15.0, 9.0);
	private static final VoxelShape SHAPE_Z = Block.box(7.0, 6.0, 0.0, 9.0, 15.0, 16.0);

	public PrayerFlagBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	protected MapCodec<? extends PrayerFlagBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(AXIS, COLOR);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(AXIS) == Direction.Axis.X ? SHAPE_X : SHAPE_Z;
	}
}
