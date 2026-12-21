package amaguri.everest.body.client;

import amaguri.everest.body.BodyModel;
import amaguri.everest.body.BodyTemp;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/**
 * 体温が下がると画面の端が凍る（50 以下で薄く、0 で強く）。吹雪中はうっすら白い。
 * W13: 凍りはバニラの「粉雪で凍える」オーバーレイ（textures/misc/powder_snow_outline.png）を体温で濃さを変えて描く。
 * （以前の FrostLayout の矩形の絵は使わない。二重に描かない。）
 */
public final class FrostHud implements HudElement {
	private static final Identifier POWDER_SNOW_OUTLINE = Identifier.withDefaultNamespace("textures/misc/powder_snow_outline.png");

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || !BodyTempClient.inEverest(mc)) {
			return;
		}
		int w = g.guiWidth();
		int h = g.guiHeight();
		float blizzard = BlizzardClient.intensity();
		if (blizzard > 0.01f) {
			g.fill(0, 0, w, h, ((int) (blizzard * 34f) << 24) | 0xE6EEF5);
		}
		float s = BodyModel.frostStrength(BodyTemp.get(mc.player));
		if (s <= 0f) {
			return;
		}
		int a = Math.round(Math.max(0f, Math.min(1f, s)) * 255f);
		// バニラの粉雪オーバーレイと同じ描き方（画面全体に引き伸ばし、白×不透明度）
		g.blit(RenderPipelines.GUI_TEXTURED, POWDER_SNOW_OUTLINE, 0, 0, 0f, 0f, w, h, w, h, (a << 24) | 0xFFFFFF);
	}
}
