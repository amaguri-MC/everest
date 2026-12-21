package amaguri.everest.pack;

import java.util.function.Predicate;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * リュックのメニュー。スロット 0〜5 がリュック、6〜7 が自分の手（ホットバーの 0 と 1）。
 * サーバー側はリュックの Container（持ち主の attachment か置いたブロック）を直接渡す。クライアント側は空の SimpleContainer で、
 * 中身はバニラのメニュー同期で届く。独自の payload は使わない。
 */
public final class BackpackMenu extends AbstractContainerMenu {
	public static final int PACK_SLOTS = PackContents.SIZE;
	public static final int HAND_SLOTS = 2;

	private final Container pack;
	private final Predicate<Player> stillValid;
	/** リュックの色（染料の id）。画面の飾り用。クライアントはメニュー開始時のデータで受け取る。 */
	private final int colorId;

	/** クライアント側（MenuType の factory から）。 */
	public BackpackMenu(int containerId, Inventory inventory, int colorId) {
		this(containerId, inventory, new SimpleContainer(PACK_SLOTS), p -> true, colorId);
	}

	/** サーバー側。 */
	public BackpackMenu(int containerId, Inventory inventory, Container pack, Predicate<Player> stillValid, int colorId) {
		super(Backpacks.MENU, containerId);
		checkContainerSize(pack, PACK_SLOTS);
		this.pack = pack;
		this.stillValid = stillValid;
		this.colorId = colorId;
		for (int i = 0; i < PACK_SLOTS; i++) {
			addSlot(new Slot(pack, i, BackpackLayout.packX(i), BackpackLayout.packY(i)));
		}
		for (int i = 0; i < HAND_SLOTS; i++) {
			addSlot(new Slot(inventory, i, BackpackLayout.handX(i), BackpackLayout.handY(i)));
		}
	}

	public int colorId() {
		return colorId;
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		Slot slot = slots.get(index);
		if (slot == null || !slot.hasItem()) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = slot.getItem();
		ItemStack copy = stack.copy();
		boolean moved;
		if (index < PACK_SLOTS) {
			moved = moveItemStackTo(stack, PACK_SLOTS, PACK_SLOTS + HAND_SLOTS, false);
		} else {
			moved = moveItemStackTo(stack, 0, PACK_SLOTS, false);
		}
		if (!moved) {
			return ItemStack.EMPTY;
		}
		if (stack.isEmpty()) {
			slot.setByPlayer(ItemStack.EMPTY);
		} else {
			slot.setChanged();
		}
		return copy;
	}

	@Override
	public boolean stillValid(Player player) {
		return stillValid.test(player);
	}
}
