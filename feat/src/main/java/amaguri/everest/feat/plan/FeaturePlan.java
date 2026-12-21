package amaguri.everest.feat.plan;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * ロープ・テント・祈祷旗・踏み跡・ケルン・看板の配置計画。
 * 地形データと features だけから決まる（乱数は固定シード）ので、どのチャンクから何度呼んでも同じ結果になり、
 * チャンクごとの {@link #blocksIn} は自分のチャンク内のブロックだけを返す。MC の型には依存しない。
 */
public final class FeaturePlan {
	public static final String NS = "everest:";
	public static final String[] DIR_NAMES = {"n", "ne", "e", "se", "s", "sw", "w", "nw"};
	private static final int[] DX = {0, 1, 1, 1, 0, -1, -1, -1};
	private static final int[] DZ = {-1, -1, 0, 1, 1, 1, 0, -1};
	public static final String[] FLAG_COLORS = {"blue", "white", "red", "green", "yellow"};
	public static final String[] TENT_COLORS = {"yellow", "orange", "red"};
	/** ロープ区間の長さ（アンカーの間隔）と、赤/オレンジの切り替え単位。 */
	public static final int ANCHOR_INTERVAL = 10;

	private final Map<Long, List<Placed>> byChunk = new HashMap<>();
	private final Map<Long, List<SignPlan>> signsByChunk = new HashMap<>();
	private final List<Tent> tents = new ArrayList<>();
	private final Map<Long, Integer> ropeCellY = new LinkedHashMap<>();
	private final Set<Long> trailCells = new HashSet<>();
	private int anchorCount;
	private int blockCount;

	private FeaturePlan() {}

	public static FeaturePlan build(FeatureData data, Surface surface) {
		FeaturePlan plan = new FeaturePlan();
		new Builder(plan, data, surface).run();
		return plan;
	}

	// ---- 取り出し ----

	public List<Placed> blocksIn(int chunkX, int chunkZ) {
		return byChunk.getOrDefault(chunkKey(chunkX, chunkZ), Collections.emptyList());
	}

	public List<SignPlan> signsIn(int chunkX, int chunkZ) {
		return signsByChunk.getOrDefault(chunkKey(chunkX, chunkZ), Collections.emptyList());
	}

	public Collection<List<Placed>> allChunks() {
		return byChunk.values();
	}

	public List<Tent> tents() {
		return Collections.unmodifiableList(tents);
	}

	/** ロープを置いたセル（x,z → ロープブロックの y）。 */
	public Map<Long, Integer> ropeCells() {
		return Collections.unmodifiableMap(ropeCellY);
	}

	public Set<Long> trailCells() {
		return Collections.unmodifiableSet(trailCells);
	}

	public int anchorCount() {
		return anchorCount;
	}

	public int blockCount() {
		return blockCount;
	}

	public static long chunkKey(int cx, int cz) {
		return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
	}

	public static long cellKey(int x, int z) {
		return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
	}

	public static int cellX(long key) {
		return (int) (key >> 32);
	}

	public static int cellZ(long key) {
		return (int) key;
	}

	// ---- 組み立て ----

	private static final class Builder {
		final FeaturePlan plan;
		final FeatureData d;
		final Surface s;
		/** 位置→ブロック。後から入れたものが勝つ。 */
		final LinkedHashMap<Long, Placed> blocks = new LinkedHashMap<>();
		final Set<Long> routeCells = new HashSet<>();
		final Set<Long> reserved = new HashSet<>();
		/** はしごを置く列（ここにはロープ・杭を置かない）。 */
		final Set<Long> ladderCols = new HashSet<>();

		Builder(FeaturePlan plan, FeatureData d, Surface s) {
			this.plan = plan;
			this.d = d;
			this.s = s;
		}

		void run() {
			for (int[] p : d.rope) {
				routeCells.add(cellKey(p[0], p[2]));
			}
			for (int[] p : d.trail) {
				routeCells.add(cellKey(p[0], p[2]));
				plan.trailCells.add(cellKey(p[0], p[2]));
			}
			for (FeatureData.Ladder l : d.ladders) {
				ladderCols.add(cellKey(l.x(), l.z()));
				routeCells.add(cellKey(l.x(), l.z()));
				routeCells.add(cellKey(l.x() - facingDx(l.facing()), l.z() - facingDz(l.facing())));
			}
			for (FeatureData.Sign sg : d.signs) {
				reserveRadius(sg.x(), sg.z(), 2);
			}
			for (FeatureData.Camp c : d.camps) {
				reserveRadius(c.x(), c.z(), 2);
			}
			placeTrail();
			for (FeatureData.Camp c : d.camps) {
				placeCamp(c);
			}
			placeCairns();
			placeRope();
			placeSigns();
			placeLadders();
			group();
		}

		// ---- 共通 ----

		void put(int x, int y, int z, BlockSpec spec) {
			blocks.put(posKey(x, y, z), new Placed(x, y, z, spec));
		}

		static long posKey(int x, int y, int z) {
			return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (long) (y + 2048);
		}

		boolean routeNear(int x, int z, int r) {
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					if (routeCells.contains(cellKey(x + dx, z + dz))) {
						return true;
					}
				}
			}
			return false;
		}

		void reserveRadius(int x, int z, int r) {
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					reserved.add(cellKey(x + dx, z + dz));
				}
			}
		}

		boolean usable(int x, int z) {
			return s.inData(x, z) && s.cls(x, z) != 255;
		}

		/** ルートの近く（2 マス以内）や予約済みのセルは使えない。 */
		boolean free(int x, int z) {
			return usable(x, z) && !routeNear(x, z, 2) && !reserved.contains(cellKey(x, z));
		}

		static long mix(long a, long b, long c) {
			long h = a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL + c * 0x165667B19E3779F9L;
			h ^= h >>> 29;
			h *= 0xBF58476D1CE4E5B9L;
			h ^= h >>> 32;
			return h;
		}

		// ---- 踏み跡 ----

		void placeTrail() {
			List<int[]> t = d.trail;
			for (int i = 0; i < t.size(); i++) {
				int[] p = t.get(i);
				setTrailSurface(p[0], p[2]);
				if (i > 0) {
					// 斜めに進む所は、角のセルも踏み跡にして、点が市松にならないようにする
					int[] q = t.get(i - 1);
					if (q[0] != p[0] && q[2] != p[2] && Math.abs(s.surfaceY(p[0], q[2]) - q[1]) <= 1) {
						setTrailSurface(p[0], q[2]);
					}
				}
				int[] a = t.get(Math.max(0, i - 1));
				int[] b = t.get(Math.min(t.size() - 1, i + 1));
				int tx = Integer.signum(b[0] - a[0]);
				int tz = Integer.signum(b[2] - a[2]);
				if ((tx != 0 || tz != 0) && Math.floorMod(mix(p[0], p[2], 11), 3) == 0) {
					int ox = p[0] - tz;
					int oz = p[2] + tx;
					if (s.inData(ox, oz) && Math.abs(s.surfaceY(ox, oz) - s.surfaceY(p[0], p[2])) <= 1) {
						setTrailSurface(ox, oz);
					}
				}
			}
		}

		void setTrailSurface(int x, int z) {
			if (!usable(x, z)) {
				return;
			}
			int c = s.cls(x, z);
			String id = (c == 1 || c == 2) ? "minecraft:packed_ice" : "minecraft:gravel";
			put(x, s.surfaceY(x, z), z, BlockSpec.of(id));
		}

		// ---- キャンプ ----

		static int tentCount(String id) {
			return switch (id) {
				case "bc" -> 12;
				case "c1" -> 6;
				case "c2" -> 8;
				case "c3" -> 6;
				case "southcol" -> 4;
				default -> 5;
			};
		}

		void placeCamp(FeatureData.Camp c) {
			Random rnd = new Random(0x3C5EEDL ^ ((long) c.id().hashCode() << 20) ^ mix(c.x(), c.z(), 5));
			boolean bc = c.id().equals("bc");
			if (bc) {
				placeAltarAndFlags(c, rnd);
			}
			int n = tentCount(c.id());
			double rMin = 5;
			double rMax = bc ? 44 : 22;
			for (int t = 0; t < n; t++) {
				for (int attempt = 0; attempt < 500; attempt++) {
					double ang = rnd.nextDouble() * Math.PI * 2;
					double r = rMin + rnd.nextDouble() * (rMax + attempt * 0.05 - rMin);
					int x0 = c.x() + (int) Math.round(Math.cos(ang) * r);
					int z0 = c.z() + (int) Math.round(Math.sin(ang) * r);
					boolean alongX = rnd.nextBoolean();
					int w = rnd.nextInt(10) < 6 ? 2 : 3;
					int len = 3 + rnd.nextInt(2);
					String color = TENT_COLORS[rnd.nextInt(TENT_COLORS.length)];
					boolean frontLow = rnd.nextBoolean();
					if (tryTent(c.id(), x0, z0, alongX, w, len, color, frontLow)) {
						break;
					}
				}
			}
		}

		boolean tryTent(String campId, int x0, int z0, boolean alongX, int w, int len, String color, boolean frontLow) {
			int[][] cells = new int[w * len][];
			int minY = Integer.MAX_VALUE;
			int maxY = Integer.MIN_VALUE;
			int k = 0;
			for (int u = 0; u < w; u++) {
				for (int v = 0; v < len; v++) {
					int x = alongX ? x0 + v : x0 + u;
					int z = alongX ? z0 + u : z0 + v;
					if (!free(x, z)) {
						return false;
					}
					int y = s.surfaceY(x, z);
					minY = Math.min(minY, y);
					maxY = Math.max(maxY, y);
					cells[k++] = new int[] {x, z};
				}
			}
			if (maxY - minY > 3) {
				return false;
			}
			int base = maxY;
			String block = NS + "tent_" + color;
			for (int u = 0; u < w; u++) {
				for (int v = 0; v < len; v++) {
					int x = alongX ? x0 + v : x0 + u;
					int z = alongX ? z0 + u : z0 + v;
					for (int y = s.surfaceY(x, z) + 1; y <= base; y++) {
						put(x, y, z, BlockSpec.of("minecraft:snow_block"));
					}
					String kind;
					String facing;
					if (w == 3 && u == 1) {
						kind = "ridge";
						facing = "east";
					} else {
						kind = "slope";
						boolean first = u == 0;
						if (alongX) {
							facing = first ? "south" : "north";
						} else {
							facing = first ? "east" : "west";
						}
					}
					String door = "none";
					boolean front = frontLow ? v == 0 : v == len - 1;
					// 入口は、幅2なら両半分にまたがって、幅3なら真ん中の部品だけに付ける
					if (front && (w == 2 || kind.equals("ridge"))) {
						if (alongX) {
							door = frontLow ? "west" : "east";
						} else {
							door = frontLow ? "north" : "south";
						}
					}
					put(x, base + 1, z, BlockSpec.of(block, "kind", kind, "facing", facing, "door", door));
				}
			}
			for (int[] cell : cells) {
				reserveRadius(cell[0], cell[1], 1);
			}
			plan.tents.add(new Tent(campId, base, alongX, w, len, color, cells));
			return true;
		}

		void placeAltarAndFlags(FeatureData.Camp c, Random rnd) {
			int ax = 0;
			int az = 0;
			int base = 0;
			boolean ok = false;
			for (int attempt = 0; attempt < 600 && !ok; attempt++) {
				double ang = rnd.nextDouble() * Math.PI * 2;
				double r = 7 + rnd.nextDouble() * (14 + attempt * 0.05);
				ax = c.x() + (int) Math.round(Math.cos(ang) * r);
				az = c.z() + (int) Math.round(Math.sin(ang) * r);
				int minY = Integer.MAX_VALUE;
				int maxY = Integer.MIN_VALUE;
				boolean good = true;
				for (int dx = -3; dx <= 3 && good; dx++) {
					for (int dz = -3; dz <= 3 && good; dz++) {
						if (!free(ax + dx, az + dz)) {
							good = false;
						} else {
							int y = s.surfaceY(ax + dx, az + dz);
							minY = Math.min(minY, y);
							maxY = Math.max(maxY, y);
						}
					}
				}
				if (good && maxY - minY <= 3) {
					ok = true;
					base = maxY;
				}
			}
			if (!ok) {
				return;
			}
			for (int dx = -2; dx <= 2; dx++) {
				for (int dz = -2; dz <= 2; dz++) {
					int x = ax + dx;
					int z = az + dz;
					for (int y = s.surfaceY(x, z) + 1; y <= base; y++) {
						put(x, y, z, BlockSpec.of("minecraft:cobblestone"));
					}
					boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
					put(x, base + 1, z, BlockSpec.of(corner ? "minecraft:mossy_cobblestone" : "minecraft:cobblestone"));
					if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) {
						put(x, base + 2, z, BlockSpec.of("minecraft:stone_bricks"));
					}
				}
			}
			put(ax, base + 3, az, BlockSpec.of("minecraft:chiseled_stone_bricks"));
			// 石積みのふちに小さな石をいくつか
			for (int i = 0; i < 6; i++) {
				int dx = rnd.nextInt(5) - 2;
				int dz = rnd.nextBoolean() ? -3 : 3;
				if (rnd.nextBoolean()) {
					int t = dx;
					dx = dz;
					dz = t;
				}
				if (free(ax + dx, az + dz) && Math.abs(s.surfaceY(ax + dx, az + dz) - base) <= 1) {
					put(ax + dx, s.surfaceY(ax + dx, az + dz) + 1, az + dz, BlockSpec.of("minecraft:cobblestone"));
				}
			}
			int mastTop = base + 9;
			for (int y = base + 4; y <= mastTop; y++) {
				put(ax, y, az, BlockSpec.of("minecraft:spruce_fence"));
			}
			reserveRadius(ax, az, 3);

			// 放射状の祈祷旗
			int[] radii = {14, 13, 15, 12, 16, 11, 17};
			for (int k = 0; k < 8; k++) {
				double ang = Math.PI / 8 + k * Math.PI / 4;
				int px = 0;
				int pz = 0;
				boolean found = false;
				for (int r : radii) {
					px = ax + (int) Math.round(Math.cos(ang) * r);
					pz = az + (int) Math.round(Math.sin(ang) * r);
					if (free(px, pz) && flagLineClear(ax, az, px, pz)) {
						found = true;
						break;
					}
				}
				if (!found) {
					continue;
				}
				int ps = s.surfaceY(px, pz);
				for (int y = ps + 1; y <= ps + 5; y++) {
					put(px, y, pz, BlockSpec.of("minecraft:spruce_fence"));
				}
				reserved.add(cellKey(px, pz));
				int topY = ps + 5;
				int steps = Math.max(Math.abs(px - ax), Math.abs(pz - az));
				String axis = Math.abs(px - ax) >= Math.abs(pz - az) ? "x" : "z";
				for (int i = 1; i < steps; i++) {
					double t = (double) i / steps;
					int x = ax + (int) Math.round((px - ax) * t);
					int z = az + (int) Math.round((pz - az) * t);
					int y = (int) Math.round(mastTop + (topY - mastTop) * t);
					if (!s.inData(x, z) || y < s.surfaceY(x, z) + 3) {
						continue;
					}
					put(x, y, z, BlockSpec.of(NS + "prayer_flag", "axis", axis, "color", FLAG_COLORS[(i - 1) % 5]));
				}
			}
		}

		/** 旗の線（祈祷旗を張る間）がルートの 2 マス以内を通らない。 */
		boolean flagLineClear(int ax, int az, int px, int pz) {
			int steps = Math.max(Math.abs(px - ax), Math.abs(pz - az));
			for (int i = 1; i < steps; i++) {
				double t = (double) i / steps;
				int x = ax + (int) Math.round((px - ax) * t);
				int z = az + (int) Math.round((pz - az) * t);
				if (routeNear(x, z, 2)) {
					return false;
				}
			}
			return true;
		}

		// ---- はしご ----

		static int facingDx(String f) {
			return switch (f) {
				case "east" -> 1;
				case "west" -> -1;
				default -> 0;
			};
		}

		static int facingDz(String f) {
			return switch (f) {
				case "south" -> 1;
				case "north" -> -1;
				default -> 0;
			};
		}

		void placeLadders() {
			for (FeatureData.Ladder l : d.ladders) {
				if (facingDx(l.facing()) == 0 && facingDz(l.facing()) == 0 && !l.facing().equals("north") && !l.facing().equals("south")) {
					throw new IllegalArgumentException("facing: " + l.facing());
				}
				for (int y = Math.min(l.y0(), l.y1()); y <= Math.max(l.y0(), l.y1()); y++) {
					put(l.x(), y, l.z(), BlockSpec.of(NS + "fixed_rope_climb", "facing", l.facing()));
				}
			}
		}

		// ---- ケルン ----

		void placeCairns() {
			List<int[]> t = d.trail;
			for (int i = 20; i < t.size(); i += 40) {
				int[] p = t.get(i);
				int[] a = t.get(i - 1);
				int[] b = t.get(Math.min(t.size() - 1, i + 1));
				int tx = Integer.signum(b[0] - a[0]);
				int tz = Integer.signum(b[2] - a[2]);
				if (tx == 0 && tz == 0) {
					continue;
				}
				int side = ((i / 40) % 2 == 0) ? 1 : -1;
				cairnNear(p[0], p[2], -tz * side, tx * side, tx, tz);
			}
			if (!d.rope.isEmpty() && d.rope.size() > 1) {
				int[] p = d.rope.get(0);
				int[] b = d.rope.get(1);
				int tx = Integer.signum(b[0] - p[0]);
				int tz = Integer.signum(b[2] - p[2]);
				cairnNear(p[0], p[2], -tz, tx, tx, tz);
				cairnNear(p[0], p[2], tz, -tx, tx, tz);
			}
		}

		void cairnNear(int x, int z, int px, int pz, int tx, int tz) {
			for (int off = 3; off <= 5; off++) {
				int cx = x + px * off;
				int cz = z + pz * off;
				if (!free(cx, cz)) {
					continue;
				}
				int y = s.surfaceY(cx, cz);
				put(cx, y + 1, cz, BlockSpec.of("minecraft:cobblestone"));
				put(cx, y + 2, cz, BlockSpec.of("minecraft:andesite"));
				put(cx, y + 3, cz, BlockSpec.of("minecraft:cobblestone_slab"));
				int sx = cx + tx;
				int sz = cz + tz;
				if ((tx != 0 || tz != 0) && free(sx, sz) && Math.abs(s.surfaceY(sx, sz) - y) <= 1) {
					put(sx, s.surfaceY(sx, sz) + 1, sz, BlockSpec.of("minecraft:cobblestone"));
					reserved.add(cellKey(sx, sz));
				}
				reserved.add(cellKey(cx, cz));
				return;
			}
		}

		// ---- ロープ ----

		void placeRope() {
			List<int[]> r = d.rope;
			int n = r.size();
			Map<Long, int[]> cells = new LinkedHashMap<>();
			for (int i = 0; i < n; i++) {
				int[] p = r.get(i);
				// {y, 方向0..7 (0=なし 1=平ら 2=登り), 最初に通った添字}
				cells.computeIfAbsent(cellKey(p[0], p[2]), k -> new int[] {p[1], 0, 0, 0, 0, 0, 0, 0, 0, 0});
			}
			Map<Long, Integer> firstIdx = new HashMap<>();
			for (int i = 0; i < n; i++) {
				int[] p = r.get(i);
				firstIdx.putIfAbsent(cellKey(p[0], p[2]), i);
			}
			for (int i = 1; i < n; i++) {
				int[] a = r.get(i - 1);
				int[] b = r.get(i);
				int dx = b[0] - a[0];
				int dz = b[2] - a[2];
				if ((dx == 0 && dz == 0) || Math.abs(dx) > 1 || Math.abs(dz) > 1) {
					continue;
				}
				int code = dirCode(dx, dz);
				int rev = (code + 4) % 8;
				int[] ca = cells.get(cellKey(a[0], a[2]));
				int[] cb = cells.get(cellKey(b[0], b[2]));
				ca[1 + code] = Math.max(ca[1 + code], b[1] > a[1] ? 2 : 1);
				cb[1 + rev] = Math.max(cb[1 + rev], a[1] > b[1] ? 2 : 1);
			}
			for (Map.Entry<Long, int[]> e : cells.entrySet()) {
				long key = e.getKey();
				if (ladderCols.contains(key)) {
					continue;
				}
				int x = cellX(key);
				int z = cellZ(key);
				int[] c = e.getValue();
				int idx = firstIdx.get(key);
				boolean anchor = idx % ANCHOR_INTERVAL == 0 || idx == n - 1;
				boolean red = !anchor && (idx / ANCHOR_INTERVAL) % 2 == 1;
				String id = anchor ? NS + "rope_anchor" : (red ? NS + "fixed_rope_red" : NS + "fixed_rope");
				List<String> kv = new ArrayList<>();
				for (int k = 0; k < 8; k++) {
					if (c[1 + k] != 0) {
						kv.add(DIR_NAMES[k]);
						kv.add(c[1 + k] == 2 ? "up" : "flat");
					}
				}
				put(x, c[0] + 1, z, BlockSpec.of(id, kv.toArray(new String[0])));
				plan.ropeCellY.put(key, c[0] + 1);
				if (anchor) {
					plan.anchorCount++;
				}
			}
		}

		static int dirCode(int dx, int dz) {
			for (int k = 0; k < 8; k++) {
				if (DX[k] == dx && DZ[k] == dz) {
					return k;
				}
			}
			throw new IllegalArgumentException("dir " + dx + "," + dz);
		}

		// ---- 看板 ----

		void placeSigns() {
			for (FeatureData.Sign sg : d.signs) {
				int sx = sg.x();
				int sz = sg.z();
				if (routeNear(sx, sz, 0) || reservedByTent(sx, sz)) {
					int[] alt = findSignCell(sg.x(), sg.z());
					if (alt != null) {
						sx = alt[0];
						sz = alt[1];
					}
				}
				int y = s.inData(sx, sz) ? s.surfaceY(sx, sz) : sg.y();
				int rot = signRotation(sx, sz);
				put(sx, y + 1, sz, BlockSpec.of("minecraft:spruce_fence"));
				put(sx, y + 2, sz, BlockSpec.of("minecraft:birch_sign", "rotation", Integer.toString(rot)));
				plan.signsByChunk.computeIfAbsent(chunkKey(sx >> 4, sz >> 4), k -> new ArrayList<>())
					.add(new SignPlan(sx, y + 2, sz, sg.lines()));
			}
		}

		boolean reservedByTent(int x, int z) {
			for (Tent t : plan.tents) {
				for (int[] c : t.cells()) {
					if (c[0] == x && c[1] == z) {
						return true;
					}
				}
			}
			return false;
		}

		int[] findSignCell(int x, int z) {
			for (int r = 1; r <= 4; r++) {
				for (int dx = -r; dx <= r; dx++) {
					for (int dz = -r; dz <= r; dz++) {
						if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
							continue;
						}
						int cx = x + dx;
						int cz = z + dz;
						if (usable(cx, cz) && !routeNear(cx, cz, 0) && !reservedByTent(cx, cz) && !reserved.contains(cellKey(cx, cz))
							&& Math.abs(s.surfaceY(cx, cz) - s.surfaceY(x, z)) <= 2) {
							return new int[] {cx, cz};
						}
					}
				}
			}
			return null;
		}

		/** 看板の文字面を、いちばん近いルートの点へ向ける（standing sign の rotation 0=南,4=西,8=北,12=東）。 */
		int signRotation(int x, int z) {
			for (int r = 1; r <= 10; r++) {
				double bestD = Double.MAX_VALUE;
				int bx = 0;
				int bz = 0;
				boolean found = false;
				for (int dx = -r; dx <= r; dx++) {
					for (int dz = -r; dz <= r; dz++) {
						if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
							continue;
						}
						if (routeCells.contains(cellKey(x + dx, z + dz))) {
							double dd = dx * dx + dz * dz;
							if (dd < bestD) {
								bestD = dd;
								bx = dx;
								bz = dz;
								found = true;
							}
						}
					}
				}
				if (found) {
					double a = Math.atan2(-bx, bz);
					return Math.floorMod((int) Math.round(a / (Math.PI / 8)), 16);
				}
			}
			return 0;
		}

		// ---- チャンクごとに分ける ----

		void group() {
			for (Placed p : blocks.values()) {
				plan.byChunk.computeIfAbsent(chunkKey(p.x() >> 4, p.z() >> 4), k -> new ArrayList<>()).add(p);
			}
			plan.blockCount = blocks.size();
		}
	}
}
