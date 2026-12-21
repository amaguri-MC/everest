package amaguri.everest.body;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * ガスバーナー。地面に置く小さなコンロ。LIT=調理中（コッヘルが乗って炎が出る）。
 * 右クリックの処理は {@link Soup}（UseBlockCallback）。ここは形・状態・湯気とコトコト音（client の animateTick）だけ。
 */
public class GasBurnerBlock extends Block {
	public static final MapCodec<GasBurnerBlock> CODEC = simpleCodec(GasBurnerBlock::new);
	public static final BooleanProperty LIT = BlockStateProperties.LIT;

	// 形は body/tools/make_models.py のモデル（ガス缶＋五徳。調理中はコッヘルが乗る）に合わせる
	private static final VoxelShape SHAPE = Block.box(2.5, 0.0, 2.5, 13.5, 12.5, 13.5);
	private static final VoxelShape SHAPE_LIT = Block.box(2.5, 0.0, 2.5, 15.5, 16.0, 13.5);

	public GasBurnerBlock(BlockBehaviour.Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(LIT, false));
	}

	@Override
	protected MapCodec<? extends Block> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(LIT);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(LIT) ? SHAPE_LIT : SHAPE;
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		BlockPos below = pos.below();
		return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
	}

	/** 調理中の湯気の足し（本体の湯気とコトコト音は Soup が server から出す）。 */
	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (!state.getValue(LIT)) {
			return;
		}
		level.addParticle(ParticleTypes.WHITE_SMOKE,
			pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.3, pos.getY() + 1.05, pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.3,
			0.0, 0.03, 0.0);
	}
}
