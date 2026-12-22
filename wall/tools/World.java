import amaguri.greatwall.core.GwData;
import amaguri.greatwall.wall.Blk;
import amaguri.greatwall.wall.WallPlan;

import java.util.HashMap;

/** 確認用: 地面＋WallPlan の結果をブロックの世界として引く。 */
final class World {
	static final int GROUND = -2, H = 200;
	final WallPlan plan = WallPlan.get();
	final GwData.Grid grid = GwData.grid();
	private final HashMap<Long, int[][]> chunks = new HashMap<>();
	private long lk = Long.MIN_VALUE;
	private int[][] lc;

	/** 列: [0]=地面の一番上のY, [1..]=その9つ下から上のブロック（-1=触らない）。 */
	private int[][] chunk(int cx, int cz) {
		long k = (long) cx << 32 ^ cz & 0xFFFFFFFFL;
		if (k == lk) return lc;
		int[][] c = chunks.get(k);
		if (c == null) {
			int[][] n = c = new int[256][];
			for (int i = 0; i < 256; i++) n[i] = new int[]{grid.surfaceY((cx << 4) + (i & 15), (cz << 4) + (i >> 4))};
			plan.chunk(cx, cz, (x, y, z, b) -> {
				if (x >> 4 != cx || z >> 4 != cz) throw new IllegalStateException("チャンクの外");
				int i = (z & 15) << 4 | x & 15, o = y - n[i][0] + 10;
				if (o < 1) return;
				if (n[i].length <= o) {
					int l = n[i].length;
					n[i] = java.util.Arrays.copyOf(n[i], o + 8);
					java.util.Arrays.fill(n[i], l, o + 8, -1);
				}
				n[i][o] = b;
			});
			chunks.put(k, c);
		}
		lk = k;
		return lc = c;
	}

	amaguri.greatwall.core.GwRoute plan_route() {
		return GwData.route();
	}

	int surface(int x, int z) {
		return chunk(x >> 4, z >> 4)[(z & 15) << 4 | x & 15][0];
	}

	/** GROUND か Blk。 */
	int at(int x, int y, int z) {
		int[] c = chunk(x >> 4, z >> 4)[(z & 15) << 4 | x & 15];
		int o = y - c[0] + 10, b = o >= 1 && o < c.length ? c[o] : -1;
		return b >= 0 ? b : y <= c[0] ? GROUND : Blk.AIR;
	}

	/** 半ブロックのマス（座標は2倍）。 */
	boolean solid2(int x, int y, int z) {
		int b = at(x >> 1, y >> 1, z >> 1);
		return b == GROUND || Blk.solid(b, x & 1, y & 1, z & 1);
	}
}
