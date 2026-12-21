package amaguri.everest.test;

import amaguri.everest.body.BodyModel;
import amaguri.everest.body.BodyTemp;
import amaguri.everest.rescue.ModRescue;
import amaguri.everest.rescue.Rescue;
import amaguri.everest.rescue.RescueRules;
import java.util.List;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * W16（倒れる・応急キット・回復）の gametest。
 * モックプレイヤーはクリエ固定で、テストの世界はエベレストの次元ではないので forceForTest を使う。
 * 人数と生きている人数は Rescue.Census で渡す。
 */
public class RescueGameTest {
	private static final Rescue.Census SOLO = new Rescue.Census(1, 0);
	private static final Rescue.Census MULTI = new Rescue.Census(2, 1);
	private static final Rescue.Census WIPE = new Rescue.Census(2, 0);

	private static void check(boolean ok, String msg) {
		if (!ok) {
			throw new AssertionError(msg);
		}
	}

	private static ServerPlayer player(GameTestHelper helper, double x) {
		ServerPlayer p = helper.makeMockServerPlayerInLevel();
		p.getInventory().clearContent();
		p.getInventory().setSelectedSlot(0);
		Vec3 at = helper.absoluteVec(new Vec3(x, 2, 1.5));
		p.snapTo(at.x, at.y, at.z);
		Rescue.forceForTest(p, true);
		return p;
	}

	private static void giveKit(ServerPlayer p) {
		p.getInventory().setItem(0, new ItemStack(ModRescue.FIRST_AID_KIT));
	}

	private static void cleanUp(ServerPlayer... players) {
		for (ServerPlayer p : players) {
			Rescue.revive(p);
			Rescue.forceForTest(p, false);
		}
	}

	private static void treat(ServerPlayer rescuer, Rescue.Census census, int ticks) {
		for (int i = 0; i < ticks; i++) {
			Rescue.tickTreatment(rescuer, census);
		}
	}

	/** 致死ダメージで倒れる: 死なない・持ち物そのまま・這う姿勢。 */
	@GameTest
	public void lethalDamageDowns(GameTestHelper helper) {
		ServerPlayer p = player(helper, 1.5);
		p.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 3));
		p.setHealth(0.0F);
		boolean dies = ServerLivingEntityEvents.ALLOW_DEATH.invoker()
			.allowDeath(p, helper.getLevel().damageSources().fall(), 100.0F);
		check(!dies, "死なない");
		check(Rescue.isDowned(p), "倒れる");
		check(p.isAlive() && p.getHealth() == RescueRules.DOWNED_HEALTH, "体力: " + p.getHealth());
		check(p.getPose() == Pose.SWIMMING, "這う姿勢");
		check(p.getInventory().getItem(0).is(Items.DIAMOND) && p.getInventory().getItem(0).getCount() == 3, "持ち物そのまま");
		check(!ServerLivingEntityEvents.ALLOW_DAMAGE.invoker()
			.allowDamage(p, helper.getLevel().damageSources().fall(), 5.0F), "倒れている間は追加ダメージなし");
		check(ServerLivingEntityEvents.ALLOW_DEATH.invoker()
			.allowDeath(p, helper.getLevel().damageSources().genericKill(), 100.0F), "/kill は通す");
		cleanUp(p);
		helper.succeed();
	}

	/** ソロは自分で手当てして復活。キットは減らない。 */
	@GameTest
	public void soloTreatsSelf(GameTestHelper helper) {
		ServerPlayer p = player(helper, 1.5);
		Rescue.down(p);
		check(!Rescue.startTreatment(p, p, SOLO), "キットが無ければ始められない");
		giveKit(p);
		check(Rescue.startTreatment(p, p, SOLO), "手当てが始まる");
		treat(p, SOLO, RescueRules.TREAT_TICKS - 1);
		check(Rescue.isDowned(p), "3 秒たつまでは倒れたまま");
		treat(p, SOLO, 1);
		check(!Rescue.isDowned(p), "復活");
		check(p.getHealth() == RescueRules.REVIVE_HEALTH, "復活時の体力: " + p.getHealth());
		check(p.getInventory().getItem(0).is(ModRescue.FIRST_AID_KIT), "キットは消費しない");
		cleanUp(p);
		helper.succeed();
	}

	/** マルチは自分では手当てできず、仲間が手当てすると復活。 */
	@GameTest
	public void multiNeedsAFriend(GameTestHelper helper) {
		ServerPlayer down = player(helper, 1.5);
		ServerPlayer friend = player(helper, 3.0);
		Rescue.down(down);
		giveKit(down);
		check(!Rescue.startTreatment(down, down, MULTI), "仲間が生きていれば自分ではできない");
		giveKit(friend);
		check(Rescue.startTreatment(friend, down, MULTI), "仲間の手当てが始まる");
		treat(friend, MULTI, RescueRules.TREAT_TICKS);
		check(!Rescue.isDowned(down) && down.getHealth() == RescueRules.REVIVE_HEALTH, "復活");
		cleanUp(down, friend);
		helper.succeed();
	}

	/** 手当て中に動く・離れると中止。 */
	@GameTest
	public void movingCancelsTreatment(GameTestHelper helper) {
		ServerPlayer down = player(helper, 1.5);
		ServerPlayer friend = player(helper, 3.0);
		Rescue.down(down);
		giveKit(friend);
		check(Rescue.startTreatment(friend, down, MULTI), "始まる");
		treat(friend, MULTI, 20);
		friend.snapTo(friend.getX() + 10, friend.getY(), friend.getZ());
		treat(friend, MULTI, 1);
		check(!Rescue.isTreating(friend), "中止");
		treat(friend, MULTI, RescueRules.TREAT_TICKS);
		check(Rescue.isDowned(down), "倒れたまま");
		check(!Rescue.startTreatment(friend, down, MULTI), "遠くからは始められない");
		cleanUp(down, friend);
		helper.succeed();
	}

	/** マルチで全滅したら、倒れた本人が自分で手当てできる。 */
	@GameTest
	public void wipeAllowsSelfTreatment(GameTestHelper helper) {
		ServerPlayer a = player(helper, 1.5);
		ServerPlayer b = player(helper, 3.0);
		List<ServerPlayer> both = List.of(a, b);
		check(Rescue.census(both).equals(new Rescue.Census(2, 2)), "2 人とも生きている");
		Rescue.down(a);
		check(Rescue.census(both).equals(MULTI), "1 人倒れた");
		giveKit(a);
		check(!Rescue.startTreatment(a, a, Rescue.census(both)), "まだ自分ではできない");
		Rescue.down(b);
		check(Rescue.census(both).equals(WIPE), "全滅");
		check(RescueRules.isWipe(2, 0, 2) && !RescueRules.isWipe(1, 0, 1) && !RescueRules.isWipe(2, 1, 1), "全滅の判定");
		check(Rescue.startTreatment(a, a, Rescue.census(both)), "全滅なら自分で手当てできる");
		treat(a, WIPE, RescueRules.TREAT_TICKS);
		check(!Rescue.isDowned(a) && Rescue.isDowned(b), "自分だけ復活");
		check(Rescue.startTreatment(a, b, Rescue.census(both)), "復活した人が仲間を手当てできる");
		treat(a, Rescue.census(both), RescueRules.TREAT_TICKS);
		check(!Rescue.isDowned(b), "仲間も復活");
		cleanUp(a, b);
		helper.succeed();
	}

	/** エベレストでは自然回復なし・空腹なし。 */
	@GameTest
	public void noNaturalRegenNorHunger(GameTestHelper helper) {
		ServerPlayer p = player(helper, 1.5);
		p.setHealth(10.0F);
		p.getFoodData().setFoodLevel(20);
		p.getFoodData().setSaturation(5.0F);
		p.getFoodData().addExhaustion(10.0F);
		for (int i = 0; i < 100; i++) {
			p.getFoodData().tick(p);
		}
		check(p.getHealth() == 10.0F, "自然回復しない: " + p.getHealth());
		check(p.getFoodData().getSaturationLevel() == 5.0F, "満腹度の処理が止まっている");
		p.getFoodData().setFoodLevel(3);
		Rescue.keepFed(p);
		check(p.getFoodData().getFoodLevel() == 20, "満腹度は満タンに戻る");
		cleanUp(p);
		helper.succeed();
	}

	/** 屋外のスープは体温 +30・体力 +6、テントの中は両方満タン。 */
	@GameTest
	public void soupHealsOutdoorsAndFillsInTent(GameTestHelper helper) {
		ServerPlayer p = player(helper, 1.5);
		p.setHealth(4.0F);
		BodyTemp.set(p, 20);
		BodyTemp.drinkSoup(p, false);
		check(p.getHealth() == 10.0F && BodyTemp.get(p) == 50.0, "屋外 +6/+30: " + p.getHealth() + " " + BodyTemp.get(p));
		check(BodyTemp.warmTicks(p) == BodyModel.WARM_TICKS, "ぽかぽか");

		p.setHealth(4.0F);
		BodyTemp.set(p, 20);
		BodyTemp.drinkSoup(p, true);
		check(p.getHealth() == p.getMaxHealth() && BodyTemp.get(p) == 100.0, "テントの中は満タン");
		BodyTemp.set(p, 100);
		cleanUp(p);
		helper.succeed();
	}
}
