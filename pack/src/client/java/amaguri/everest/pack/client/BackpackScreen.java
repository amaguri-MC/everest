package amaguri.everest.pack.client;

import amaguri.everest.pack.BackpackLayout;
import amaguri.everest.pack.BackpackMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.DyeColor;

/**
 * リュック画面（W13: バニラのコンテナ画面の見た目）。
 * 灰色パネル #C6C6C6 と立体の縁・スロットはバニラのコンテナ背景と同じ色の並び（テクスチャを使わず fill で描くので、スプライト名の違いで崩れない）。
 * 見出しはバニラのコンテナ名と同じ灰 #404040・影なし（ディスペンサーと同じく中央寄せ）。上辺の細い線がザックの色。
 * スロットの位置は BackpackLayout（共通）。出し入れはバニラのメニュー操作（独自 payload なし）。
 */
public final class BackpackScreen extends AbstractContainerScreen<BackpackMenu> {
	private static final int BLACK = 0xFF000000;
	private static final int PANEL = 0xFFC6C6C6;
	private static final int LIGHT = 0xFFFFFFFF;
	private static final int SHADOW = 0xFF555555;
	private static final int SLOT_DARK = 0xFF373737;
	private static final int SLOT_FILL = 0xFF8B8B8B;
	private static final int LABEL = 0xFF404040;
	private static final int HINT = 0xFFAAAAAA; // バニラの灰（ChatFormatting.GRAY）

	public BackpackScreen(BackpackMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, BackpackLayout.IMAGE_W, BackpackLayout.IMAGE_H);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		super.extractBackground(g, mouseX, mouseY, partialTick);
		int x = leftPos;
		int y = topPos;
		int w = BackpackLayout.IMAGE_W;
		int h = BackpackLayout.IMAGE_H;
		panel(g, x, y, w, h);
		// 上辺の細い線: ザックの色（誰のザックか分かるように）
		DyeColor color = DyeColor.byId(menu.colorId());
		g.fill(x + 2, y + 1, x + w - 2, y + 3, BLACK | color.getTextureDiffuseColor());

		g.text(font, title, x + (w - font.width(title)) / 2, y + BackpackLayout.TITLE_Y, LABEL, false);
		handLabel(g, "everest.pack.hand.left", 0);
		handLabel(g, "everest.pack.hand.right", 1);
		for (Slot s : menu.slots) {
			slot(g, x + s.x, y + s.y);
		}
		// 操作の一言はパネルの下に、バニラの灰色の文字（影付き）で
		Component hint = Component.translatable("everest.ui.pack.hint");
		g.text(font, hint, x + (w - font.width(hint)) / 2, y + h + 4, HINT, true);
	}

	/** 手のマスの真上に「左手」「右手」。 */
	private void handLabel(GuiGraphicsExtractor g, String key, int i) {
		Component c = Component.translatable(key);
		g.text(font, c, leftPos + BackpackLayout.handX(i) + 8 - font.width(c) / 2, topPos + BackpackLayout.HANDS_LABEL_Y, LABEL, false);
	}

	/** バニラのコンテナ背景と同じ並び: 角の丸い黒の外枠、左上 2px が白、右下 2px が #555555、中が #C6C6C6。 */
	private static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, PANEL);
		g.fill(x + 2, y + 1, x + w - 3, y + 3, LIGHT);
		g.fill(x + 1, y + 2, x + 3, y + h - 3, LIGHT);
		g.fill(x + 3, y + h - 3, x + w - 2, y + h - 1, SHADOW);
		g.fill(x + w - 3, y + 3, x + w - 1, y + h - 2, SHADOW);
		g.fill(x + 2, y, x + w - 2, y + 1, BLACK);
		g.fill(x + 2, y + h - 1, x + w - 2, y + h, BLACK);
		g.fill(x, y + 2, x + 1, y + h - 2, BLACK);
		g.fill(x + w - 1, y + 2, x + w, y + h - 2, BLACK);
		g.fill(x + 1, y + 1, x + 2, y + 2, BLACK);
		g.fill(x + w - 2, y + 1, x + w - 1, y + 2, BLACK);
		g.fill(x + 1, y + h - 2, x + 2, y + h - 1, BLACK);
		g.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, BLACK);
	}

	/** バニラのスロット（18×18）: 左上の辺が #373737、右下の辺が白、中が #8B8B8B。(sx, sy) は品物の位置。 */
	private static void slot(GuiGraphicsExtractor g, int sx, int sy) {
		g.fill(sx - 1, sy - 1, sx + 17, sy + 17, SLOT_FILL);
		g.fill(sx - 1, sy - 1, sx + 16, sy, SLOT_DARK);
		g.fill(sx - 1, sy - 1, sx, sy + 16, SLOT_DARK);
		g.fill(sx, sy + 16, sx + 17, sy + 17, LIGHT);
		g.fill(sx + 16, sy, sx + 17, sy + 17, LIGHT);
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		// 文字は extractBackground で描く。バニラの「持ち物」の見出しは出さない
	}
}
