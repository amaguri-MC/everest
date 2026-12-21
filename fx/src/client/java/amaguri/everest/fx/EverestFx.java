package amaguri.everest.fx;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.resource.CrossFrameResourcePool;
import com.mojang.brigadier.context.CommandContext;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FogType;

/**
 * 影MOD「っぽい」雰囲気（client）。影は落とさず、ワールドを描いた後の画面に本体の post effect
 * （assets/everest/post_effect/atmosphere.json）を掛ける:
 * 色の調整（日なた暖かく・暗部少し青く・空を深い青・ゆるいトーンカーブ）、ブルーム（弱め）、空気遠近（far/ の遠景と同じ空の色）、
 * 太陽の光の筋（太陽が画面内のときだけ）、画面の端をわずかに暗く。
 *
 * <p>エベレスト型の次元だけ。Iris のシェーダーパックが有効なときは掛けない（二重防止。判定は far/ と同じ Iris 公開 API）。
 * 水・溶岩・粉雪の中も掛けない。クライアントコマンド /fx on|off（config/everest.json の "fx" に保存。既定 on）。
 */
public final class EverestFx {
	private static final Logger LOG = LoggerFactory.getLogger("everest/fx");
	private static final ResourceKey<DimensionType> EVEREST_TYPE =
			ResourceKey.create(Registries.DIMENSION_TYPE, Identifier.fromNamespaceAndPath("everest", "everest"));
	/** post_effect の id（assets/everest/post_effect/atmosphere.json）。 */
	public static final Identifier CHAIN_ID = Identifier.fromNamespaceAndPath("everest", "atmosphere");
	/**
	 * パラメータ用テクスチャの登録名。post effect の "location": "everest:fx_params" は本体が
	 * textures/effect/&lt;名前&gt;.png に読み替えて TextureManager から取るので、その名前で動的テクスチャを先に登録する。
	 * （同じ名前の素の PNG も同梱: 全部 0 = 効き 0 の素通し。読み替えが違っても壊れないための保険。）
	 */
	static final Identifier PARAMS_ID = Identifier.fromNamespaceAndPath("everest", "textures/effect/fx_params.png");
	private static final Path CONFIG = Path.of("config", "everest.json");
	private static final String CONFIG_KEY = "fx";
	/** 近景の境目（far/ の innerR と同じ: (描画距離チャンク−1)×16）。 */
	private static final float CHUNK = 16f;

	private static volatile boolean enabled = true;
	private static boolean started;
	private static boolean failed;
	private static boolean warnedMissing;
	private static DynamicTexture params;
	private static NativeImage paramsImage;
	private static CrossFrameResourcePool pool;
	private static Method irisApiGet, irisInUse;
	private static boolean irisChecked;

	private EverestFx() {}

	public static void init() {
		if (started) return;
		started = true;
		enabled = readEnabled();
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
				dispatcher.register(ClientCommands.literal("fx")
						.then(ClientCommands.literal("on").executes(ctx -> set(ctx, true)))
						.then(ClientCommands.literal("off").executes(ctx -> set(ctx, false)))));
		// 不透明・半透明の地形と遠景（far/ は BEFORE_TRANSLUCENT_TERRAIN で出す）を描き終えた後。手と画面の文字はこの後なので加工されない。
		LevelRenderEvents.END_MAIN.register(EverestFx::render);
	}

	/** 有効か（/fx の設定）。 */
	public static boolean isEnabled() {
		return enabled;
	}

	/** 切り替え（テスト・コマンド用）。設定ファイルにも保存する。 */
	public static void setEnabled(boolean on) {
		enabled = on;
		writeEnabled(on);
	}

	private static int set(CommandContext<FabricClientCommandSource> ctx, boolean on) {
		setEnabled(on);
		ctx.getSource().sendFeedback(Component.translatable(on ? "everest.command.fx.on" : "everest.command.fx.off"));
		return 1;
	}

	// ---- 描画 ----

	private static void render(LevelRenderContext ctx) {
		if (!enabled || failed) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || !mc.level.dimensionTypeRegistration().is(EVEREST_TYPE)) return;
		if (shaderPackInUse()) return;
		CameraRenderState cam = ctx.levelState().cameraRenderState;
		if (cam == null || cam.pos == null) return;
		FogType fog = cam.fogType;
		if (fog == FogType.WATER || fog == FogType.LAVA || fog == FogType.POWDER_SNOW) return;
		try {
			if (!ensureParams(mc)) return;
			fillParams(mc, ctx, cam);
			params.upload();
			// 動的テクスチャを先に登録してから読み込む（読み込み時にテクスチャを解決するため）
			PostChain chain = mc.getShaderManager().getPostChain(CHAIN_ID, LevelTargetBundle.MAIN_TARGETS);
			if (chain == null) {
				if (!warnedMissing) {
					warnedMissing = true;
					LOG.warn("post effect {} を読み込めない（シェーダーのエラーはログの ShaderManager を見る）。エフェクトなしで続ける", CHAIN_ID);
				}
				return;
			}
			if (pool == null) pool = new CrossFrameResourcePool(3);
			chain.process(mc.gameRenderer.mainRenderTarget(), pool);
			pool.endFrame();
		} catch (Throwable e) {
			failed = true; // 毎フレーム例外を出さない。/fx off→on でもう一度試せる
			LOG.error("画面の雰囲気エフェクトでエラー。以後は掛けない", e);
		}
	}

	/** パラメータ用の 16×1 テクスチャを（描画スレッドで）1 回だけ作って登録する。 */
	private static boolean ensureParams(Minecraft mc) {
		if (params != null) return true;
		paramsImage = new NativeImage(FxParams.WIDTH, 1, false);
		for (int i = 0; i < FxParams.WIDTH; i++) paramsImage.setPixel(i, 0, FxParams.encode(0f));
		params = new DynamicTexture(() -> "everest fx params", paramsImage);
		params.upload();
		mc.getTextureManager().register(PARAMS_ID, params);
		return true;
	}

	private static void put(int index, float value) {
		paramsImage.setPixel(index, 0, FxParams.encode(value));
	}

	private static void fillParams(Minecraft mc, LevelRenderContext ctx, CameraRenderState cam) {
		float blizzard = clamp01(amaguri.everest.body.client.BlizzardClient.intensity());
		float day = FxParams.day(mc.level.getSkyDarken());
		int chunks = mc.options.getEffectiveRenderDistance();
		float innerR = Math.max(1, chunks - 1) * CHUNK;
		float depthFar = cam.depthFar > 0 ? cam.depthFar : (innerR + 16f) * 4f;

		Matrix4f proj = cam.projectionMatrix;
		float m00 = proj != null ? proj.m00() : 1f;
		float m11 = proj != null ? proj.m11() : 1.5f;

		// 太陽の画面位置
		SkyRenderState sky = ctx.levelState().skyRenderState;
		float angle = FxParams.sunAngleDegrees(sky != null ? sky.sunAngle : 0f, mc.level.getDefaultClockTime());
		float[] dir = FxParams.sunDirection(angle);
		float u = -10f, v = -10f, rays = 0f;
		if (proj != null) {
			Matrix4f view = cam.viewRotationMatrix != null ? cam.viewRotationMatrix
					: new Matrix4f().rotationX((float) Math.toRadians(cam.xRot)).rotateY((float) Math.toRadians(cam.yRot + 180f));
			Vector3f d = view.transformDirection(new Vector3f(dir[0], dir[1], dir[2]));
			Vector4f clip = proj.transform(new Vector4f(d.x, d.y, d.z, 0f));
			if (clip.w > 1e-4f) {
				float nx = clip.x / clip.w, ny = clip.y / clip.w;
				u = nx * 0.5f + 0.5f;
				v = ny * 0.5f + 0.5f;
				rays = FxParams.rays(dir[1], clip.w, nx, ny, blizzard, day);
			}
		}

		put(FxParams.P_MASTER, 1f);
		put(FxParams.P_SUN_U, FxParams.packScreen(Math.max(-1f, Math.min(2f, u))));
		put(FxParams.P_SUN_V, FxParams.packScreen(Math.max(-1f, Math.min(2f, v))));
		put(FxParams.P_RAYS, rays);
		put(FxParams.P_BLIZZARD, blizzard);
		put(FxParams.P_DAY, day);
		put(FxParams.P_DEPTH_FAR, depthFar / 65535f);
		put(FxParams.P_INNER_R, innerR / 65535f);
		put(FxParams.P_M00, m00 / 8f);
		put(FxParams.P_M11, m11 / 8f);
		put(FxParams.P_SUN_LOW, FxParams.sunLow(dir[1]));
	}

	private static float clamp01(float v) {
		return v < 0f ? 0f : (v > 1f ? 1f : v);
	}

	// ---- Iris（far/ の FarTerrain と同じ判定） ----

	/** Iris のシェーダーパックが有効か（公開 API net.irisshaders.iris.api.v0.IrisApi をリフレクションで呼ぶ。Iris が無ければ false）。 */
	static boolean shaderPackInUse() {
		if (!irisChecked) {
			irisChecked = true;
			if (FabricLoader.getInstance().isModLoaded("iris")) {
				try {
					Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
					irisApiGet = api.getMethod("getInstance");
					irisInUse = api.getMethod("isShaderPackInUse");
				} catch (Throwable e) {
					LOG.warn("Iris はあるが API が見つからない（雰囲気エフェクトはシェーダー無しとして扱う）", e);
				}
			}
		}
		if (irisInUse == null) return false;
		try {
			return (Boolean) irisInUse.invoke(irisApiGet.invoke(null));
		} catch (Throwable e) {
			irisInUse = null;
			LOG.warn("Iris API の呼び出しに失敗（以後シェーダー無しとして扱う）", e);
			return false;
		}
	}

	// ---- 設定（config/everest.json の "fx"。ほかのキーは残す） ----

	private static boolean readEnabled() {
		try {
			if (!Files.exists(CONFIG)) return true;
			JsonObject o = JsonParser.parseString(Files.readString(CONFIG)).getAsJsonObject();
			return !o.has(CONFIG_KEY) || o.get(CONFIG_KEY).getAsBoolean();
		} catch (Exception e) {
			return true;
		}
	}

	private static void writeEnabled(boolean on) {
		failed = false; // 切り替えたらもう一度試す
		warnedMissing = false;
		try {
			JsonObject o = new JsonObject();
			if (Files.exists(CONFIG)) {
				try {
					o = JsonParser.parseString(Files.readString(CONFIG)).getAsJsonObject();
				} catch (Exception ignored) {
					o = new JsonObject();
				}
			}
			o.addProperty(CONFIG_KEY, on);
			Files.createDirectories(CONFIG.getParent());
			Files.writeString(CONFIG, new GsonBuilder().setPrettyPrinting().create().toJson(o) + "\n");
		} catch (Exception ignored) {
			// 保存できなくても切り替えは効く
		}
	}
}
