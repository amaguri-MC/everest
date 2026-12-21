package amaguri.everest;

import net.fabricmc.api.ModInitializer;

/** 入口。各担当の init を順に呼ぶだけ（中身は各担当のフォルダ）。 */
public final class Everest implements ModInitializer {
	public static final String MOD_ID = "everest";

	@Override
	public void onInitialize() {
		amaguri.everest.gen.EverestGen.init();        // W2: 地形データ・ChunkGenerator・コマンド
		amaguri.everest.feat.EverestFeatures.init();  // W3: ブロック登録・飾りの配置
		amaguri.everest.body.BodyTemp.init();         // W10: 体温・吹雪・スープ
		amaguri.everest.tent.Tents.init();            // W11: テント
		amaguri.everest.pack.Backpacks.init();        // W12: リュック・持ち物制限
		amaguri.everest.rescue.RescueInit.init();     // W16: 倒れる・応急キット（Backpacks の後）
	}
}
