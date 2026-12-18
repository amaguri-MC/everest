package amaguri.everest.far;

import java.io.InputStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.mojang.blaze3d.vertex.PoseStack;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.dimension.DimensionType;

/**
 * 遠景（client）。描画距離の外の山を、far.bin の 30m 格子から作った頂点色のメッシュで描く。
 * エベレスト型の次元（dimension type everest:everest）でだけ描く。
 */
public final class FarTerrain {
	private static final Logger LOG = LoggerFactory.getLogger("everest/far");
	private static final ResourceKey<DimensionType> EVEREST_TYPE =
			ResourceKey.create(Registries.DIMENSION_TYPE, Identifier.fromNamespaceAndPath("everest", "everest"));
	private static final String RESOURCE = "/everest_data/far.bin";

	private static volatile FarMesh mesh;
	private static boolean started;

	private FarTerrain() {}

	public static void init() {
		if (started) return;
		started = true;
		// メッシュは起動時に1回だけ作る（数秒かかりうるので別スレッド。できるまでは描かない）
		Thread t = new Thread(FarTerrain::load, "everest-far-mesh");
		t.setDaemon(true);
		t.start();
		LevelRenderEvents.BEFORE_TRANSLUCENT_TERRAIN.register(FarTerrain::render);
	}

	private static void load() {
		long t0 = System.nanoTime();
		try (InputStream in = FarTerrain.class.getResourceAsStream(RESOURCE)) {
			if (in == null) {
				LOG.warn("{} が jar にないので遠景は描かない", RESOURCE);
				return;
			}
			FarData d = FarData.read(in);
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
		if (mc.level == null || !mc.level.dimensionTypeRegistration().is(EVEREST_TYPE)) return;
		CameraRenderState cam = ctx.levelState().cameraRenderState;
		if (cam == null || cam.pos == null) return;

		int chunks = mc.options.getEffectiveRenderDistance();
		float innerR = Math.max(1, chunks - 1) * 16f;
		// 夜は暗く（skyDarken: 0=昼 〜 11=夜）
		float day = 1f - 0.8f * Math.min(11, Math.max(0, mc.level.getSkyDarken())) / 11f;
		FarMesh.Frame frame = new FarMesh.Frame(cam.pos.x, cam.pos.y, cam.pos.z, cam.xRot, cam.yRot,
				innerR, cam.depthFar, day, true);
		if (cam.projectionMatrix != null) frame.withProjection(cam.projectionMatrix.m00(), cam.projectionMatrix.m11());

		PoseStack ps = ctx.poseStack();
		ps.pushPose();
		// 頂点はカメラ基準で出す（= カメラ位置ぶん translate したのと同じ。遠い座標の float 誤差も避ける）
		ctx.submitNodeCollector().submitCustomGeometry(ps, renderType(), (pose, vc) ->
				m.emit(frame, (x, y, z, argb) -> vc.addVertex(pose, x, y, z).setColor(argb)));
		ps.popPose();
	}

	/** 位置＋頂点色・四角形。debugFilledBox は 26.2 で submitCustomGeometry の四角形が描けた実績がある。 */
	private static RenderType renderType() {
		return RenderTypes.debugFilledBox();
	}
}
