package amaguri.everest.test;

import amaguri.everest.gen.EverestGen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.resources.Identifier;

/** W2: エベレストプリセットの新規ワールドを作り、BC・C2・C3・山頂へ tp してスクショを撮る（ja_jp）。 */
public class EverestScreenshotClientGameTest implements FabricClientGameTest {
	private static final Identifier PRESET = Identifier.fromNamespaceAndPath("everest", "everest");
	private static final String[][] SHOTS = {
		{"bc", "everest_1_bc"},
		{"c2", "everest_2_c2"},
		{"c3", "everest_3_c3"},
		{"summit", "everest_4_summit"}, {"ladder", "everest_5_ladder"},
	};

	@Override
	public void runTest(ClientGameTestContext ctx) {
		// join すると描画スレッドで待ち合わせて止まるので、future を受け取り完了を待つ
		java.util.concurrent.CompletableFuture<Void> reload = ctx.computeOnClient(mc -> {
			mc.options.languageCode = "ja_jp";
			mc.getLanguageManager().setSelected("ja_jp");
			return mc.reloadResourcePacks();
		});
		ctx.waitFor(mc -> reload.isDone(), 2400);
		System.out.println("[everest-test] language ready");

		try (TestSingleplayerContext sp = ctx.worldBuilder().adjustSettings(EverestScreenshotClientGameTest::selectPreset).create()) {
			// 新規ワールドの初回起動でスポーンは BC のはず
			System.out.println("[everest-test] world created");
			sp.getConnection().waitForChunksDownload(6000);
			ctx.waitTicks(40);
			ctx.takeScreenshot("everest_0_spawn");
			for (String[] s : SHOTS) {
				sp.getServer().runCommand("time set 1000");
				sp.getServer().runCommand("execute as @a run everest tp " + s[0]);
				ctx.waitTicks(20);
				// 山頂の方を向く（山頂では BC の方＝西を見下ろす）
				sp.getServer().runCommand(s[0].equals("summit")
						? "execute as @a at @s run tp @s ~ ~ ~ 90 25"
						: s[0].equals("ladder") ? "execute as @a at @s run tp @s ~ ~ ~ facing 7410 2029 1820"
						: "execute as @a at @s run tp @s ~ ~ ~ facing 7410 2029 1820");
				sp.getConnection().waitForChunksDownload(6000);
				ctx.waitTicks(100);
				sp.getConnection().waitForChunksRender(6000);
				ctx.takeScreenshot(s[1]);
				System.out.println("[everest-test] shot " + s[1]);
			}
			// サバイバルの画面（専用 HUD・手 2 マス）
			sp.getServer().runCommand("gamemode survival @a");
			sp.getServer().runCommand("execute as @a run everest tp c3");
			ctx.waitTicks(20);
			sp.getServer().runCommand("execute as @a at @s run tp @s ~ ~ ~ facing 7410 2029 1820");
			sp.getConnection().waitForChunksRender(6000);
			ctx.waitTicks(60);
			ctx.takeScreenshot("everest_6_hud");
			sp.getServer().runCommand("execute as @a run everest temp 20");
			sp.getServer().runCommand("everest blizzard start");
			ctx.waitTicks(160);
			ctx.takeScreenshot("everest_7_cold");
			sp.getServer().runCommand("everest blizzard stop");
			sp.getServer().runCommand("gamemode creative @a");
		}
	}

	private static void selectPreset(WorldCreationUiState state) {
		for (WorldCreationUiState.WorldTypeEntry e : state.getNormalPresetList()) {
			boolean match = e.preset().unwrapKey().map(k -> k.identifier().equals(PRESET)).orElse(false);
			if (match) {
				state.setWorldType(e);
				return;
			}
		}
		// プリセットがリストに無いときはここで失敗させる（起動後 /execute in everest:everest 方式へ切り替える合図）
		throw new AssertionError("world preset everest:everest not found in the create-world list (" + EverestGen.ID + ")");
	}
}
