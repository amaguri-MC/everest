package amaguri.greatwall.client;

import net.fabricmc.api.ClientModInitializer;

public final class GreatWallClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		amaguri.greatwall.far.FarTerrain.init();
		amaguri.greatwall.hud.WalkHud.init();
	}
}
