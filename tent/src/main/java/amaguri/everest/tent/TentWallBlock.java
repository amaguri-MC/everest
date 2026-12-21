package amaguri.everest.tent;

import com.mojang.serialization.MapCodec;
import java.util.Locale;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/** 側面（黄色）。PIECE は TentShape.Part のうち WALL のもの。 */
public class TentWallBlock extends TentPartBlock {
	public static final MapCodec<TentWallBlock> CODEC = simpleCodec(TentWallBlock::new);

	public enum Piece implements StringRepresentable {
		SIDE, SIDE_DOOR_A, SIDE_DOOR_B, SIDE_UPPER, SIDE_UPPER_DOOR_A, SIDE_UPPER_DOOR_B, CORNER, CORNER_UPPER, SKIRT, SKIRT_CORNER;

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	public static final EnumProperty<Piece> PIECE = EnumProperty.create("piece", Piece.class);

	public TentWallBlock(BlockBehaviour.Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.EAST).setValue(PIECE, Piece.SIDE));
	}

	@Override
	protected MapCodec<? extends TentWallBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(PIECE);
	}
}
