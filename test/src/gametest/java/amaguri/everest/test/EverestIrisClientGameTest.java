package amaguri.everest.test;

import java.lang.reflect.Method;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.resources.Identifier;

/**
 * W15: Iris（シェーダーパック有効）で遠景が見えるかのスクショ。iris.yml でだけ動く（Iris が無ければ何もしない）。
 * BC と C2 から山頂の方を向いて撮り、同じ場所でシェーダーを切った絵も撮る（比較用）。
 * スクショ名の先頭は everest_iris_&lt;タグ&gt;_（タグは環境変数 EVEREST_IRIS_TAG、無ければ default）。
 * Sodium が入るので waitForChunksRender は使わず、時間で待つ（環境変数 EVEREST_IRIS_WAIT_TICKS、既定 300）。
 * Distant Horizons があれば LOD の描画距離を EVEREST_DH_CHUNKS（既定 512 チャンク）に上げる（DH API をリフレクションで呼ぶ）。
 */
public class EverestIrisClientGameTest implements FabricClientGameTest {
	private static final Identifier PRESET = Identifier.fromNamespaceAndPath("everest", "everest");
	private static final String FACE_SUMMIT = "execute as @a at @s run tp @s ~ ~ ~ facing 7410 2029 1820";

	@Override
	public void runTest(ClientGameTestContext ctx) {
		if (!FabricLoader.getInstance().isModLoaded("iris")) {
			System.out.println("[everest-iris] Iris が無いのでスキップ");
			return;
		}
		String tag = System.getenv().getOrDefault("EVEREST_IRIS_TAG", "default").replaceAll("[^A-Za-z0-9_-]", "");
		String pre = "everest_iris_" + tag + "_";
		int wait = Integer.parseInt(System.getenv().getOrDefault("EVEREST_IRIS_WAIT_TICKS", "300"));
		boolean dh = FabricLoader.getInstance().isModLoaded("distanthorizons");
		System.out.println("[everest-iris] distanthorizons=" + dh + " wait=" + wait);
		System.out.println("[everest-iris] start tag=" + tag + " shaderPackInUse=" + ctx.computeOnClient(mc -> irisInUse()));

		try (TestSingleplayerContext sp = ctx.worldBuilder().adjustSettings(EverestIrisClientGameTest::selectPreset).create()) {
			sp.getConnection().waitForChunksDownload(6000);
			if (dh) {
				int chunks = Integer.parseInt(System.getenv().getOrDefault("EVEREST_DH_CHUNKS", "512"));
				ctx.computeOnClient(mc -> dhRenderDistance(chunks));
			}
			String[][] spots = {{"bc", "1_bc"}, {"c2", "2_c2"}};
			for (String[] s : spots) {
				sp.getServer().runCommand("time set 1000");
				sp.getServer().runCommand("weather clear");
				sp.getServer().runCommand("execute as @a run everest tp " + s[0]);
				ctx.waitTicks(20);
				sp.getServer().runCommand(FACE_SUMMIT);
				sp.getConnection().waitForChunksDownload(6000);
				ctx.waitTicks(wait); // チャンクの描画（Sodium）・シェーダーの読み込み・DH の LOD 生成を待つ
				System.out.println("[everest-iris] " + s[0] + " shaderPackInUse=" + ctx.computeOnClient(mc -> irisInUse()));
				ctx.takeScreenshot(pre + s[1]);
				System.out.println("[everest-iris] shot " + pre + s[1]);
			}
			// 比較: 同じ場所（C2）でシェーダーを切る → 撮る → 戻す
			boolean off = ctx.computeOnClient(mc -> setShaders(false));
			if (off) {
				ctx.waitTicks(120);
				System.out.println("[everest-iris] shaders off, shaderPackInUse=" + ctx.computeOnClient(mc -> irisInUse()));
				ctx.takeScreenshot(pre + "3_c2_noshader");
				ctx.computeOnClient(mc -> setShaders(true));
				ctx.waitTicks(120);
			}
		}
	}

	/** DhApi.Delayed.configs.graphics().chunkRenderDistance().setValue(chunks)（リフレクション）。 */
	private static boolean dhRenderDistance(int chunks) {
		try {
			Class<?> delayed = Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed");
			Object configs = delayed.getField("configs").get(null);
			Object graphics = findMethod(configs, "graphics").invoke(configs);
			Object val = findMethod(graphics, "chunkRenderDistance").invoke(graphics);
			Method set = findMethod(val, "setValue", Object.class);
			Object ok = set.invoke(val, Integer.valueOf(chunks));
			Object now = findMethod(val, "getValue").invoke(val);
			System.out.println("[everest-iris] DH chunkRenderDistance set " + chunks + " -> " + ok + ", now " + now);
			return true;
		} catch (Throwable e) {
			System.out.println("[everest-iris] DH render distance failed: " + e);
			return false;
		}
	}

	/** 公開インターフェースから名前でメソッドを探す（実装クラスが非公開でも呼べるように）。 */
	private static Method findMethod(Object o, String name, Class<?>... params) throws NoSuchMethodException {
		for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
			for (Class<?> i : allInterfaces(c)) {
				try {
					return i.getMethod(name, params);
				} catch (NoSuchMethodException ignored) {
				}
			}
		}
		Method m = o.getClass().getMethod(name, params);
		m.setAccessible(true);
		return m;
	}

	private static java.util.List<Class<?>> allInterfaces(Class<?> c) {
		java.util.List<Class<?>> out = new java.util.ArrayList<>();
		java.util.ArrayDeque<Class<?>> q = new java.util.ArrayDeque<>(java.util.List.of(c.getInterfaces()));
		while (!q.isEmpty()) {
			Class<?> i = q.poll();
			if (out.contains(i)) continue;
			out.add(i);
			q.addAll(java.util.List.of(i.getInterfaces()));
		}
		return out;
	}

	/** Iris の公開 API: IrisApi.getInstance().isShaderPackInUse()（リフレクション。失敗は null）。 */
	private static Boolean irisInUse() {
		try {
			Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
			Object inst = api.getMethod("getInstance").invoke(null);
			return (Boolean) api.getMethod("isShaderPackInUse").invoke(inst);
		} catch (Throwable e) {
			System.out.println("[everest-iris] IrisApi.isShaderPackInUse failed: " + e);
			return null;
		}
	}

	/** IrisApi.getInstance().getConfig().setShadersEnabledAndApply(on)。 */
	private static boolean setShaders(boolean on) {
		try {
			Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
			Object inst = api.getMethod("getInstance").invoke(null);
			Object cfg = api.getMethod("getConfig").invoke(inst);
			Method m = Class.forName("net.irisshaders.iris.api.v0.IrisApiConfig").getMethod("setShadersEnabledAndApply", boolean.class);
			m.invoke(cfg, on);
			return true;
		} catch (Throwable e) {
			System.out.println("[everest-iris] setShadersEnabledAndApply failed: " + e);
			return false;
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
		throw new AssertionError("world preset everest:everest not found");
	}
}
