package amaguri.everest.gen;

/** 1列分の処理（Minecraft に依存しない純粋関数）。ChunkGenerator と gametest の両方から使う。 */
public final class EverestColumn {
	private EverestColumn() {}

	public enum Mat { STONE, ANDESITE, TUFF, SNOW_BLOCK, PACKED_ICE, BLUE_ICE, GRAVEL, COBBLESTONE, YELLOW_TERRACOTTA, SANDSTONE, BARRIER }

	/** 地表の下この深さ(0=地表)から下はすべて stone。 */
	public static final int SURFACE_DEPTH = 4;
	/** 周り8近傍の最低地表からさらに下げる量。 */
	public static final int BELOW_MIN_NEIGHBOR = 8;

	/** 座標ハッシュ（決定的・非負）。 */
	public static int hash(int x, int y, int z) {
		int h = x * 0x27d4eb2d ^ y * 0x165667b1 ^ z * 0x9e3779b1;
		h ^= h >>> 15;
		h *= 0x85ebca6b;
		h ^= h >>> 13;
		h *= 0xc2b2ae35;
		h ^= h >>> 16;
		return h & 0x7fffffff;
	}

	/** 地表から depth 段下(0=地表)、分類 cls のブロック。 */
	public static Mat material(int cls, int depth, int x, int y, int z) {
		if (depth >= SURFACE_DEPTH) return Mat.STONE;
		int h = hash(x, y, z);
		switch (cls) {
			case 1:
				return Mat.SNOW_BLOCK;
			case 2:
				return depth >= 1 && h % 10 == 0 ? Mat.BLUE_ICE : Mat.PACKED_ICE;
			case 3: {
				int r = h % 3;
				return r == 0 ? Mat.GRAVEL : r == 1 ? Mat.COBBLESTONE : Mat.ANDESITE;
			}
			case 4:
				return h % 5 < 3 ? Mat.YELLOW_TERRACOTTA : Mat.SANDSTONE;
			default: {
				int r = h % 10;
				return r < 5 ? Mat.STONE : r < 8 ? Mat.ANDESITE : Mat.TUFF;
			}
		}
	}

	/**
	 * この列を埋める最下段 y。minNeighborSurface は周り8近傍のうちデータのある列の最低地表
	 * （無ければ Integer.MAX_VALUE）。
	 */
	public static int bottomY(int surface, int minNeighborSurface, int minY) {
		int low = Math.min(surface, minNeighborSurface) - BELOW_MIN_NEIGHBOR;
		return Math.max(minY, low);
	}

	/** データ範囲の外周1列か。 */
	public static boolean isWall(int x, int z, int xMin, int xMax, int zMin, int zMax) {
		if (x < xMin || x > xMax || z < zMin || z > zMax) return false;
		return x == xMin || x == xMax || z == zMin || z == zMax;
	}

	/** (x,z) 列の y のブロック（空気は null）。surface==NO_Y なら全部空気。 */
	public static Mat blockAt(int surface, int cls, int bottom, int x, int y, int z) {
		if (surface == EverestData.NO_Y || y > surface || y < bottom) return null;
		return material(cls, surface - y, x, y, z);
	}
}
