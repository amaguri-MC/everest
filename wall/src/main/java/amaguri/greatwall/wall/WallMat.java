package amaguri.greatwall.wall;

import amaguri.greatwall.core.GwData;
import amaguri.greatwall.wall.Blk.Mat;

/** 材質の選び方。まとまりのある斑（値ノイズ）で古びさせ、砂粒のような混ぜ方はしない。 */
final class WallMat {
	private WallMat() {}

	static double noise(double x, double y, double z, int seed) {
		int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
		double a = fade(x - ix), b = fade(y - iy), c = fade(z - iz), r = 0;
		for (int k = 0; k < 8; k++) {
			double w = ((k & 1) == 0 ? 1 - a : a) * ((k & 2) == 0 ? 1 - b : b) * ((k & 4) == 0 ? 1 - c : c);
			if (w > 0) r += w * GwData.rand(ix + (k & 1) + seed * 7919, iy + (k >> 1 & 1), iz + (k >> 2) - seed * 104729);
		}
		return r;
	}

	private static double fade(double t) {
		return t * t * (3 - 2 * t);
	}

	static double clamp(double v) {
		return Math.max(0, Math.min(1, v));
	}

	/** レンガの壁。tan = 河西回廊の黄土色のレンガ。 */
	static Mat brick(int x, int y, int z, double ruin, boolean tan) {
		double h = GwData.rand(x, y, z), n = noise(x / 5.0, y / 3.0, z / 5.0, 1);
		if (tan) return n > 0.62 ? (h < 0.75 ? Mat.PACKED_MUD : Mat.MUD_BRICKS) : h < 0.05 ? Mat.SANDSTONE : Mat.MUD_BRICKS;
		if (n < 0.2 + 0.3 * ruin && h < 0.25 + 0.5 * ruin) return Mat.CRACKED_STONE_BRICKS;
		if (ruin > 0.15 && n > 0.88 - 0.35 * ruin && h < 0.75) return h < 0.35 ? Mat.MOSSY_STONE_BRICKS : h < 0.35 + 0.4 * ruin ? Mat.COBBLESTONE : Mat.STONE_BRICKS;
		return h < 0.03 ? Mat.ANDESITE : Mat.STONE_BRICKS;
	}

	/** 下部の大きな切り石。 */
	static Mat cutStone(int x, int y, int z, double ruin, boolean tan) {
		double h = GwData.rand(x, y, z);
		if (tan) return h < 0.8 ? Mat.SANDSTONE : Mat.SMOOTH_SANDSTONE;
		return h < 0.1 + 0.25 * ruin ? Mat.ANDESITE : h > 1 - 0.3 * ruin ? Mat.MOSSY_COBBLESTONE : Mat.POLISHED_ANDESITE;
	}

	/** 崩れた断面・石くず。 */
	static Mat rubble(int x, int y, int z, boolean tan) {
		double h = GwData.rand(x, y, z);
		if (tan) return h < 0.5 ? Mat.PACKED_MUD : h < 0.8 ? Mat.COARSE_DIRT : Mat.SANDSTONE;
		return h < 0.45 ? Mat.COBBLESTONE : h < 0.62 ? Mat.MOSSY_COBBLESTONE : h < 0.8 ? Mat.ANDESITE : Mat.CRACKED_STONE_BRICKS;
	}

	/** 床。full=満ブロックで置く所（ひび・草土は満ブロックだけ）。 */
	static Mat floor(int x, int z, double ruin, boolean tan, boolean full) {
		double h = GwData.rand(x, 77, z), n = noise(x / 6.0, 0, z / 6.0, 2);
		if (tan) return n > 0.6 ? Mat.MUD_BRICKS : h < 0.85 ? Mat.SANDSTONE : Mat.SMOOTH_SANDSTONE;
		if (ruin > 0.2) {
			if (full && n > 1.05 - 0.5 * ruin && h < 0.7) return h < 0.5 ? Mat.GRASS_BLOCK : Mat.COARSE_DIRT;
			if (n > 0.85 - 0.4 * ruin) return h < 0.6 ? Mat.MOSSY_STONE_BRICKS : Mat.MOSSY_COBBLESTONE;
			if (n < 0.2 + 0.25 * ruin) return h < 0.5 ? Mat.COBBLESTONE : Mat.CRACKED_STONE_BRICKS;
			return h < 0.2 ? Mat.ANDESITE : Mat.STONE_BRICKS;
		}
		return n < 0.33 ? Mat.STONE_BRICKS : h < 0.88 ? Mat.POLISHED_ANDESITE : Mat.STONE_BRICKS;
	}

	/** 版築。淡い黄土色の地に、高さごとの暗い土の層が水平に通る。 */
	static Mat earth(int x, int y, int z) {
		double h = GwData.rand(x, y, z);
		int m = Math.floorMod(y, 7);
		if (m == 0 || m == 4) return h < 0.96 ? Mat.PACKED_MUD : Mat.SANDSTONE;
		return h < 0.85 ? Mat.SANDSTONE : h < 0.98 ? Mat.SMOOTH_SANDSTONE : Mat.PACKED_MUD;
	}

	/** 土の道。踏み固められた淡い土に、所々暗い土のまとまり。 */
	static Mat earthFloor(int x, int z, boolean full) {
		double h = GwData.rand(x, 78, z), n = noise(x / 7.0, 0, z / 7.0, 4);
		if (n > 0.72) return full && h < 0.8 ? Mat.PACKED_MUD : Mat.MUD_BRICKS;
		return h < 0.8 ? Mat.SANDSTONE : Mat.SMOOTH_SANDSTONE;
	}
}
