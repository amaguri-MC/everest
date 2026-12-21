package amaguri.everest.pack;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.NonNullList;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** リュックの中身（6 マス）。プレイヤーの attachment と、置いたリュックのブロックエンティティが持つ。 */
public final class PackContents implements Container {
	public static final int SIZE = 6;
	public static final Codec<PackContents> CODEC = ItemStack.OPTIONAL_CODEC.listOf()
		.xmap(PackContents::fromList, PackContents::toList);

	private final NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
	private final Runnable onChanged;

	public PackContents() {
		this(() -> {});
	}

	public PackContents(Runnable onChanged) {
		this.onChanged = onChanged;
	}

	private static PackContents fromList(List<ItemStack> list) {
		PackContents c = new PackContents();
		for (int i = 0; i < SIZE && i < list.size(); i++) {
			c.items.set(i, list.get(i));
		}
		return c;
	}

	private List<ItemStack> toList() {
		return new ArrayList<>(items);
	}

	/** 他の中身をコピーする（スタックは複製）。 */
	public void copyFrom(PackContents other) {
		for (int i = 0; i < SIZE; i++) {
			items.set(i, other.items.get(i).copy());
		}
		setChanged();
	}

	@Override
	public int getContainerSize() {
		return SIZE;
	}

	@Override
	public boolean isEmpty() {
		for (ItemStack s : items) {
			if (!s.isEmpty()) {
				return false;
			}
		}
		return true;
	}

	@Override
	public ItemStack getItem(int slot) {
		return items.get(slot);
	}

	@Override
	public ItemStack removeItem(int slot, int amount) {
		ItemStack r = ContainerHelper.removeItem(items, slot, amount);
		if (!r.isEmpty()) {
			setChanged();
		}
		return r;
	}

	@Override
	public ItemStack removeItemNoUpdate(int slot) {
		return ContainerHelper.takeItem(items, slot);
	}

	@Override
	public void setItem(int slot, ItemStack stack) {
		items.set(slot, stack);
		setChanged();
	}

	@Override
	public void setChanged() {
		onChanged.run();
	}

	@Override
	public boolean stillValid(Player player) {
		return true;
	}

	@Override
	public void clearContent() {
		items.clear();
		setChanged();
	}
}
