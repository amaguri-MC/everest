package amaguri.everest.tent;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * テントの生地のブロック（黄色い側面 {@link TentWallBlock}・オレンジの屋根 {@link TentRoofBlock} の共通部分）。
 * FACING は部品の向き（モデルを y 回転する量。東=0°）。当たり判定は 1 マスの箱のまま、見た目だけドーム（noOcclusion）。
 * 持ち主以外は壊せない作り（サバイバルでは壊れない）。
 */
public class TentPartBlock extends Block {
	public static final MapCodec<TentPartBlock> CODEC = simpleCodec(TentPartBlock::new);
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

	public TentPartBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	protected MapCodec<? extends TentPartBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	/** TentShape の向き番号（0=東 1=南 2=西 3=北）→ Direction。 */
	public static Direction facing(int f) {
		return switch (f & 3) {
			case 0 -> Direction.EAST;
			case 1 -> Direction.SOUTH;
			case 2 -> Direction.WEST;
			default -> Direction.NORTH;
		};
	}
}
