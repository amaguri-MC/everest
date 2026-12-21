package amaguri.everest.test;

import amaguri.everest.body.Blizzard;
import amaguri.everest.body.BodyModel;
import amaguri.everest.body.BodyTemp;
import amaguri.everest.body.GasBurnerBlock;
import amaguri.everest.body.ModBody;
import amaguri.everest.body.Soup;
import amaguri.everest.tent.Tents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.state.BlockState;

/**
 * W10（体温・吹雪・スープ）の gametest。
 * 体温の進め方は BodyTemp.step(標高・吹雪・テントの中かを指定) を使うので、テスト用の世界がエベレスト型でなくてもよい。
 * テントは W11 の Tents.isSheltered を直接呼ぶ（統合時にコンパイルされる）。
 */
public class BodyTempGameTest {
	private static void check(boolean ok, String msg) {
		if (!ok) {
			throw new AssertionError(msg);
		}
	}

	private static boolean near(double a, double b, double eps) {
		return Math.abs(a - b) <= eps;
	}

	private static void reset(ServerPlayer p, double temp) {
		BodyTemp.set(p, temp);
		p.setAttached(BodyTemp.WARM, 0);
	}

	/** 標高ごとに 1 分あたりの減りが決まった値で、満タンから 0 になるまでの時間も合う。 */
	@GameTest
	public void coolingRateByElevation(GameTestHelper helper) {
		ServerPlayer p = helper.makeMockServerPlayerInLevel();
		int[] elevs = {5364, 5999, 6000, 6500, 7000, 7500, 8000, 8700};
		double[] perMin = {5.0, 5.0, 100.0 / 14, 100.0 / 14, 100.0 / 11, 100.0 / 11, 12.5, 12.5};
		double[] minutes = {20, 20, 14, 14, 11, 11, 8, 8};
		for (int i = 0; i < elevs.length; i++) {
			reset(p, 100);
			BodyTemp.step(p, 1200, elevs[i], false, false);
			double lost = 100 - BodyTemp.get(p);
			check(near(lost, perMin[i], 0.01), "標高 " + elevs[i] + " の 1 分の減り: " + lost + " (期待 " + perMin[i] + ")");
			reset(p, 100);
			int ticks = 0;
			while (BodyTemp.get(p) > 0 && ticks < 20 * 3600) {
				BodyTemp.step(p, 20, elevs[i], false, false);
				ticks += 20;
			}
			check(near(ticks / 1200.0, minutes[i], 0.05), "標高 " + elevs[i] + " で 0 になるまで: " + ticks / 1200.0 + " 分 (期待 " + minutes[i] + ")");
		}
		check(BodyModel.elevationOfY(-1456) == 5364, "y=-1456 は BC の標高 5364m");
		helper.succeed();
	}

	/** 吹雪の中は 2 倍冷える。吹雪の状態管理（開始・停止）も確かめる。 */
	@GameTest
	public void blizzardDoublesCooling(GameTestHelper helper) {
		ServerPlayer p = helper.makeMockServerPlayerInLevel();
		for (int elev : new int[] {5400, 6500, 7500, 8500}) {
			reset(p, 100);
			BodyTemp.step(p, 1200, elev, false, false);
			double normal = 100 - BodyTemp.get(p);
			reset(p, 100);
			BodyTemp.step(p, 1200, elev, true, false);
			double storm = 100 - BodyTemp.get(p);
			check(near(storm, normal * 2, 0.01), "吹雪は 2 倍 (標高 " + elev + "): " + normal + " → " + storm);
		}
		ServerLevel level = helper.getLevel();
		check(!Blizzard.active(), "最初は吹雪でない");
		Blizzard.start(level.getServer(), 0);
		try {
			check(Blizzard.active(), "start で吹雪になる");
			check(BodyTemp.isBlizzard(level) == BodyTemp.isEverestLevel(level), "isBlizzard はエベレスト型の次元だけ true");
		} finally {
			Blizzard.stop(level.getServer());
		}
		check(!Blizzard.active(), "stop で止まる");
		helper.succeed();
	}

	/** テントの中では冷えず、毎分 +20 回復する（W11 の Tents.isSheltered を使う）。 */
	@GameTest
	public void tentStopsCoolingAndRecovers(GameTestHelper helper) {
		ServerPlayer p = helper.makeMockServerPlayerInLevel();
		boolean sheltered = Tents.isSheltered(p);
		check(!sheltered, "テントを張っていない場所では isSheltered は false");
		reset(p, 100);
		BodyTemp.step(p, 1200, 8000, false, sheltered);
		check(near(BodyTemp.get(p), 87.5, 0.01), "外では冷える: " + BodyTemp.get(p));
		// テントの中を想定: 同じ関数にテントの中=true を渡す
		reset(p, 30);
		BodyTemp.step(p, 1200 * 10, 8800, true, true);
		check(near(BodyTemp.get(p), 100, 0.001), "テントの中で吹雪でも冷えず回復: " + BodyTemp.get(p));
		reset(p, 30);
		BodyTemp.step(p, 1200, 8800, true, true);
		check(near(BodyTemp.get(p), 50, 0.001), "1 分で +20: " + BodyTemp.get(p));
		helper.succeed();
	}

	/** スープ: 屋外は +30（上限 100）、そのあと 60 秒は冷えない。調理は 5 秒、離れると中止。 */
	@GameTest
	public void soupGivesSixtyAndSixtySecondsOfWarmth(GameTestHelper helper) {
		ServerPlayer p = helper.makeMockServerPlayerInLevel();
		reset(p, 20);
		BodyTemp.drinkSoup(p);
		check(near(BodyTemp.get(p), 50, 0.001), "+30: " + BodyTemp.get(p));
		check(BodyTemp.warmTicks(p) == 1200, "ぽかぽか 60 秒: " + BodyTemp.warmTicks(p));
		BodyTemp.step(p, 1180, 8800, false, false);
		check(near(BodyTemp.get(p), 50, 0.001), "59 秒はまったく冷えない: " + BodyTemp.get(p));
		BodyTemp.step(p, 40, 8800, false, false);
		check(near(BodyTemp.get(p), 50 - 12.5 * 20 / 1200.0, 0.001), "60 秒を過ぎたら冷える: " + BodyTemp.get(p));
		reset(p, 80);
		BodyTemp.drinkSoup(p);
		check(near(BodyTemp.get(p), 100, 0.001), "上限 100: " + BodyTemp.get(p));
		check(BodyModel.cookTicks(false, false) == 100, "調理 5 秒");
		check(BodyModel.cookTicks(true, false) == 200, "吹雪の屋外は 10 秒");
		check(BodyModel.cookTicks(true, true) == 100, "吹雪でもテントの中は 5 秒");

		// ガスバーナーでの調理（置いたブロック + 5 秒 = 100 tick）
		ServerLevel level = helper.getLevel();
		BlockPos burner = helper.absolutePos(new BlockPos(2, 2, 2));
		level.setBlock(burner, ModBody.GAS_BURNER.defaultBlockState(), 3);
		p.snapTo(burner.getX() + 0.5, burner.getY(), burner.getZ() + 2.5);
		reset(p, 20);
		check(Soup.start(p, burner), "調理が始まる");
		check(level.getBlockState(burner).getValue(GasBurnerBlock.LIT), "炎がつく");
		for (int i = 0; i < 99; i++) {
			Soup.tick(p);
		}
		check(near(BodyTemp.get(p), 20, 0.001) && Soup.isCooking(p), "99 tick ではまだ飲んでいない: " + BodyTemp.get(p));
		Soup.tick(p);
		check(near(BodyTemp.get(p), 50, 0.001), "100 tick で +30: " + BodyTemp.get(p));
		check(!Soup.isCooking(p) && !level.getBlockState(burner).getValue(GasBurnerBlock.LIT), "終わったら火が消える");
		check(BodyTemp.warmTicks(p) == 1200, "飲んだあとぽかぽか");

		// 調理中に離れたら中止（体温は変わらない）
		reset(p, 20);
		check(Soup.start(p, burner), "もう一度始める");
		for (int i = 0; i < 10; i++) {
			Soup.tick(p);
		}
		p.snapTo(burner.getX() + 0.5, burner.getY(), burner.getZ() + 12.5);
		Soup.tick(p);
		check(!Soup.isCooking(p), "離れたら中止");
		check(!level.getBlockState(burner).getValue(GasBurnerBlock.LIT), "中止で火が消える");
		check(near(BodyTemp.get(p), 20, 0.001), "中止では体温が増えない: " + BodyTemp.get(p));
		level.removeBlock(burner, false);
		helper.succeed();
	}

	/** 体温 0 でも死なず、移動速度は −85%。段階（50 / 25 / 10 / 0）ごとの減りと、戻ったら元に戻ること。 */
	@GameTest
	public void zeroTempSlowsButDoesNotKill(GameTestHelper helper) {
		ServerPlayer p = helper.makeMockServerPlayerInLevel();
		AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
		AttributeInstance jump = p.getAttribute(Attributes.JUMP_STRENGTH);
		check(speed != null && jump != null, "属性がある");
		double base = speed.getBaseValue();
		double jumpBase = jump.getBaseValue();
		double[] temps = {100, 51, 50, 26, 25, 11, 10, 1, 0};
		double[] factor = {1, 1, 1, 1, 0.70, 0.70, 0.40, 0.40, 0.15};
		for (int i = 0; i < temps.length; i++) {
			BodyTemp.set(p, temps[i]);
			check(near(speed.getValue() / base, factor[i], 1e-6), "体温 " + temps[i] + " の移動速度 " + speed.getValue() / base + " (期待 " + factor[i] + ")");
		}
		check(near(jump.getValue() / jumpBase, 0.92, 1e-6), "0 ではジャンプも少し弱い（1 段は登れる）: " + jump.getValue() / jumpBase);
		float health = p.getHealth();
		reset(p, 5);
		for (int i = 0; i < 60; i++) {
			BodyTemp.step(p, 1200, 8800, true, false);
		}
		check(BodyTemp.get(p) == 0.0, "0 で止まる: " + BodyTemp.get(p));
		check(p.isAlive() && p.getHealth() == health, "死なない・ダメージなし");
		check(near(speed.getValue() / base, 0.15, 1e-6), "0 で −85%");
		BodyTemp.drinkSoup(p);
		check(near(speed.getValue() / base, 1.0, 1e-6), "体温 30 で元の速さ: " + speed.getValue() / base);
		check(!speed.hasModifier(net.minecraft.resources.Identifier.fromNamespaceAndPath("everest", "body_temp_slow")), "modifier が外れる");
		BodyTemp.set(p, 500);
		check(BodyTemp.get(p) == 100.0, "上限 100");
		BodyTemp.set(p, -3);
		check(BodyTemp.get(p) == 0.0, "下限 0");
		helper.succeed();
	}
}
