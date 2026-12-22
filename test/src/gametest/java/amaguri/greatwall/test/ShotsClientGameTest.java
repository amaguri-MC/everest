package amaguri.greatwall.test;

import amaguri.greatwall.core.GwData;
import amaguri.greatwall.core.GwRoute;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.resources.Identifier;

import java.util.Locale;

/** 長城プリセットの新規ワールドで、要所の歩き目線と上空からのスクショを撮る。 */
public class ShotsClientGameTest implements FabricClientGameTest {
	private static final Identifier PRESET = Identifier.fromNamespaceAndPath("greatwall", "great_wall");
	/** {距離, 名前}。歩き目線と斜め上空の2枚ずつ。 */
	private static final Object[][] AT = {
		{120, "01_laolongtou"}, {1800, "02_shanhaiguan"}, {3600, "03_leg"}, {8000, "04_jinshanling"}, {17500, "05_mutianyu"}, {20500, "06_jiankou"},
		{26000, "07_badaling"}, {33000, "08_laoniuwan"}, {34520, "09_river"}, {36500, "10_zhenbeitai"}, {40600, "11_shuidonggou"},
		{47700, "12_shandan"}, {52100, "13_xuanbi"}, {53800, "14_jiayuguan"},
	};

	@Override
	public void runTest(ClientGameTestContext ctx) {
		java.util.concurrent.CompletableFuture<Void> reload = ctx.computeOnClient(mc -> {
			mc.options.languageCode = "ja_jp";
			mc.getLanguageManager().setSelected("ja_jp");
			mc.options.renderDistance().set(7);
			mc.options.simulationDistance().set(5);
			return mc.reloadResourcePacks();
		});
		ctx.waitFor(mc -> reload.isDone(), 2400);
		GwRoute r = GwData.route();
		var w = amaguri.greatwall.wall.WallPlan.get();
		try (TestSingleplayerContext sp = ctx.worldBuilder().adjustSettings(ShotsClientGameTest::selectPreset).create()) {
			sp.getConnection().waitForChunksDownload(6000);
			ctx.waitTicks(10);
			ctx.takeScreenshot("gw_00_spawn");
			sp.getServer().runCommand("gamemode spectator @a");
			for (Object[] a : AT) {
				int s = (Integer) a[0], f = r.clamp(s + 40), b = r.clamp(s - 45);
				sp.getServer().runCommand("time set 3000");
				look(sp, r.x[s], w.deck(s) + 0.1, r.z[s], r.x[f], w.deck(f) + 1.2, r.z[f]);
				shot(ctx, sp, "gw_" + a[1] + "_walk");
				double nx = -(r.z[f] - r.z[b]), nz = r.x[f] - r.x[b], l = Math.max(1, Math.hypot(nx, nz));
				look(sp, r.x[b] + nx / l * 45, w.deck(s) + 38, r.z[b] + nz / l * 45, r.x[f], w.deck(f), r.z[f]);
				shot(ctx, sp, "gw_" + a[1] + "_air");
			}
		}
	}

	private static void look(TestSingleplayerContext sp, double x, double y, double z, double tx, double ty, double tz) {
		sp.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f facing %.2f %.2f %.2f", x, y, z, tx, ty, tz));
	}

	private static void shot(ClientGameTestContext ctx, TestSingleplayerContext sp, String name) {
		ctx.waitTicks(6);
		sp.getConnection().waitForChunksDownload(6000);
		ctx.waitTicks(12);
		sp.getConnection().waitForChunksRender(6000);
		ctx.takeScreenshot(name);
		System.out.println("[gw-test] shot " + name);
	}

	private static void selectPreset(WorldCreationUiState state) {
		for (WorldCreationUiState.WorldTypeEntry e : state.getNormalPresetList()) {
			if (e.preset().unwrapKey().map(k -> k.identifier().equals(PRESET)).orElse(false)) {
				state.setWorldType(e);
				return;
			}
		}
		throw new AssertionError("ワールド作成の一覧に greatwall:great_wall が無い");
	}
}
