package amaguri.everest.tent;

import java.util.function.Function;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** テントのブロックとアイテムの登録。 */
public final class TentBlocks {
	public static final String NS = "everest";

	/** 側面（黄色）。 */
	public static final Block TENT_WALL = registerBlock("tent_wall", TentPartBlock::new, props(0));
	/** 屋根（オレンジ）。中から見て暗くならないよう少し光る。 */
	public static final Block TENT_ROOF = registerBlock("tent_roof", TentPartBlock::new, props(7));
	public static final Item TENT_ITEM = registerItem();

	private TentBlocks() {}

	private static BlockBehaviour.Properties props(int light) {
		return BlockBehaviour.Properties.of()
			.strength(-1.0F, 3600000.0F)
			.sound(SoundType.WOOL)
			.noLootTable()
			.lightLevel(s -> light);
	}

	private static Block registerBlock(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties props) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(NS, name));
		return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(props.setId(key)));
	}

	private static Item registerItem() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(NS, "tent"));
		return Registry.register(BuiltInRegistries.ITEM, key,
			new TentItem(new Item.Properties().setId(key).stacksTo(1).useItemDescriptionPrefix()));
	}

	/** クラス初期化（登録）を起こすだけ。 */
	public static void init() {}
}
