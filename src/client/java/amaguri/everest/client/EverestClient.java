package amaguri.everest.client;

import net.fabricmc.api.ClientModInitializer;

public final class EverestClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		amaguri.everest.feat.client.EverestFeaturesClient.init(); // W3: ブロックの描画設定（不要なら空）
		amaguri.everest.hud.Altimeter.init();                     // W4: 高度計
		amaguri.everest.far.FarTerrain.init();                    // W6: 遠景
		amaguri.everest.fx.EverestFx.init();                      // W18: 雰囲気エフェクト
		amaguri.everest.body.client.BodyTempClient.init();        // W10
		amaguri.everest.pack.client.BackpacksClient.init();       // W12
	}
}
