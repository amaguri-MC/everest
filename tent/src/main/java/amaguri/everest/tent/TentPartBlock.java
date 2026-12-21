package amaguri.everest.tent;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** テントの生地のブロック（黄色い側面・オレンジの屋根で見た目だけ違う）。持ち主以外は壊せない作り（サバイバルでは壊れない）。 */
public class TentPartBlock extends Block {
	public static final MapCodec<TentPartBlock> CODEC = simpleCodec(TentPartBlock::new);

	public TentPartBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	protected MapCodec<? extends TentPartBlock> codec() {
		return CODEC;
	}
}
