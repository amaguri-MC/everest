package amaguri.greatwall.far;

import java.io.InputStream;
import java.lang.reflect.Method;

import amaguri.greatwall.core.GwData;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.dimension.DimensionType;

/**
 * 遠景（client）。描画距離の外の山と長城を、far.bin の 32m 格子と道のデータから作った頂点色のメッシュで描く。
 * 長城の次元（dimension type greatwall:great_wall）でだけ描く。
 *
 * <p>描き方は2通り:
 * <ul>
 * <li>シェーダー無し（バニラ、または Iris が入っていてもシェーダーパックが無効）: {@code debugFilledBox}（位置＋頂点色）。
 *     陰影・空気遠近・昼夜は頂点色に焼き込む（従来どおり）。</li>
 * <li>Iris のシェーダーパックが有効: デバッグ用の描き方はシェーダーパックに捨てられる/上書きされるので、
 *     エンティティ用の {@code entitySolid}（1×1 の白テクスチャ）で、頂点に色・UV・overlay・light（空が見えている最大）・法線を入れる。
 *     陰影・霧・昼夜はシェーダーに任せ、色は陰影なし・空気遠近なしで出す。</li>
 * </ul>
 */
public final class FarTerrain {
	private static final Logger LOG = LoggerFactory.getLogger("greatwall/far");
	private static final ResourceKey<DimensionType> WALL_TYPE =
			ResourceKey.create(Registries.DIMENSION_TYPE, Identifier.fromNamespaceAndPath("greatwall", "great_wall"));

	private static final Identifier WHITE = Identifier.fromNamespaceAndPath("greatwall", "far_white");
	/** 空が見えている最大の明るさ（ブロック光 0・空の光 15）。 */
	private static final int LIGHT = LightCoordsUtil.FULL_SKY;

	private static volatile FarMesh mesh;
	private static FarWall wall; // mesh より先に書く
	private static boolean started;
	private static boolean whiteReady;
	private static Method irisApiGet, irisInUse;
	private static boolean irisChecked;
	private static boolean lastShader;

	private FarTerrain() {}

	/** この世界で遠景を描いているか（霧の扱いに使う）。 */
	public static boolean active(net.minecraft.client.multiplayer.ClientLevel level) {
		return mesh != null && level != null && level.dimensionTypeRegistration().is(WALL_TYPE);
	}

	public static void init() {
		if (started) return;
		started = true;
		// Distant Horizons があれば遠景は DH の LOD に任せる（二重描画をしない。シェーダーパックも DH の距離に霧を合わせる）
		if (FabricLoader.getInstance().isModLoaded("distanthorizons")) {
			LOG.info("Distant Horizons を検出: 遠景（far.bin のメッシュ）は描かない");
			return;
		}
		// メッシュは起動時に1回だけ作る（数秒かかりうるので別スレッド。できるまでは描かない）
		Thread t = new Thread(FarTerrain::load, "greatwall-far-mesh");
		t.setDaemon(true);
		t.start();
		LevelRenderEvents.BEFORE_TRANSLUCENT_TERRAIN.register(FarTerrain::render);
	}

	private static void load() {
		long t0 = System.nanoTime();
		try (InputStream in = GwData.open("far.bin")) {
			FarData d = FarData.read(in);
			wall = FarWall.build(GwData.route());
			mesh = FarMesh.build(d);
			LOG.info("遠景: {}x{} セル, パッチ {} を {} ms で作った", d.w, d.h, mesh.patchCount(), (System.nanoTime() - t0) / 1_000_000);
		} catch (Throwable e) {
			LOG.error("遠景の読み込みに失敗", e);
		}
	}

	private static void render(LevelRenderContext ctx) {
		FarMesh m = mesh;
		if (m == null) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || !mc.level.dimensionTypeRegistration().is(WALL_TYPE)) return;
		CameraRenderState cam = ctx.levelState().cameraRenderState;
		if (cam == null || cam.pos == null) return;

		int chunks = mc.options.getEffectiveRenderDistance();
		float innerR = Math.max(1, chunks - 1) * 16f;
		// 夜は暗く（skyDarken: 0=昼 〜 11=夜）
		float day = 1f - 0.8f * Math.min(11, Math.max(0, mc.level.getSkyDarken())) / 11f;
		boolean shader = shaderPackInUse();
		if (shader != lastShader) {
			lastShader = shader;
			LOG.info("遠景の描き方: {}", shader ? "entitySolid（シェーダーパック有効）" : "debugFilledBox（シェーダー無し）");
		}
		FarMesh.Frame frame = new FarMesh.Frame(cam.pos.x, cam.pos.y, cam.pos.z, cam.xRot, cam.yRot,
				innerR, cam.depthFar, shader ? 1f : day, true).withShaderLighting(shader);
		if (cam.projectionMatrix != null) frame.withProjection(cam.projectionMatrix.m00(), cam.projectionMatrix.m11());

		FarWall w = wall;
		PoseStack ps = ctx.poseStack();
		ps.pushPose();
		// 頂点はカメラ基準で出す（= カメラ位置ぶん translate したのと同じ。遠い座標の float 誤差も避ける）
		if (shader && ensureWhite(mc)) {
			ctx.submitNodeCollector().submitCustomGeometry(ps, RenderTypes.entitySolid(WHITE), (pose, vc) ->
					emit(m, w, frame, new FarMesh.Sink() {
						@Override
						public void vertex(float x, float y, float z, int argb) {
							vertex(x, y, z, argb, 0f, 1f, 0f);
						}

						@Override
						public void vertex(float x, float y, float z, int argb, float nx, float ny, float nz) {
							entityVertex(vc, pose, x, y, z, argb, nx, ny, nz);
						}
					}));
		} else {
			ctx.submitNodeCollector().submitCustomGeometry(ps, renderType(), (pose, vc) ->
					emit(m, w, frame, (x, y, z, argb) -> vc.addVertex(pose, x, y, z).setColor(argb)));
		}
		ps.popPose();
	}

	/** 地形を出してから、その地面に沿わせて長城を出す。 */
	private static void emit(FarMesh m, FarWall w, FarMesh.Frame frame, FarMesh.Sink sink) {
		m.emit(frame, sink);
		w.emit(m, frame, sink);
	}

	private static void entityVertex(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, int argb,
			float nx, float ny, float nz) {
		vc.addVertex(pose, x, y, z).setColor(argb).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(LIGHT).setNormal(pose, nx, ny, nz);
	}

	/** 位置＋頂点色・四角形。debugFilledBox は 26.2 で submitCustomGeometry の四角形が描けた実績がある。 */
	private static RenderType renderType() {
		return RenderTypes.debugFilledBox();
	}

	/** 1×1 の白いテクスチャを（描画スレッドで）1回だけ登録する。assets を足さずに済むよう動的テクスチャにする。 */
	private static boolean ensureWhite(Minecraft mc) {
		if (whiteReady) return true;
		try {
			NativeImage img = new NativeImage(1, 1, false);
			img.setPixel(0, 0, 0xFFFFFFFF);
			DynamicTexture tex = new DynamicTexture(() -> "greatwall far white", img);
			tex.upload();
			mc.getTextureManager().register(WHITE, tex);
			whiteReady = true;
		} catch (Throwable e) {
			LOG.error("遠景の白テクスチャを作れなかった（シェーダー用の描き方を使わない）", e);
			whiteReady = false;
			irisChecked = true;
			irisInUse = null; // 以後はシェーダー無しの描き方
		}
		return whiteReady;
	}

	/**
	 * Iris のシェーダーパックが有効か。Iris の公開 API（net.irisshaders.iris.api.v0.IrisApi）をリフレクションで呼ぶ
	 * （コンパイル時に Iris に依存しない。Iris が無ければ常に false）。
	 */
	static boolean shaderPackInUse() {
		if (!irisChecked) {
			irisChecked = true;
			if (FabricLoader.getInstance().isModLoaded("iris")) {
				try {
					Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
					irisApiGet = api.getMethod("getInstance");
					irisInUse = api.getMethod("isShaderPackInUse");
					LOG.info("Iris を検出: シェーダーパックが有効なときは遠景を entitySolid で描く");
				} catch (Throwable e) {
					LOG.warn("Iris はあるが API が見つからない（遠景はシェーダー無しの描き方のまま）", e);
				}
			}
		}
		if (irisInUse == null) return false;
		try {
			return (Boolean) irisInUse.invoke(irisApiGet.invoke(null));
		} catch (Throwable e) {
			irisInUse = null;
			LOG.warn("Iris API の呼び出しに失敗（以後シェーダー無しの描き方）", e);
			return false;
		}
	}
}
