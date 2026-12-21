package amaguri.everest.pack;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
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
 * 持ち物制限。エベレスト型の次元でサバイバル／アドベンチャーのとき、使える持ち物は両手の 2 マス（右手＝ホットバー 0、左手＝オフハンド）だけ。
 * 選択スロットは 0 に固定。ほかのマス（ホットバー 1〜8・メインインベントリ・防具）に入ったものは手かリュック代わりの足元へ戻す。
 * 拾うアイテムは、手に入る空きがなければ拾わせない（拾い遅延をかけ続ける）。
 * ミックスインは使わず、サーバーの毎 tick の見張りで実現している。
 */
public final class Restrictions {
	private Restrictions() {}

	/** 右手（メインハンド）のインベントリ番号。選択スロットはここに固定する。 */
	public static final int RIGHT_HAND = 0;
	/** 左手（オフハンド）のインベントリ番号。 */
	public static final int LEFT_HAND = Inventory.SLOT_OFFHAND;

	public static boolean isHand(int slot) {
		return slot == RIGHT_HAND || slot == LEFT_HAND;
	}

	/** 手のマス。右手が先（物はこの順に入る）。 */
	private static int[] hands() {
		return new int[] {RIGHT_HAND, LEFT_HAND};
	}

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
		for (int i : hands()) {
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
	 * 手以外のマスに入っているものを手へ移す（右手優先）。手が埋まっていたら足元に落とす（拾い遅延つき）。移した／落とした個数を返す。
	 * 選んでいるホットバーが 0 以外なら 0 に戻し、クライアントにも知らせる。
	 */
	public static int enforce(ServerPlayer p) {
		Inventory inv = p.getInventory();
		if (inv.getSelectedSlot() != RIGHT_HAND) {
			inv.setSelectedSlot(RIGHT_HAND);
			p.connection.send(new ClientboundSetHeldSlotPacket(RIGHT_HAND));
		}
		int moved = 0;
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack st = inv.getItem(i);
			if (isHand(i) || st.isEmpty()) {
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

	/** まず同じ物に重ね、残りを空いている手へ。どちらも右手が先。 */
	private static ItemStack intoHands(Inventory inv, ItemStack stack) {
		for (int i : hands()) {
			ItemStack cur = inv.getItem(i);
			if (!cur.isEmpty() && ItemStack.isSameItemSameComponents(cur, stack)) {
				int add = Math.min(cur.getMaxStackSize() - cur.getCount(), stack.getCount());
				if (add > 0) {
					cur.grow(add);
					stack.shrink(add);
				}
			}
		}
		for (int i : hands()) {
			if (!stack.isEmpty() && inv.getItem(i).isEmpty()) {
				inv.setItem(i, stack);
				return ItemStack.EMPTY;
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
