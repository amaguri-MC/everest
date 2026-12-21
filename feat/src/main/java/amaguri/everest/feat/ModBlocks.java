package amaguri.everest.feat;

import java.util.function.Function;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** この MOD のブロックとアイテムの登録。 */
public final class ModBlocks {
	public static final String NS = "everest";

	public static final Block FIXED_ROPE = register("fixed_rope", FixedRopeBlock::new, ropeProps());
	public static final Block FIXED_ROPE_RED = register("fixed_rope_red", FixedRopeBlock::new, ropeProps());
	/** 壁に縦に張るロープ（climbable タグ）。地面を這うロープは歩行が遅くならないようタグに入れない。 */
	public static final Block FIXED_ROPE_CLIMB = register("fixed_rope_climb", FixedRopeClimbBlock::new, ropeProps());
	public static final Block ROPE_ANCHOR = register("rope_anchor", RopeAnchorBlock::new,
		BlockBehaviour.Properties.of().noCollision().noOcclusion().strength(0.5F).sound(SoundType.METAL).noLootTable());
	public static final Block TENT_YELLOW = register("tent_yellow", TentBlock::new, tentProps());
	public static final Block TENT_ORANGE = register("tent_orange", TentBlock::new, tentProps());
	public static final Block TENT_RED = register("tent_red", TentBlock::new, tentProps());
	public static final Block PRAYER_FLAG = register("prayer_flag", PrayerFlagBlock::new,
		BlockBehaviour.Properties.of().noCollision().noOcclusion().instabreak().sound(SoundType.WOOL).noLootTable());

	private ModBlocks() {}

	private static BlockBehaviour.Properties ropeProps() {
		return BlockBehaviour.Properties.of().noCollision().noOcclusion().instabreak().sound(SoundType.WOOL).noLootTable();
	}

	private static BlockBehaviour.Properties tentProps() {
		return BlockBehaviour.Properties.of().noOcclusion().strength(0.4F).sound(SoundType.WOOL).noLootTable();
	}

	private static Block register(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties props) {
		Identifier id = Identifier.fromNamespaceAndPath(NS, name);
		ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, id);
		Block block = Registry.register(BuiltInRegistries.BLOCK, blockKey, factory.apply(props.setId(blockKey)));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, id);
		Registry.register(BuiltInRegistries.ITEM, itemKey,
			new BlockItem(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
		return block;
	}

	/** クラス初期化（登録）を起こすだけ。 */
	public static void init() {}
}
