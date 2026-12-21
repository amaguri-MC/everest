package amaguri.everest.pack;

import java.util.function.Predicate;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * リュックのメニュー。スロット 0〜5 がリュック、6 が左手（オフハンド）、7 が右手（ホットバー 0）。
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
		// 画面の並びどおり 左手 → 右手
		addSlot(new Slot(inventory, Restrictions.LEFT_HAND, BackpackLayout.handX(0), BackpackLayout.handY(0)));
		addSlot(new Slot(inventory, Restrictions.RIGHT_HAND, BackpackLayout.handX(1), BackpackLayout.handY(1)));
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
			moved = moveItemStackTo(stack, PACK_SLOTS, PACK_SLOTS + HAND_SLOTS, true); // 右手が先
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

	/** 数字キーでの入れ替えは、手ではないマスへ物が行くので無効（F の左手との入れ替えは使える）。 */
	@Override
	public void clicked(int slotId, int button, ContainerInput input, Player player) {
		if (input == ContainerInput.SWAP && !Restrictions.isHand(button)) {
			return;
		}
		super.clicked(slotId, button, input, player);
	}

	@Override
	public boolean stillValid(Player player) {
		return stillValid.test(player);
	}
}
