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
 * リュック画面（仮のバニラ風）。W13 が見た目を差し替える対象はこのクラスだけ。
 * スロットの位置は BackpackLayout（共通）、中身の出し入れはバニラのメニュー操作（独自 payload なし）なので、
 * 画面は「背景と文字を描く」ことだけをする。
 */
public final class BackpackScreen extends AbstractContainerScreen<BackpackMenu> {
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
		// バニラ風の灰色のパネル（縁は黒でなく濃い灰）
		g.fill(x, y, x + w, y + h, 0xFF555555);
		g.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0xFFC6C6C6);
		// リュックの色の帯
		DyeColor color = DyeColor.byId(menu.colorId());
		g.fill(x + 2, y + 2, x + w - 2, y + 5, 0xFF000000 | color.getTextureDiffuseColor());
		g.text(font, title, x + BackpackLayout.TITLE_X, y + BackpackLayout.TITLE_Y, 0xFF404040, false);
		g.text(font, Component.translatable("everest.pack.hands"), x + BackpackLayout.HANDS_LABEL_X, y + BackpackLayout.HANDS_LABEL_Y, 0xFF404040, false);
		for (Slot s : menu.slots) {
			g.fill(x + s.x - 1, y + s.y - 1, x + s.x + 17, y + s.y + 17, 0xFF373737);
			g.fill(x + s.x, y + s.y, x + s.x + 16, y + s.y + 16, 0xFF8B8B8B);
		}
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		// 文字は extractBackground で描くので、バニラのラベル（持ち物の見出し）は出さない
	}
}
