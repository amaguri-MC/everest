package amaguri.everest.body.client;

import amaguri.everest.body.BodyModel;
import amaguri.everest.body.BodyTemp;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** 体温が下がると画面の端が凍る（50 以下で薄く、0 で強く）。吹雪中はうっすら白い。 */
public final class FrostHud implements HudElement {
	private int lastW = -1;
	private int lastH = -1;
	private int lastQ = -1;
	private int[] cache = new int[0];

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
		int q = Math.round(s * 40f);
		if (w != lastW || h != lastH || q != lastQ) {
			cache = FrostLayout.build(w, h, q / 40f);
			lastW = w;
			lastH = h;
			lastQ = q;
		}
		int[] a = cache;
		for (int i = 0; i + 4 < a.length; i += 5) {
			g.fill(a[i], a[i + 1], a[i + 2], a[i + 3], a[i + 4]);
		}
	}
}
