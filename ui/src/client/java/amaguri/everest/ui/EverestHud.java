package amaguri.everest.ui;

import amaguri.everest.body.BodyTemp;
import amaguri.everest.body.client.BlizzardClient;
import amaguri.everest.pack.Backpacks;
import amaguri.everest.pack.Restrictions;
import amaguri.everest.rescue.Rescue;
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
 *  - バニラのホットバー → 両手の 1 マス枠を 2 つ（hud/hotbar を切って使う。左＝左手、右＝右手）
 *  - 体力・満腹度・防具・経験値（バーとレベル） → 消す。代わりに左下に体力（バニラのハート）と体温バー（白いボスバーを温度の色に染める）
 *  - 倒れている間は、画面の中央下に手当ての案内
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
	static final Identifier HEART_CONTAINER = Identifier.withDefaultNamespace("hud/heart/container");
	static final Identifier HEART_FULL = Identifier.withDefaultNamespace("hud/heart/full");
	static final Identifier HEART_HALF = Identifier.withDefaultNamespace("hud/heart/half");
	static final Identifier BAR_BACKGROUND = Identifier.withDefaultNamespace("boss_bar/white_background");
	static final Identifier BAR_PROGRESS = Identifier.withDefaultNamespace("boss_bar/white_progress");

	private static final int HOTBAR_TEX_W = 182;
	private static final int HOTBAR_TEX_H = 22;
	private static final int BOSS_TEX_W = 182;
	private static final int BOSS_TEX_H = 5;
	/** 2 つの手の枠のすき間（1 マス 20px より少し狭い）。 */
	private static final int HAND_GAP = 16;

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
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("everest", "health_hearts"), (g, d) -> {
			if (restricted()) hearts(g);
		});
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("everest", "downed_message"), (g, d) -> {
			if (restricted()) downed(g);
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

	/** 両手の 2 マス。画面の中央から左右に離して、左＝左手（オフハンド）、右＝右手。 */
	private static void hands(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || hidden(mc)) return;
		int mid = g.guiWidth() / 2;
		hand(g, mc, p, Restrictions.LEFT_HAND, mid - HAND_GAP / 2 - 22, 1);
		hand(g, mc, p, Restrictions.RIGHT_HAND, mid + HAND_GAP / 2, 2);
	}

	private static void hand(GuiGraphicsExtractor g, Minecraft mc, LocalPlayer p, int slot, int x, int seed) {
		int y = g.guiHeight() - 22;
		// 左の縁＋1 マス（21px）と、右の縁（スプライトの右端 1px）
		g.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR, HOTBAR_TEX_W, HOTBAR_TEX_H, 0, 0, x, y, 21, 22);
		g.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR, HOTBAR_TEX_W, HOTBAR_TEX_H, HOTBAR_TEX_W - 1, 0, x + 21, y, 1, 22);
		ItemStack stack = p.getInventory().getItem(slot);
		if (stack.isEmpty()) return;
		g.item(p, stack, x + 3, y + 3, seed);
		g.itemDecorations(mc.font, stack, x + 3, y + 3);
	}

	/** 体温の上に体力。バニラのハート 10 個（1 個 = 体力 2）。倒れている間は空。 */
	private static void hearts(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || hidden(mc)) return;
		int halves = Rescue.isDowned(p) ? 0 : (int) Math.ceil(p.getHealth());
		// 体温の文字（tempBar の 1 行目）のすぐ上
		int y = g.guiHeight() - 9 - mc.font.lineHeight - 2 - 11;
		for (int i = 0; i < 10; i++) {
			int x = 6 + i * 8;
			g.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_CONTAINER, x, y, 9, 9);
			if (i * 2 + 1 < halves) {
				g.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_FULL, x, y, 9, 9);
			} else if (i * 2 + 1 == halves) {
				g.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_HALF, x, y, 9, 9);
			}
		}
	}

	/** 倒れている間の案内。画面の中央下（アクションバーより上）に、バニラの文字（影付き）で。 */
	private static void downed(GuiGraphicsExtractor g) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || hidden(mc) || !Rescue.isDowned(p)) return;
		int y = g.guiHeight() - 96;
		if (Backpacks.canSelfTreat(p)) {
			centered(g, mc.font, Component.translatable("everest.ui.downed.self"), y, UiModel.WHITE);
			centered(g, mc.font, Component.translatable("everest.ui.downed.key", Component.keybind("key.inventory")), y + 12, UiModel.GRAY);
		} else {
			centered(g, mc.font, Component.translatable("everest.ui.downed.wait"), y, UiModel.WHITE);
		}
	}

	private static void centered(GuiGraphicsExtractor g, Font font, Component c, int y, int color) {
		g.text(font, c, (g.guiWidth() - font.width(c)) / 2, y, color, true);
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
