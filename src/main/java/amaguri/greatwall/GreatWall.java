package amaguri.greatwall;

import net.fabricmc.api.ModInitializer;

/** 入口。各担当の init を呼ぶだけ。 */
public final class GreatWall implements ModInitializer {
	public static final String MOD_ID = "greatwall";

	@Override
	public void onInitialize() {
		amaguri.greatwall.gen.GwGen.init();
		amaguri.greatwall.wall.WallSigns.init();
	}
}
