package amaguri.greatwall.wall;

/** ブロック1個の指定（材質＋形＋向き）を int で表す。Minecraft に依存しない。0 = 空気。 */
public final class Blk {
	private Blk() {}

	/** 材質。slab/stairs の列は、その形が無い材質が代わりに使う材質。 */
	public enum Mat {
		AIR(0), STONE_BRICKS(0x7A797A), CRACKED_STONE_BRICKS(0x767576, STONE_BRICKS), MOSSY_STONE_BRICKS(0x737969),
		POLISHED_ANDESITE(0x848684), ANDESITE(0x888889), COBBLESTONE(0x7F7F7F), MOSSY_COBBLESTONE(0x6E765E),
		DEEPSLATE_TILES(0x363637), MUD_BRICKS(0x89674F), PACKED_MUD(0x8E6A4F, MUD_BRICKS),
		SANDSTONE(0xD8CB9B), SMOOTH_SANDSTONE(0xDFD6AA),
		RED_TERRACOTTA(0x8F3D2E, STONE_BRICKS), GREEN_TERRACOTTA(0x4C532A), DARK_OAK_PLANKS(0x422B14), SPRUCE_PLANKS(0x725430),
		GRASS_BLOCK(0x6F8F4A, MOSSY_COBBLESTONE), COARSE_DIRT(0x77553B, COBBLESTONE), SHORT_GRASS(0x6B8C46), BUSH(0x5F7F40), SHORT_DRY_GRASS(0xB59A62),
		LADDER(0x7C6035), SIGN(0x6B4F2C);

		/** 確認用の絵の色（平均色の目安）。 */
		public final int rgb;
		/** ハーフ・階段が無い時の代わり（自分なら this）。 */
		public final Mat cut;

		Mat(int rgb) {
			this.rgb = rgb;
			this.cut = this;
		}

		Mat(int rgb, Mat cut) {
			this.rgb = rgb;
			this.cut = cut == null ? this : cut;
		}


		/** 当たり判定が無い（草・看板・はしご・空気）。 */
		public boolean soft() {
			return this == AIR || this == SHORT_GRASS || this == BUSH || this == SHORT_DRY_GRASS || this == SIGN || this == LADDER;
		}
	}

	public enum Form { FULL, SLAB_BOTTOM, SLAB_TOP, STAIR, STAIR_TOP, LADDER, SIGN }

	/** 向き: 0=東 1=西 2=南 3=北。階段は高い側、はしごは手前の向き。 */
	public static final int E = 0, W = 1, S = 2, N = 3;
	public static final int[] DX = {1, -1, 0, 0}, DZ = {0, 0, 1, -1};
	public static final int AIR = 0;
	private static final Mat[] MATS = Mat.values();
	private static final Form[] FORMS = Form.values();

	public static int of(Mat m, Form f, int dir) {
		if (f == Form.SLAB_BOTTOM || f == Form.SLAB_TOP || f == Form.STAIR || f == Form.STAIR_TOP) m = m.cut;
		return m.ordinal() << 8 | f.ordinal() << 4 | dir;
	}

	public static int full(Mat m) {
		return m.ordinal() << 8;
	}

	public static Mat mat(int b) {
		return MATS[b >> 8];
	}

	public static Form form(int b) {
		return FORMS[b >> 4 & 15];
	}

	public static int dir(int b) {
		return b & 15;
	}

	/** 半ブロック(2x2x2)のマスが詰まっているか。qx,qy,qz は 0/1（東・上・南が1）。 */
	public static boolean solid(int b, int qx, int qy, int qz) {
		if (b == AIR || mat(b).soft()) return false;
		return switch (form(b)) {
			case FULL -> true;
			case SLAB_BOTTOM -> qy == 0;
			case SLAB_TOP -> qy == 1;
			case STAIR -> qy == 0 || high(dir(b), qx, qz);
			case STAIR_TOP -> qy == 1 || high(dir(b), qx, qz);
			default -> false;
		};
	}

	private static boolean high(int d, int qx, int qz) {
		return switch (d) {
			case E -> qx == 1;
			case W -> qx == 0;
			case S -> qz == 1;
			default -> qz == 0;
		};
	}

	/** 上に物を載せられる満ブロックか。 */
	public static boolean isFull(int b) {
		return b != AIR && form(b) == Form.FULL && !mat(b).soft();
	}
}
