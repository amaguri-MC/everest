package amaguri.greatwall.hud;

import java.util.Locale;

import amaguri.greatwall.core.GwData;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;

/** 左上に区間名と歩いた距離を小さく薄く2行。区間が変わったときだけ上の中央に名前を約3秒出す。F1・F3 で隠れる。 */
public final class WalkHud {
	private static final ResourceKey<DimensionType> WALL_TYPE =
			ResourceKey.create(Registries.DIMENSION_TYPE, Identifier.fromNamespaceAndPath("greatwall", "great_wall"));
	private static final float SCALE = 0.75f;
	/** 文字の濃さ（0〜255）。 */
	private static final int ALPHA = 0xB0, ALPHA_OFF = 0x50;
	/** 区間名を出す長さと、その前後のフェード（tick）。 */
	private static final int TITLE_TICKS = 60, FADE_TICKS = 12;

	private static WalkTracker tracker;
	private static Level level;
	private static int titleLeft;

	private WalkHud() {}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(WalkHud::tick);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("greatwall", "walk"), (g, delta) -> draw(g));
	}

	private static void tick(Minecraft mc) {
		if (mc.level != level) { // ワールドや次元が変わったら最初から
			level = mc.level;
			tracker = null;
			titleLeft = 0;
		}
		if (mc.level == null || mc.player == null || !mc.level.dimensionTypeRegistration().is(WALL_TYPE)) return;
		if (mc.isPaused()) return;
		if (tracker == null) tracker = new WalkTracker(GwData.route());
		if (titleLeft > 0) titleLeft--;
		if (tracker.update(mc.player.getX(), mc.player.getZ())) titleLeft = TITLE_TICKS;
	}

	private static void draw(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		if (tracker == null || tracker.segment() == null || mc.level != level) return;
		if (mc.gui.hud.isHidden() || mc.gui.hud.getDebugOverlay().showDebugScreen()) return;

		String name = tracker.segment().label();
		String walked = String.format(Locale.ROOT, "%,d / %,d", Math.round(tracker.distance()), GwData.route().total());
		g.pose().pushMatrix();
		g.pose().scale(SCALE, SCALE);
		g.text(mc.font, name, 6, 6, argb(ALPHA), true);
		g.text(mc.font, walked, 6, 6 + mc.font.lineHeight + 1, argb(tracker.off() ? ALPHA_OFF : ALPHA), true);
		g.pose().popMatrix();

		int alpha = ALPHA * Math.min(FADE_TICKS, Math.min(titleLeft, TITLE_TICKS - titleLeft)) / FADE_TICKS;
		if (alpha > 8) g.centeredText(mc.font, name, g.guiWidth() / 2, g.guiHeight() / 8, argb(alpha));
	}

	private static int argb(int alpha) {
		return alpha << 24 | 0xFFFFFF;
	}
}
