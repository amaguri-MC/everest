package amaguri.greatwall.gen;

import amaguri.greatwall.core.GwData;

/** 1列分の地面と水の計算。Minecraft に依存しない・状態を持たない。 */
public final class GwColumn {
	private GwColumn() {}

	public enum Mat {
		STONE, ANDESITE, TUFF, GRASS_BLOCK, DIRT, COARSE_DIRT, PACKED_MUD, YELLOW_TERRACOTTA, WHITE_TERRACOTTA,
		TERRACOTTA, SAND, SANDSTONE, GRAVEL, WATER
	}

	/** 黄土の層の厚み（これより下は石）。 */
	private static final int LOESS_DEPTH = 24;

	/** surface=一番上の地面, bottom=埋める下端, water=一番上の水(無ければ MIN_VALUE), cls=にじませた地表の種類。 */
	public record Column(int surface, int bottom, int water, int cls) {
		/** 一番上の地面か水の Y。 */
		public int top() {
			return Math.max(surface, water);
		}
	}

	/** 周り8近傍の最低地表。 */
	public static int minNeighbor(GwData.Grid g, int x, int z) {
		int min = Integer.MAX_VALUE;
		for (int dz = -1; dz <= 1; dz++) {
			for (int dx = -1; dx <= 1; dx++) {
				if (dx != 0 || dz != 0) min = Math.min(min, g.surfaceY(x + dx, z + dz));
			}
		}
		return min;
	}

	public static Column column(GwData.Grid g, int x, int z) {
		return column(g, x, z, g.surfaceY(x, z), minNeighbor(g, x, z));
	}

	/** surface と近傍の最低を先に計算してある場合。 */
	public static Column column(GwData.Grid g, int x, int z, int surface, int minNeighbor) {
		int top = Math.max(GwData.MIN_Y, surface);
		int bottom = Math.max(GwData.MIN_Y, Math.min(top, minNeighbor) - 8);
		// 種類の境目: 参照位置をノイズ(±5)とハッシュ(±2)でずらす
		int h = GwData.hash(x, 11, z);
		int jx = x + (int) Math.round((noise(x, 1, z, 12) - 0.5) * 10) + (h & 3) - 2 + ((h >>> 4) & 1);
		int jz = z + (int) Math.round((noise(x, 2, z, 12) - 0.5) * 10) + ((h >>> 2) & 3) - 2 + ((h >>> 5) & 1);
		return new Column(top, bottom, g.waterY(x, z), g.cls(jx, jz));
	}

	/** (x,y,z) の地面か水。空気なら null。 */
	public static Mat blockAt(Column c, int x, int y, int z) {
		if (y > c.surface) return y <= c.water ? Mat.WATER : null;
		if (y < c.bottom) return null;
		int d = c.surface - y;
		int cls = c.cls;
		if (c.water > c.surface || cls == GwData.SEABED) { // 水底と水際
			if (d >= 3) return Mat.STONE;
			double p = cls == GwData.ROCK ? 0.25 : 0.56;
			return patch(x, 3, z, 9) < p ? Mat.SAND : Mat.GRAVEL;
		}
		return switch (cls) {
			case GwData.ROCK -> rock(x, y, z);
			case GwData.LOESS -> d >= LOESS_DEPTH ? Mat.STONE : d == 0 ? loessTop(x, z) : loessLayer(x, y, z);
			case GwData.SAND -> {
				if (d >= 8) yield Mat.STONE;
				if (d >= 3) yield Mat.SANDSTONE;
				// 内陸の砂漠(ゴビ)は砂利が混じる。海辺の浜は砂だけ
				yield c.surface > 200 && patch(x, 4, z, 17) < 0.42 ? Mat.GRAVEL : Mat.SAND;
			}
			case GwData.DRY -> d == 0 ? (patch(x, 5, z, 7) < 0.4 ? Mat.COARSE_DIRT : Mat.GRASS_BLOCK) : d <= 3 ? Mat.DIRT : Mat.STONE;
			default -> d == 0 ? Mat.GRASS_BLOCK : d <= 3 ? Mat.DIRT : Mat.STONE;
		};
	}

	private static Mat rock(int x, int y, int z) {
		double v = noise(x, y * 2, z, 11) + (GwData.rand(x, y, z) - 0.5) * 0.12;
		if (v < 0.36) return Mat.TUFF;
		if (noise(x + 5000, y * 2, z, 9) + (GwData.rand(z, y, x) - 0.5) * 0.12 < 0.40) return Mat.ANDESITE;
		return Mat.STONE;
	}

	/** 黄土の地表: 締まった土を地に、荒い土や黄・白のテラコッタの斑。 */
	private static Mat loessTop(int x, int z) {
		double v = patch(x, 6, z, 13);
		if (v < 0.30) return Mat.COARSE_DIRT;
		if (v < 0.60) return Mat.PACKED_MUD;
		if (v < 0.74) return Mat.YELLOW_TERRACOTTA;
		return patch(x, 7, z, 8) < 0.3 ? Mat.TERRACOTTA : patch(x, 7, z, 8) < 0.7 ? Mat.PACKED_MUD : Mat.WHITE_TERRACOTTA;
	}

	/** 黄土の崖に見える水平の地層（古土壌の濃い帯がある）。 */
	private static Mat loessLayer(int x, int y, int z) {
		int band = Math.floorMod(y + (int) Math.round(noise(x, 8, z, 40) * 5), 17);
		if (band < 2) return Mat.TERRACOTTA;
		if (band < 3) return Mat.COARSE_DIRT;
		if (band >= 7 && band < 9) return Mat.YELLOW_TERRACOTTA;
		if (band == 13) return Mat.WHITE_TERRACOTTA;
		return Mat.PACKED_MUD;
	}

	/** 斑の値 0〜1（縁を1ブロック単位で崩す）。 */
	private static double patch(int x, int salt, int z, int size) {
		return noise(x, salt * 977, z, size) + (GwData.rand(x, salt, z) - 0.5) * 0.16;
	}

	/** なめらかな値ノイズ 0〜1（格子の間隔 size）。 */
	static double noise(int x, int y, int z, int size) {
		int i = Math.floorDiv(x, size), j = Math.floorDiv(y, size), k = Math.floorDiv(z, size);
		double a = fade(Math.floorMod(x, size) / (double) size), b = fade(Math.floorMod(y, size) / (double) size),
				c = fade(Math.floorMod(z, size) / (double) size);
		double v = 0;
		for (int n = 0; n < 8; n++) {
			int di = n & 1, dj = (n >> 1) & 1, dk = n >> 2;
			v += GwData.rand(i + di, j + dj, k + dk) * (di == 1 ? a : 1 - a) * (dj == 1 ? b : 1 - b) * (dk == 1 ? c : 1 - c);
		}
		return v;
	}

	private static double fade(double t) {
		return t * t * (3 - 2 * t);
	}
}
