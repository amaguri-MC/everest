package amaguri.everest.body.client;

import amaguri.everest.body.BlizzardPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.dimension.DimensionType;

/**
 * W10 の client 側の入口: 凍った画面の端・吹雪の雪と風と霧。
 * 体温の値は {@code amaguri.everest.body.BodyTemp.get(Minecraft.getInstance().player)}（attachment が同期される）。
 */
public final class BodyTempClient {
	private static final ResourceKey<DimensionType> EVEREST_TYPE =
		ResourceKey.create(Registries.DIMENSION_TYPE, Identifier.fromNamespaceAndPath("everest", "everest"));

	private BodyTempClient() {}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(BlizzardPayload.TYPE, (payload, context) -> BlizzardClient.setActive(payload.active()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> BlizzardClient.reset());
		ClientTickEvents.END_CLIENT_TICK.register(BlizzardClient::tick);
		HudElementRegistry.addFirst(Identifier.fromNamespaceAndPath("everest", "frost"), new FrostHud());
	}

	static boolean inEverest(Minecraft mc) {
		return mc.level != null && mc.level.dimensionTypeRegistration().is(EVEREST_TYPE);
	}
}
