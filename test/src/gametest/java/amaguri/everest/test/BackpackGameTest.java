package amaguri.everest.test;

import amaguri.everest.pack.BackpackBlock;
import amaguri.everest.pack.BackpackBlockEntity;
import amaguri.everest.pack.BackpackMenu;
import amaguri.everest.pack.Backpacks;
import amaguri.everest.pack.PackColors;
import amaguri.everest.pack.PackContents;
import amaguri.everest.pack.Restrictions;
import com.mojang.serialization.DataResult;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

/**
 * W12（リュックと持ち物制限）の gametest。
 * テストの世界はエベレストの次元ではないので、制限の判定は inEverest を引数で渡せる関数で確かめる。
 */
public class BackpackGameTest {
	private static void check(boolean ok, String msg) {
		if (!ok) {
			throw new AssertionError(msg);
		}
	}

	private static ServerPlayer survivor(GameTestHelper helper, GameType mode) {
		ServerPlayer p = helper.makeMockServerPlayerInLevel();
		p.setGameMode(mode);
		p.getInventory().clearContent();
		return p;
	}

	private static int countItems(ServerLevel level, ServerPlayer p) {
		return level.getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(4.0)).size();
	}

	/** 初期の中身: 6 マス、登録済みの初期アイテムが先頭から順に入り、背負っていて、色がつく。 */
	@GameTest
	public void starterKit(GameTestHelper helper) {
		ServerPlayer p = survivor(helper, GameType.SURVIVAL);
		Backpacks.giveStarterKit(p);
		check(Backpacks.isWorn(p), "初期は背負っている");
		PackContents c = Backpacks.contentsOf(p);
		check(c.getContainerSize() == 6, "中身は 6 マス");
		int expected = 0;
		for (String name : Backpacks.STARTER_ITEMS) {
			var item = BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("everest", name));
			if (item.isPresent()) {
				check(c.getItem(expected).is(item.get()), "スロット " + expected + " は " + name);
				expected++;
			}
		}
		check(expected >= 1, "初期アイテム（gas_burner・kocher・tent・first_aid_kit）が 1 つも登録されていない");
		for (int i = expected; i < 6; i++) {
			check(c.getItem(i).isEmpty(), "残りは空: " + i);
		}
		check(p.hasAttached(Backpacks.COLOR), "色が割り当てられる");
		helper.succeed();
	}

	/** 永続化: 中身はコーデックを往復しても同じ。 */
	@GameTest
	public void contentsRoundTrip(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		PackContents c = new PackContents();
		c.setItem(0, new ItemStack(Items.COBBLESTONE, 17));
		c.setItem(4, new ItemStack(Items.APPLE, 3));
		var ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
		DataResult<Tag> enc = PackContents.CODEC.encodeStart(ops, c);
		Tag tag = enc.getOrThrow();
		PackContents back = PackContents.CODEC.parse(ops, tag).getOrThrow();
		check(ItemStack.matches(back.getItem(0), c.getItem(0)), "スロット 0");
		check(ItemStack.matches(back.getItem(4), c.getItem(4)), "スロット 4");
		check(back.getItem(1).isEmpty() && back.getItem(5).isEmpty(), "空のマスは空");
		helper.succeed();
	}

	/** 背負ったままでは自分では開けない。仲間は背中側（相手の向きとの角度差 90° 以内）からだけ開ける。 */
	@GameTest
	public void cannotOpenOwnWhileWorn(GameTestHelper helper) {
		ServerPlayer a = survivor(helper, GameType.SURVIVAL);
		ServerPlayer b = survivor(helper, GameType.SURVIVAL);
		Backpacks.giveStarterKit(a);
		Backpacks.giveStarterKit(b);
		check(!Backpacks.canOpenWorn(a, a), "自分のは開けない");
		// 向き: yaw 0 は南向き（+z）。背中側は北（-z）
		check(Backpacks.isBehind(0, 0, 0f, 0, -2), "真後ろは開ける");
		check(Backpacks.isBehind(0, 0, 0f, 1.9, -1), "斜め後ろは開ける");
		check(Backpacks.isBehind(0, 0, 0f, 2, 0), "真横（90°ちょうど）は開ける");
		check(!Backpacks.isBehind(0, 0, 0f, 0, 2), "正面は開けない");
		check(!Backpacks.isBehind(0, 0, 0f, 1, 1), "斜め前は開けない");
		check(Backpacks.isBehind(0, 0, 90f, 2, 0), "西向き(yaw 90)の背中は東");
		check(!Backpacks.isBehind(0, 0, 90f, -2, 0), "西向き(yaw 90)の正面は西");
		// 実際のプレイヤー: b の後ろに a を置く
		b.setPos(10, 70, 10);
		b.yBodyRot = 0f;
		a.setPos(10, 70, 8);
		check(Backpacks.canOpenWorn(a, b), "b の背中側の a は開ける");
		a.setPos(10, 70, 12);
		check(!Backpacks.canOpenWorn(a, b), "b の正面の a は開けない");
		a.setAttached(Backpacks.WORN, false);
		b.setAttached(Backpacks.WORN, false);
		a.setPos(10, 70, 8);
		check(!Backpacks.canOpenWorn(a, b), "背負っていない相手のリュックは背中から開けない");
		helper.succeed();
	}

	/** 地面に下ろす → 誰でも開ける → 他人は背負い直せない → 本人だけ背負い直せる。中身は保たれる。 */
	@GameTest
	public void putDownOpenAndPickUp(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerPlayer owner = survivor(helper, GameType.SURVIVAL);
		ServerPlayer other = survivor(helper, GameType.SURVIVAL);
		Backpacks.giveStarterKit(owner);
		ItemStack marker = new ItemStack(Items.DIAMOND, 5);
		Backpacks.contentsOf(owner).setItem(5, marker.copy());
		DyeColor color = Backpacks.colorOf(owner);
		BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
		level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
		owner.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);

		check(Backpacks.putDown(owner, pos, Direction.NORTH), "下ろせる");
		check(!Backpacks.isWorn(owner), "下ろしたら背負っていない");
		check(Backpacks.contentsOf(owner).isEmpty(), "背負い用の中身は空");
		check(level.getBlockState(pos).getBlock() instanceof BackpackBlock, "リュックのブロックがある");
		check(level.getBlockState(pos).getValue(BackpackBlock.COLOR) == color, "ブロックの色は持ち主の色");
		check(level.getBlockState(pos).getValue(BackpackBlock.FACING) == Direction.NORTH, "向き");
		BackpackBlockEntity be = (BackpackBlockEntity) level.getBlockEntity(pos);
		check(be != null && owner.getUUID().equals(be.owner()), "持ち主");
		check(ItemStack.matches(be.contents().getItem(5), marker), "中身が移っている");
		check(!Backpacks.putDown(owner, pos, Direction.NORTH), "背負っていなければ下ろせない");

		// 誰でも開ける（メニューの中身はリュックそのもの）
		BackpackMenu menu = new BackpackMenu(7, other.getInventory(), be.contents(), p -> true, color.getId());
		check(menu.slots.size() == 8, "リュック 6 ＋ 手 2");
		check(menu.getSlot(6).getContainerSlot() == Restrictions.LEFT_HAND, "手の左のマスはオフハンド");
		check(menu.getSlot(7).getContainerSlot() == Restrictions.RIGHT_HAND, "手の右のマスはホットバー 0");
		check(ItemStack.matches(menu.getSlot(5).getItem(), marker), "メニューにリュックの中身が見える");

		// 他人は背負い直せない
		check(!Backpacks.pickUp(other, pos), "他人は背負い直せない");
		check(level.getBlockState(pos).getBlock() instanceof BackpackBlock, "他人が試してもリュックは残る");
		// 下ろした本人だけ
		check(Backpacks.pickUp(owner, pos), "本人は背負い直せる");
		check(Backpacks.isWorn(owner), "背負っている");
		check(level.getBlockState(pos).isAir(), "ブロックは消える");
		check(ItemStack.matches(Backpacks.contentsOf(owner).getItem(5), marker), "中身は戻る");
		check(!Backpacks.pickUp(owner, pos), "背負っている間は背負えない");
		helper.succeed();
	}

	/** メニュー: シフトクリックで 手⇔リュック の出し入れができる。 */
	@GameTest
	public void menuMovesBetweenHandAndPack(GameTestHelper helper) {
		ServerPlayer p = survivor(helper, GameType.SURVIVAL);
		PackContents pack = new PackContents();
		Inventory inv = p.getInventory();
		BackpackMenu menu = new BackpackMenu(3, inv, pack, x -> true, 0);
		inv.setItem(Restrictions.LEFT_HAND, new ItemStack(Items.STONE, 4));
		menu.quickMoveStack(p, 6);
		check(inv.getItem(Restrictions.LEFT_HAND).isEmpty(), "左手から出る");
		check(pack.getItem(0).is(Items.STONE) && pack.getItem(0).getCount() == 4, "リュックの先頭に入る");
		menu.quickMoveStack(p, 0);
		check(pack.getItem(0).isEmpty(), "リュックから出る");
		check(inv.getItem(0).is(Items.STONE), "右手が先に埋まる");
		check(inv.getItem(Restrictions.LEFT_HAND).isEmpty(), "左手は空のまま");
		// 数字キーの入れ替えは、手以外のマスへは効かない
		menu.clicked(7, 3, ContainerInput.SWAP, p);
		check(inv.getItem(0).is(Items.STONE) && inv.getItem(3).isEmpty(), "数字キーで手から出ない");
		helper.succeed();
	}

	/** 持ち物制限: 手以外のマスには入れない（入ってしまっても手へ戻す／足元に落とす）。 */
	@GameTest
	public void handsOnlyInEverest(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerPlayer p = survivor(helper, GameType.SURVIVAL);
		p.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 2, 2.5)));
		Inventory inv = p.getInventory();
		check(Restrictions.applies(true, false), "エベレストのサバイバルは制限");
		// 手が空いていれば、バニラの add でも手（0, 1）へ入る
		check(inv.add(new ItemStack(Items.STONE, 3)), "拾える");
		check(inv.getItem(0).is(Items.STONE), "右手に入る");
		check(inv.add(new ItemStack(Items.DIRT, 2)), "拾える");
		Restrictions.enforce(p); // バニラは 1 番へ入れるので、見張りが左手へ移す
		check(inv.getItem(1).isEmpty() && inv.getItem(Restrictions.LEFT_HAND).is(Items.DIRT), "2 つ目は左手に入る");
		// 手がふさがっていれば拾わせない
		ItemEntity ie = new ItemEntity(level, p.getX(), p.getY(), p.getZ(), new ItemStack(Items.APPLE, 1));
		ie.setNoPickUpDelay();
		level.addFreshEntity(ie);
		check(!ie.hasPickUpDelay(), "前提: 拾い遅延なし");
		check(!Restrictions.handCanAccept(inv, ie.getItem()), "手がふさがっている");
		check(Restrictions.guardPickups(p) >= 1, "拾えないアイテムを見張る");
		check(ie.hasPickUpDelay(), "拾い遅延がかかる（拾わない）");
		// それでも手以外のマスに入ってしまったら戻す（手がふさがっているので足元に落ちる）
		int before = countItems(level, p);
		inv.setItem(5, new ItemStack(Items.COAL, 2));
		inv.setItem(20, new ItemStack(Items.IRON_INGOT, 1));
		inv.setSelectedSlot(6);
		Restrictions.enforce(p);
		check(inv.getItem(5).isEmpty() && inv.getItem(20).isEmpty(), "手以外のマスは空にされる");
		check(inv.getSelectedSlot() == 0, "選ぶマスは 0 に固定");
		check(countItems(level, p) == before + 2, "手がふさがっているので落ちる");
		// 手が空けば、手へ移る
		inv.setItem(Restrictions.LEFT_HAND, ItemStack.EMPTY);
		inv.setItem(7, new ItemStack(Items.COAL, 2));
		Restrictions.enforce(p);
		check(inv.getItem(7).isEmpty() && inv.getItem(Restrictions.LEFT_HAND).is(Items.COAL), "手が空いていれば手へ移る");
		// 手が空いていれば拾える（見張りは遅延をかけない）
		inv.setItem(Restrictions.LEFT_HAND, ItemStack.EMPTY);
		ItemEntity ie2 = new ItemEntity(level, p.getX(), p.getY(), p.getZ(), new ItemStack(Items.APPLE, 1));
		ie2.setNoPickUpDelay();
		level.addFreshEntity(ie2);
		Restrictions.guardPickups(p);
		check(!ie2.hasPickUpDelay(), "手が空いていれば拾える");
		helper.succeed();
	}

	/** クリエ・スペクテイターと、エベレスト以外の次元は制限なし。 */
	@GameTest
	public void creativeIsUnrestricted(GameTestHelper helper) {
		check(!Restrictions.applies(true, true), "クリエ・スペクテイターは制限なし");
		check(!Restrictions.applies(false, false), "エベレスト以外は制限なし");
		ServerPlayer c = survivor(helper, GameType.CREATIVE);
		c.getInventory().setItem(5, new ItemStack(Items.STONE, 9));
		c.getInventory().setItem(30, new ItemStack(Items.DIRT, 9));
		c.getInventory().setSelectedSlot(6);
		Restrictions.tick(c, true);
		check(c.getInventory().getItem(5).is(Items.STONE), "クリエは手以外のマスも使える");
		check(c.getInventory().getItem(30).is(Items.DIRT), "メインインベントリも使える");
		check(c.getInventory().getSelectedSlot() == 6, "選ぶマスも自由");
		ServerPlayer s = survivor(helper, GameType.SURVIVAL);
		s.getInventory().setItem(5, new ItemStack(Items.STONE, 9));
		Restrictions.tick(s, false, false);
		check(s.getInventory().getItem(5).is(Items.STONE), "エベレスト以外の次元では制限なし");
		Restrictions.tick(s, true, false); // モックはクリエ固定なのでサバイバル扱いを引数で渡す
		check(s.getInventory().getItem(5).isEmpty(), "エベレストでは制限");
		helper.succeed();
	}

	/** 色: 16 色の名前、被らない自動割り当て、全部使われていれば最も少ない色。 */
	@GameTest
	public void colors(GameTestHelper helper) {
		check(PackColors.names().size() == 16, "16 色");
		check(PackColors.names().contains("light_blue") && PackColors.names().contains("magenta"), "染料と同じ英語 ID");
		UUID id = UUID.fromString("12345678-1234-1234-1234-123456789abc");
		List<DyeColor> used = new ArrayList<>();
		for (int i = 0; i < 16; i++) {
			DyeColor c = PackColors.pick(used, id);
			check(!used.contains(c), "被らない色: " + i + " 人目 " + c);
			used.add(c);
		}
		check(used.size() == 16, "16 人まで被らない");
		DyeColor next = PackColors.pick(used, id);
		used.add(DyeColor.RED);
		DyeColor next2 = PackColors.pick(used, id);
		check(next2 != DyeColor.RED, "全部使われていても、いちばん少ない色（赤は 2 人目なので避ける）");
		check(next != null, "17 人目も決まる");
		ServerPlayer p = survivor(helper, GameType.SURVIVAL);
		p.setAttached(Backpacks.COLOR, DyeColor.PURPLE);
		check(Backpacks.colorOf(p) == DyeColor.PURPLE, "色を変えられる");
		helper.succeed();
	}
}
