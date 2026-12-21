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

/** 屋根（オレンジのフライ）。PIECE は TentShape.Part のうち ROOF のもの。 */
public class TentRoofBlock extends TentPartBlock {
	public static final MapCodec<TentRoofBlock> CODEC = simpleCodec(TentRoofBlock::new);

	public enum Piece implements StringRepresentable {
		TOP, TOP_EDGE, TOP_DOOR, TOP_CORNER;

		@Override
		public String getSerializedName() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	public static final EnumProperty<Piece> PIECE = EnumProperty.create("piece", Piece.class);

	public TentRoofBlock(BlockBehaviour.Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.EAST).setValue(PIECE, Piece.TOP));
	}

	@Override
	protected MapCodec<? extends TentRoofBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(PIECE);
	}
}
