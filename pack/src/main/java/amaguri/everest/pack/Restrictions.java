package amaguri.everest.pack;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/**
 * 持ち物制限。エベレスト型の次元でサバイバル／アドベンチャーのとき、使える持ち物は「手」2 マス（ホットバーの 0 と 1）だけ。
 * ほかのマス（ホットバー 2〜8・メインインベントリ・防具・オフハンド）に入ったものは手かリュック代わりの足元へ戻す。
 * 拾うアイテムは、手に入る空きがなければ拾わせない（拾い遅延をかけ続ける）。
 * ミックスインは使わず、サーバーの毎 tick の見張りで実現している。
 */
public final class Restrictions {
	private Restrictions() {}

	public static final int HAND_SLOTS = 2;
	/** プリセットでは地上界が「型だけ」エベレストになるので、次元の型で判定する。 */
	public static boolean isEverest(Level level) {
		return level.dimensionTypeRegistration().is(ResourceKey.create(Registries.DIMENSION_TYPE,
				net.minecraft.resources.Identifier.fromNamespaceAndPath("everest", "everest")));
	}

	public static final ResourceKey<Level> EVEREST = ResourceKey.create(Registries.DIMENSION,
		Identifier.fromNamespaceAndPath("everest", "everest"));

	/** 制限がかかるか。クリエ・スペクテイター（OP の作業）はふつうどおり。 */
	public static boolean applies(boolean inEverest, boolean creativeOrSpectator) {
		return inEverest && !creativeOrSpectator;
	}

	public static boolean applies(ServerPlayer p) {
		return applies(isEverest(p.level()), p.isCreative() || p.isSpectator());
	}

	/** 手の 2 マスのどちらかに、この stack を（一部でも）入れられるか。 */
	public static boolean handCanAccept(Inventory inv, ItemStack stack) {
		for (int i = 0; i < HAND_SLOTS; i++) {
			ItemStack cur = inv.getItem(i);
			if (cur.isEmpty()) {
				return true;
			}
			if (ItemStack.isSameItemSameComponents(cur, stack) && cur.getCount() < cur.getMaxStackSize()) {
				return true;
			}
		}
		return false;
	}

	/** 拾えないアイテムに拾い遅延をかける。かけた個数を返す。毎 tick（プレイヤー処理の前）に呼ぶ。 */
	public static int guardPickups(ServerPlayer p) {
		ServerLevel level = p.level();
		Inventory inv = p.getInventory();
		AABB box = p.getBoundingBox().inflate(1.5, 1.0, 1.5);
		int n = 0;
		for (ItemEntity ie : level.getEntitiesOfClass(ItemEntity.class, box)) {
			if (!handCanAccept(inv, ie.getItem())) {
				ie.setPickUpDelay(10);
				n++;
			}
		}
		return n;
	}

	/**
	 * 手以外のマスに入っているものを手へ移す。手が埋まっていたら足元に落とす（拾い遅延つき）。移した／落とした個数を返す。
	 * 選んでいるホットバーが 0・1 以外なら 0 に戻す。
	 */
	public static int enforce(ServerPlayer p) {
		Inventory inv = p.getInventory();
		if (inv.getSelectedSlot() >= HAND_SLOTS) {
			inv.setSelectedSlot(0);
		}
		int moved = 0;
		for (int i = HAND_SLOTS; i < inv.getContainerSize(); i++) {
			ItemStack st = inv.getItem(i);
			if (st.isEmpty()) {
				continue;
			}
			inv.setItem(i, ItemStack.EMPTY);
			ItemStack rest = intoHands(inv, st.copy());
			if (!rest.isEmpty()) {
				dropAtFeet(p, rest);
			}
			moved++;
		}
		return moved;
	}

	private static ItemStack intoHands(Inventory inv, ItemStack stack) {
		for (int i = 0; i < HAND_SLOTS && !stack.isEmpty(); i++) {
			ItemStack cur = inv.getItem(i);
			if (cur.isEmpty()) {
				inv.setItem(i, stack);
				return ItemStack.EMPTY;
			}
			if (ItemStack.isSameItemSameComponents(cur, stack)) {
				int room = cur.getMaxStackSize() - cur.getCount();
				int add = Math.min(room, stack.getCount());
				if (add > 0) {
					cur.grow(add);
					stack.shrink(add);
				}
			}
		}
		return stack;
	}

	private static void dropAtFeet(ServerPlayer p, ItemStack stack) {
		ItemEntity ie = new ItemEntity(p.level(), p.getX(), p.getY() + 0.5, p.getZ(), stack);
		ie.setPickUpDelay(40);
		p.level().addFreshEntity(ie);
	}

	/** 1 人ぶんの毎 tick の処理。inEverest はテストから差し替えられるように引数にしてある。 */
	public static void tick(ServerPlayer p, boolean inEverest) {
		tick(p, inEverest, p.isCreative() || p.isSpectator());
	}

	/** テスト用: gametest のモックプレイヤーはクリエ固定なので、免除かどうかも引数で渡せる。 */
	public static void tick(ServerPlayer p, boolean inEverest, boolean exempt) {
		if (applies(inEverest, exempt)) {
			guardPickups(p);
			enforce(p);
		}
	}

	public static void tick(ServerPlayer p) {
		tick(p, isEverest(p.level()));
	}
}
