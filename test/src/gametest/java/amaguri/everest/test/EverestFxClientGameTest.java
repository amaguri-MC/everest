package amaguri.everest.test;

import java.lang.reflect.Method;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.resources.Identifier;

/**
 * W18: 画面の雰囲気エフェクト（amaguri.everest.fx.EverestFx）の撮り比べ。BC・C2・山頂で、同じ向きのまま /fx off と on を撮る。
 * 名前は everest_fx_&lt;地点&gt;_off / _on。朝（time 1000）なので BC・C2 から山頂（東）を向くと太陽が画面に入り、光の筋も確かめられる。
 * Iris が入っている実行（iris.yml）ではエフェクトを掛けない設計なのでスキップする。
 * 切り替えは client の EverestFx.setEnabled（gametest からはリフレクション。/fx コマンドと同じ処理）。
 */
public class EverestFxClientGameTest implements FabricClientGameTest {
	private static final Identifier PRESET = Identifier.fromNamespaceAndPath("everest", "everest");
	private static final String FACE_SUMMIT = "execute as @a at @s run tp @s ~ ~ ~ facing 7410 2029 1820";
	/** {地点, 向きのコマンド}。山頂では BC の方（西）を少し見下ろす。 */
	private static final String[][] SPOTS = {
		{"bc", FACE_SUMMIT},
		{"c2", FACE_SUMMIT},
		{"summit", "execute as @a at @s run tp @s ~ ~ ~ 90 15"},
	};

	@Override
	public void runTest(ClientGameTestContext ctx) {
		if (FabricLoader.getInstance().isModLoaded("iris")) {
			System.out.println("[everest-fx] Iris があるのでスキップ（シェーダーパック有効時は掛けない設計）");
			return;
		}
		try (TestSingleplayerContext sp = ctx.worldBuilder().adjustSettings(EverestFxClientGameTest::selectPreset).create()) {
			sp.getConnection().waitForChunksDownload(6000);
			for (String[] s : SPOTS) {
				sp.getServer().runCommand("time set 1000");
				sp.getServer().runCommand("weather clear");
				sp.getServer().runCommand("everest blizzard stop");
				sp.getServer().runCommand("execute as @a run everest tp " + s[0]);
				ctx.waitTicks(20);
				sp.getServer().runCommand(s[1]);
				sp.getConnection().waitForChunksDownload(6000);
				ctx.waitTicks(100);
				sp.getConnection().waitForChunksRender(6000);

				ctx.computeOnClient(mc -> setFx(false));
				ctx.waitTicks(5);
				ctx.takeScreenshot("everest_fx_" + s[0] + "_off");
				ctx.computeOnClient(mc -> setFx(true));
				ctx.waitTicks(5);
				ctx.takeScreenshot("everest_fx_" + s[0] + "_on");
				System.out.println("[everest-fx] shot " + s[0] + " enabled=" + ctx.computeOnClient(mc -> isFx()));
			}
			// 山頂のまま吹雪（光の筋が止まり、白くかすむ）
			sp.getServer().runCommand("everest blizzard start");
			ctx.waitTicks(160);
			ctx.takeScreenshot("everest_fx_summit_blizzard_on");
			sp.getServer().runCommand("everest blizzard stop");
		} finally {
			ctx.computeOnClient(mc -> setFx(true)); // 既定（on）に戻す
		}
	}

	private static boolean setFx(boolean on) {
		try {
			Class<?> c = Class.forName("amaguri.everest.fx.EverestFx");
			Method m = c.getMethod("setEnabled", boolean.class);
			m.invoke(null, on);
			return true;
		} catch (Throwable e) {
			System.out.println("[everest-fx] setEnabled failed: " + e);
			return false;
		}
	}

	private static boolean isFx() {
		try {
			return (Boolean) Class.forName("amaguri.everest.fx.EverestFx").getMethod("isEnabled").invoke(null);
		} catch (Throwable e) {
			return false;
		}
	}

	private static void selectPreset(WorldCreationUiState state) {
		for (WorldCreationUiState.WorldTypeEntry e : state.getNormalPresetList()) {
			if (e.preset().unwrapKey().map(k -> k.identifier().equals(PRESET)).orElse(false)) {
				state.setWorldType(e);
				return;
			}
		}
		throw new AssertionError("world preset everest:everest not found in the create-world list");
	}
}
