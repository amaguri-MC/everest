package amaguri.everest.rescue;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;

/** 応急キットの登録。消費しない。使い方の処理は RescueEvents。 */
public final class ModRescue {
	private ModRescue() {}

	public static final Item FIRST_AID_KIT = register("first_aid_kit");

	private static Item register(String name) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("everest", name));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).stacksTo(1)));
	}

	/** クラス初期化（登録）を起こすだけ。 */
	public static void init() {}
}
