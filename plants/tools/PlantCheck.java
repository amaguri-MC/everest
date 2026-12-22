// 実データの全数検査。 javac -cp /tmp/core:<gson> -d /tmp/W4 core のPlantPlan と一緒にコンパイルして実行
import amaguri.greatwall.core.GwData;
import amaguri.greatwall.core.GwRoute;
import amaguri.greatwall.plants.PlantPlan;

import java.util.*;

public class PlantCheck {
	record C(PlantPlan.Mat m, int data) {}

	static final Map<Long, Map<Long, C>> cache = new HashMap<>();
	static final List<Long> times = new ArrayList<>();
	static long errors = 0;

	static long key(int x, int y, int z) {
		return ((long) (x + 100000) << 40) | ((long) (z + 100000) << 16) | (y + 64);
	}

	static Map<Long, C> chunk(int cx, int cz) {
		return cache.computeIfAbsent(((long) cx << 32) ^ (cz & 0xFFFFFFFFL), k -> {
			Map<Long, C> m = new HashMap<>();
			long t = System.nanoTime();
			PlantPlan.plan(cx * 16, cz * 16, cx * 16 + 15, cz * 16 + 15, (x, y, z, mat, d) -> {
				if (x >> 4 != cx || z >> 4 != cz) throw new AssertionError("範囲外");
				m.put(key(x, y, z), new C(mat, d));
			});
			times.add(System.nanoTime() - t);
			return m;
		});
	}

	static void fail(String s) {
		if (errors++ < 20) System.out.println("NG " + s);
	}

	/** 元の条件を作業用キャッシュ無しで確かめる。 */
	static void rules(int x, int y, int z, PlantPlan.Mat m) {
		GwData.Grid g = GwData.grid();
		GwRoute r = GwData.route();
		if (!g.inside(x, z) || g.border(x, z)) fail("範囲端 " + x + "," + z);
		for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (PlantPlan.wet(x + dx, z + dz)) fail("水際 " + x + "," + z + " " + m);
		if (y <= g.surfaceY(x, z)) fail("地中 " + x + "," + y + "," + z);
		GwRoute.Hit h = r.nearest(x + 0.5, z + 0.5, 8);
		if (h != null) {
			boolean skirt = r.ruin((int) Math.round(h.s())) > 0.4 && h.dist() > 4 && !m.log();
			if (!skirt) fail("壁の近く " + x + "," + z + " d=" + h.dist() + " " + m);
			if (skirt && y > g.surfaceY(x, z) + 2) fail("裾に高い物 " + x + "," + z);
		}
		for (GwRoute.Tower t : r.towers) if (Math.hypot(t.x() - x - 0.5, t.z() - z - 0.5) < 8.5 && h != null && Math.abs(t.s() - h.s()) < 40) fail("塔の近く " + x + "," + z);
	}

	public static void main(String[] a) {
		GwData.Grid g = GwData.grid();
		GwRoute r = GwData.route();
		LinkedHashSet<Long> targets = new LinkedHashSet<>();
		for (int s = 0; s < r.n; s += 8) {
			int cx = (int) Math.floor(r.x[s]) >> 4, cz = (int) Math.floor(r.z[s]) >> 4;
			for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) targets.add(((long) (cx + i) << 32) ^ ((cz + j) & 0xFFFFFFFFL));
		}
		int route = targets.size();
		for (int i = 0; i < 1500; i++) {
			int cx = (g.x0 + (int) (GwData.rand(i, 1, 0) * (g.x1 - g.x0))) >> 4, cz = (g.z0 + (int) (GwData.rand(i, 2, 0) * (g.z1 - g.z0))) >> 4;
			targets.add(((long) cx << 32) ^ (cz & 0xFFFFFFFFL));
		}
		long t0 = System.nanoTime();
		PlantPlan.plan((int) r.x[0], (int) r.z[0], (int) r.x[0] + 15, (int) r.z[0] + 15, (x, y, z, mat, d) -> {});
		System.out.printf("初回(読み込み込み) %.0fms%n", (System.nanoTime() - t0) / 1e6);
		System.out.println("chunks " + targets.size() + " (道の周り " + route + ")");
		long blocks = 0, steepLogs = 0, floating = 0;
		EnumMap<PlantPlan.Mat, Long> count = new EnumMap<>(PlantPlan.Mat.class);
		for (long k : targets) {
			int cx = (int) (k >> 32), cz = (int) k;
			Map<Long, C> m = chunk(cx, cz);
			for (var e : m.entrySet()) {
				long p = e.getKey();
				int x = (int) (p >>> 40) - 100000, z = (int) ((p >>> 16) & 0xFFFFFF) - 100000, y = (int) (p & 0xFFFF) - 64;
				PlantPlan.Mat mat = e.getValue().m;
				blocks++;
				count.merge(mat, 1L, Long::sum);
				rules(x, y, z, mat);
				if ((mat.ground() || mat.log() && e.getValue().data == 0 && y == g.surfaceY(x, z) + 1) && PlantPlan.slope(x, z) > 40) steepLogs++;
				if (mat.tall() && e.getValue().data == 0 && !m.containsKey(key(x, y + 1, z))) fail("二段草の上が無い");
			}
			// 浮き: 隣のチャンク込みで、原木と葉が地面まで面でつながるか（境界の食い違いもここで出る）
			floating += floating(cx, cz);
			if (cache.size() > 4000) cache.clear();
		}
		System.out.println("blocks " + blocks + " 浮き " + floating + " 急斜面(>40)の草と幹 " + steepLogs);
		System.out.println(count);
		// チャンク分割と一括計算の一致
		int diff = 0;
		for (int s = 100; s < r.n; s += 2700) {
			int cx = ((int) r.x[s] >> 4) + 1, cz = ((int) r.z[s] >> 4) + 1;
			Map<Long, C> whole = new HashMap<>(), split = new HashMap<>();
			PlantPlan.plan(cx * 16, cz * 16, cx * 16 + 63, cz * 16 + 63, (x, y, z, mat, d) -> whole.put(key(x, y, z), new C(mat, d)));
			cache.clear();
			for (int i = 3; i >= 0; i--) for (int j = 3; j >= 0; j--) split.putAll(chunk(cx + i, cz + j));
			if (!whole.equals(split)) diff++;
		}
		System.out.println("一括との不一致 " + diff);
		Collections.sort(times);
		System.out.printf("ms: 中央 %.2f 99%% %.2f 最大 %.2f%n", times.get(times.size() / 2) / 1e6, times.get(times.size() * 99 / 100) / 1e6, times.get(times.size() - 1) / 1e6);
		System.out.println("違反 " + errors);
	}

	static int floating(int cx, int cz) {
		Map<Long, C> all = new HashMap<>();
		for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) all.putAll(chunk(cx + i, cz + j));
		GwData.Grid g = GwData.grid();
		HashSet<Long> seen = new HashSet<>();
		ArrayDeque<Long> q = new ArrayDeque<>();
		for (var e : all.entrySet()) {
			long p = e.getKey();
			int x = (int) (p >>> 40) - 100000, z = (int) ((p >>> 16) & 0xFFFFFF) - 100000, y = (int) (p & 0xFFFF) - 64;
			if (!e.getValue().m.ground() && y == g.surfaceY(x, z) + 1 && seen.add(p)) q.add(p);
		}
		while (!q.isEmpty()) {
			long p = q.poll();
			for (long d : new long[] {1L << 40, -(1L << 40), 1L << 16, -(1L << 16), 1, -1}) {
				C c = all.get(p + d);
				if (c != null && !c.m.ground() && seen.add(p + d)) q.add(p + d);
			}
		}
		int n = 0;
		for (var e : chunk(cx, cz).entrySet()) if (!e.getValue().m.ground() && !seen.contains(e.getKey())) n++;
		if (n > 0 && errors++ < 20) System.out.println("浮き chunk " + cx + "," + cz + " " + n);
		return n;
	}
}
