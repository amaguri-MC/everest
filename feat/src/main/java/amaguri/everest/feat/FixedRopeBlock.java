package amaguri.everest.feat;

import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 地面を這う固定ロープ。8 方向（n,ne,e,se,s,sw,w,nw）それぞれが none/flat/up。
 * 当たり判定なし。隣の点が 1 段高い方向は up にして、段差の壁面に沿う縦の短い部品を出す。
 */
public class FixedRopeBlock extends Block {
	public static final MapCodec<FixedRopeBlock> CODEC = simpleCodec(FixedRopeBlock::new);

	public static final EnumProperty<RopeConn> N = EnumProperty.create("n", RopeConn.class);
	public static final EnumProperty<RopeConn> NE = EnumProperty.create("ne", RopeConn.class);
	public static final EnumProperty<RopeConn> E = EnumProperty.create("e", RopeConn.class);
	public static final EnumProperty<RopeConn> SE = EnumProperty.create("se", RopeConn.class);
	public static final EnumProperty<RopeConn> S = EnumProperty.create("s", RopeConn.class);
	public static final EnumProperty<RopeConn> SW = EnumProperty.create("sw", RopeConn.class);
	public static final EnumProperty<RopeConn> W = EnumProperty.create("w", RopeConn.class);
	public static final EnumProperty<RopeConn> NW = EnumProperty.create("nw", RopeConn.class);
	/** 添字は FeaturePlan.DIR_NAMES と同じ（n, ne, e, se, s, sw, w, nw）。 */
	public static final List<EnumProperty<RopeConn>> DIRS = List.of(N, NE, E, SE, S, SW, W, NW);

	private static final VoxelShape SHAPE = Block.box(0.0, 0.0, 0.0, 16.0, 2.0, 16.0);

	public FixedRopeBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	protected MapCodec<? extends FixedRopeBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(N, NE, E, SE, S, SW, W, NW);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}
}
