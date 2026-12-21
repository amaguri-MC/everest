package amaguri.everest.body;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** 体温まわりのブロック・アイテム・音の登録（W10）。 */
public final class ModBody {
	public static final String NS = "everest";

	public static final Block GAS_BURNER = registerBlock("gas_burner");
	public static final Item GAS_BURNER_ITEM = registerBlockItem("gas_burner", GAS_BURNER);
	public static final Item KOCHER = registerItem("kocher");

	/** 吹雪の風（約 10 秒・両端が静かに溶ける）。 */
	public static final SoundEvent BLIZZARD_WIND = registerSound("blizzard_wind");
	/** コッヘルのコトコト（約 2 秒）。 */
	public static final SoundEvent SIMMER = registerSound("kocher_simmer");

	private ModBody() {}

	private static Identifier id(String name) {
		return Identifier.fromNamespaceAndPath(NS, name);
	}

	private static Block registerBlock(String name) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id(name));
		BlockBehaviour.Properties props = BlockBehaviour.Properties.of()
			.noOcclusion()
			.strength(0.5F)
			.sound(SoundType.METAL)
			.lightLevel(s -> s.getValue(GasBurnerBlock.LIT) ? 10 : 0)
			.setId(key);
		return Registry.register(BuiltInRegistries.BLOCK, key, new GasBurnerBlock(props));
	}

	private static Item registerBlockItem(String name, Block block) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
		return Registry.register(BuiltInRegistries.ITEM, key,
			new BlockItem(block, new Item.Properties().setId(key).useBlockDescriptionPrefix()));
	}

	private static Item registerItem(String name) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).stacksTo(1)));
	}

	private static SoundEvent registerSound(String name) {
		Identifier id = id(name);
		ResourceKey<SoundEvent> key = ResourceKey.create(Registries.SOUND_EVENT, id);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, key, SoundEvent.createVariableRangeEvent(id));
	}

	/** クラス初期化（登録）を起こすだけ。 */
	public static void init() {}
}
