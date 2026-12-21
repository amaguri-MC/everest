package amaguri.everest.body;

/** javac -d /tmp/bt body/src/main/java/amaguri/everest/body/BodyModel.java body/selftest/amaguri/everest/body/BodyModelSelfTest.java && java -cp /tmp/bt amaguri.everest.body.BodyModelSelfTest */
public final class BodyModelSelfTest {
	static int fails = 0;

	static void check(boolean ok, String msg) {
		if (!ok) {
			fails++;
			System.out.println("NG: " + msg);
		}
	}

	static boolean near(double a, double b) {
		return Math.abs(a - b) < 1e-6;
	}

	/** 満タンから 0 になるまでの分数をシミュレーションで測る。 */
	static double minutesUntilEmpty(int elev, boolean blizzard) {
		double t = 100;
		int warm = 0;
		int ticks = 0;
		while (t > 0 && ticks < 20 * 60 * 60 * 5) {
			BodyModel.Result r = BodyModel.step(t, warm, 20, elev, blizzard, false);
			t = r.temp();
			ticks += 20;
		}
		return ticks / 1200.0;
	}

	public static void main(String[] a) {
		int[] elevs = {5364, 5999, 6000, 6999, 7000, 7999, 8000, 8849};
		double[] mins = {20, 20, 14, 14, 11, 11, 8, 8};
		for (int i = 0; i < elevs.length; i++) {
			check(near(BodyModel.lossPerMinute(elevs[i], false), 100.0 / mins[i]), "loss " + elevs[i]);
			check(near(BodyModel.lossPerMinute(elevs[i], true), 200.0 / mins[i]), "blizzard loss " + elevs[i]);
			check(Math.abs(minutesUntilEmpty(elevs[i], false) - mins[i]) < 0.05, "empty " + elevs[i] + " " + minutesUntilEmpty(elevs[i], false));
			check(Math.abs(minutesUntilEmpty(elevs[i], true) - mins[i] / 2) < 0.05, "empty blizzard " + elevs[i]);
		}
		// テントの中: 冷えず +20/分
		BodyModel.Result r = BodyModel.step(30, 0, 1200, 8000, true, true);
		check(near(r.temp(), 50), "shelter +20/min: " + r.temp());
		check(near(BodyModel.step(95, 0, 1200, 8000, true, true).temp(), 100), "shelter cap");
		// スープ
		r = BodyModel.drink(20, false);
		check(near(r.temp(), 50) && r.warmTicks() == 1200, "soup +30");
		check(near(BodyModel.drink(80, false).temp(), 100), "soup cap");
		check(near(BodyModel.drink(5, true).temp(), 100), "soup in tent");
		check(BodyModel.soupHealth(4, 20, false) == 10 && BodyModel.soupHealth(18, 20, false) == 20
			&& BodyModel.soupHealth(1, 20, true) == 20, "soup health");
		r = BodyModel.step(r.temp(), r.warmTicks(), 1199, 8000, false, false);
		check(near(r.temp(), 50), "warm 59.95s no loss " + r.temp());
		r = BodyModel.step(r.temp(), r.warmTicks(), 1200, 8000, false, false);
		check(near(r.temp(), 50 - 12.5 * (1199.0 / 1200.0)), "after warm loss " + r.temp());
		// 0 で止まる
		check(near(BodyModel.step(1, 0, 20 * 600, 8848, true, false).temp(), 0), "floor 0");
		// 速度
		check(near(BodyModel.slowFraction(100), 0) && near(BodyModel.slowFraction(25.01), 0), "no slow");
		check(near(BodyModel.slowFraction(25), 0.30) && near(BodyModel.slowFraction(10.5), 0.30), "30");
		check(near(BodyModel.slowFraction(10), 0.60) && near(BodyModel.slowFraction(0.1), 0.60), "60");
		check(near(BodyModel.slowFraction(0), 0.85), "85");
		check(BodyModel.cookTicks(false, false) == 100 && BodyModel.cookTicks(true, false) == 200 && BodyModel.cookTicks(true, true) == 100, "cook");
		check(BodyModel.frostStrength(51) == 0f && BodyModel.frostStrength(50) > 0.2f && BodyModel.frostStrength(0) == 1f, "frost");
		check(BodyModel.elevationOfY(-1000.5) == 5819 && BodyModel.elevationOfY(0) == 6820, "elev");
		System.out.println(fails == 0 ? "OK" : "FAIL " + fails);
		if (fails > 0) System.exit(1);
	}
}
