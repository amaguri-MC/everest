package amaguri.everest.ui;

import amaguri.everest.body.BodyTemp;
import amaguri.everest.body.client.BlizzardClient;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.dimension.DimensionType;

/**
 * この企画用の HUD（バニラの部品だけで描く）。
 * エベレスト型の次元でサバイバル/アドベンチャーのとき:
 *  - バニラのホットバー → 「手」2 マスのホットバー（hud/hotbar を 2 マス分に切って使う）
 *  - 体力・満腹度・防具・経験値（バーとレベル） → 消す。代わりに左下に体温バー（白いボスバーを温度の色に染める）
 *  - 右上に吹雪の表示
 * クリエ・スペクテイター・ほかの次元ではバニラのまま。F1 では全部消える。
 * 持ち物名（選択時に出る名前）はバニラの HELD_ITEM_TOOLTIP をそのまま使う（位置・フェードがバニラと同じ）。
 */
public final class EverestHud {
	private EverestHud() {}

	private static final ResourceKey<DimensionType> EVEREST_TYPE =
		ResourceKey.create(Registries.DIMENSION_TYPE, Identifier.fromNamespaceAndPath("everest", "everest"));

	// バニラのスプライト（ui/SPRITES.md に根拠）
	static final Identifier HOTBAR = Identifier.withDefaultNamespace("hud/hotbar");
	static final Identifier HOTBAR_SELECTION = Identifier.withDefaultNamespace("hud/hotbar_selection");
	static final Identifier BAR_BACKGROUND = Identifier.withDefaultNamespace("boss_bar/white_background");
	static final Identifier BAR_PROGRESS = Identifier.withDefaultNamespace("boss_bar/white_progress");

	private static final int HOTBAR_TEX_W = 182;
	private static final int HOTBAR_TEX_H = 22;
	private static final int BOSS_TEX_W = 182;
	private static final int BOSS_TEX_H = 5;
	private static final int HANDS = 2;

	public static void init() {
		HudElementRegistry.replaceElement(VanillaHudElements.HOTBAR, vanilla -> (g, d) -> {
			if (restricted()) hands(g);
			else vanilla.extractRenderState(g, d);
		});
		hideWhenRestricted(VanillaHudElements.HEALTH_BAR);
		hideWhenRestricted(VanillaHudElements.FOOD_BAR);
		hideWhenRestricted(VanillaHudElements.ARMOR_BAR);
		hideWhenRestricted(VanillaHudElements.INFO_BAR); // 経験値バー（とロケーターバー）
		hideWhenRestricted(VanillaHudElements.EXPERIENCE_LEVEL);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("everest", "body_temp_bar"), (g, d) -> {
			if (restricted()) tempBar(g);
		});
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("everest", "blizzard_label"), (g, d) -> {
			if (restricted()) blizzard(g);
		});
	}

	private static void hideWhenRestricted(Identifier id) {
		HudElementRegistry.replaceElement(id, vanilla -> (HudElement) (g, d) -> {
			if (!restricted()) vanilla.extractRenderState(g, d);
		});
	}

	/** エベレスト型の次元か。 */
	public static boolean inEverest(Minecraft mc) {
		return mc.level != null && mc.level.dimensionTypeRegistration().is(EVEREST_TYPE);
	}

	/** F1 で隠れているか。 */
	public static boolean hidden(Minecraft mc) {
		return mc.gui != null && mc.gui.hud.isHidden();
	}

	/** この企画用の画面にするか（エベレスト型の次元でサバイバル/アドベンチャー）。 */
	public static boolean restricted() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.gameMode == null || !inEverest(mc)) return false;
		GameType mode = mc.gameMode.getPlayerMode();
		return mode != GameType.CREATIVE && mode != GameType.SPECTATOR;
	}

	/** 手 2 マス。バニラのホットバーと同じ高さ・同じ部品で、画面の中央に。 */
	private static void hands(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || hidden(mc)) return;
		int w = HANDS * 20 + 2; // 左右の縁 1px ずつ
		int x = g.guiWidth() / 2 - w / 2;
		int y = g.guiHeight() - 22;
		// 左の縁＋2 マス、右の縁（スプライトの右端 1px）
		g.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR, HOTBAR_TEX_W, HOTBAR_TEX_H, 0, 0, x, y, w - 1, 22);
		g.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR, HOTBAR_TEX_W, HOTBAR_TEX_H, HOTBAR_TEX_W - 1, 0, x + w - 1, y, 1, 22);
		int sel = p.getInventory().getSelectedSlot();
		if (sel >= 0 && sel < HANDS) {
			g.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_SELECTION, x - 1 + sel * 20, y - 1, 24, 23);
		}
		int seed = 1;
		for (int i = 0; i < HANDS; i++) {
			ItemStack stack = p.getInventory().getItem(i);
			if (stack.isEmpty()) continue;
			int ix = x + 3 + i * 20;
			int iy = g.guiHeight() - 19;
			g.item(p, stack, ix, iy, seed++);
			g.itemDecorations(mc.font, stack, ix, iy);
		}
	}

	/** 左下の体温: 1 行目「体温 92 ぽかぽか 0:42」、2 行目に白いボスバーを温度の色に染めたバー。 */
	private static void tempBar(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || hidden(mc)) return;
		Font font = mc.font;
		double temp = BodyTemp.get(p);
		int warm = BodyTemp.warmTicks(p);
		int x = 6;
		int barY = g.guiHeight() - 9;
		// バー（左 90px ＋ スプライトの右端 1px で 91px）
		blitBar(g, BAR_BACKGROUND, x, barY, UiModel.BAR_W, 0xFFFFFFFF);
		int fill = UiModel.barFill(temp);
		if (fill > 0) blitBar(g, BAR_PROGRESS, x, barY, fill, UiModel.barTint(temp));

		int ty = barY - font.lineHeight - 2;
		Component label = Component.translatable("everest.ui.temp");
		g.text(font, label, x, ty, UiModel.WHITE, true);
		int nx = x + font.width(label) + 4;
		String num = Integer.toString(UiModel.shown(temp));
		outlined(g, font, num, nx, ty, UiModel.numberColor(temp));
		int sx = nx + font.width(num) + 6;
		switch (UiModel.status(temp, warm)) {
			case 1 -> g.text(font, Component.translatable("everest.ui.warm", UiModel.mmss(warm)), sx, ty, UiModel.GOLD, true);
			case 2 -> g.text(font, Component.translatable("everest.ui.heavy"), sx, ty, UiModel.GRAY, true);
			case 3 -> g.text(font, Component.translatable("everest.ui.frozen"), sx, ty, UiModel.GRAY, true);
			default -> { }
		}
	}

	private static void blitBar(GuiGraphicsExtractor g, Identifier sprite, int x, int y, int width, int tint) {
		int left = Math.min(width, UiModel.BAR_W - 1);
		if (left > 0) {
			g.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, BOSS_TEX_W, BOSS_TEX_H, 0, 0, x, y, left, BOSS_TEX_H, tint);
		}
		if (width >= UiModel.BAR_W) {
			g.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, BOSS_TEX_W, BOSS_TEX_H, BOSS_TEX_W - 1, 0, x + UiModel.BAR_W - 1, y, 1, BOSS_TEX_H, tint);
		}
	}

	/** 経験値レベルの数字と同じ描き方（黒で上下左右に 1px ずらして描き、その上に色）。 */
	private static void outlined(GuiGraphicsExtractor g, Font font, String s, int x, int y, int color) {
		g.text(font, s, x + 1, y, 0xFF000000, false);
		g.text(font, s, x - 1, y, 0xFF000000, false);
		g.text(font, s, x, y + 1, 0xFF000000, false);
		g.text(font, s, x, y - 1, 0xFF000000, false);
		g.text(font, s, x, y, color, false);
	}

	/** 右上「❄ 吹雪」。吹雪の強さに合わせてふわっと出入りする。 */
	private static void blizzard(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		if (hidden(mc)) return;
		float k = BlizzardClient.intensity();
		if (k < 0.05f) return;
		Component c = Component.translatable("everest.ui.blizzard");
		int a = Math.max(0x10, Math.min(0xFF, Math.round(k * 255f)));
		int x = g.guiWidth() - mc.font.width(c) - 6;
		g.text(mc.font, c, x, 6, (a << 24) | 0xFFFFFF, true);
	}
}
