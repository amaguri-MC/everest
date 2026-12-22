package amaguri.greatwall.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.zip.GZIPInputStream;

/** 道（1ブロックおきの点）。添字 = 歩いた距離 s。Minecraft に依存しない・スレッド安全・不変。 */
public final class GwRoute {
	public static final int BRICK = 0, RUIN = 1, EARTH = 2;
	private static final int B = 32;

	/** 塔。s=中心の距離、y=床(壁の上面)のブロック面の高さ、(dx,dz)=進む向き(西向きが前)。 */
	public record Tower(int no, int s, int style, double ruin, double x, double z, int y, double dx, double dz) {}

	/** 区間。part=名所, leg=移動区間。s0<=s<s1。 */
	public record Segment(boolean part, String id, String label, int s0, int s1, String region) {}

	/** 道への最も近い点。s=距離(小数), u=横ずれ(進行方向の左右, 符号付き), dist=|u| か端までの距離。 */
	public record Hit(double s, double u, double dist) {}

	public final int n;
	public final float[] x, z;
	/** 壁の上面（足が乗る面）の高さ。塔の前後8ブロックは整数で平ら。傾きは1ブロックあたり 0.8 以下。 */
	public final float[] deck;
	public final float[] ground;
	/** BRICK / RUIN / EARTH。 */
	public final byte[] style;
	private final byte[] ruin;
	public final List<Tower> towers;
	public final List<Segment> segments;
	private final HashMap<Long, int[]> index = new HashMap<>();

	GwRoute(InputStream gz, List<Tower> towers, List<Segment> segments) throws IOException {
		ByteBuffer b = ByteBuffer.wrap(new GZIPInputStream(gz).readAllBytes()).order(ByteOrder.LITTLE_ENDIAN);
		n = b.getInt();
		if (b.remaining() != n * 18L) throw new IOException("route.bin のサイズが合わない");
		x = floats(b);
		z = floats(b);
		deck = floats(b);
		ground = floats(b);
		style = new byte[n];
		b.get(style);
		ruin = new byte[n];
		b.get(ruin);
		this.towers = List.copyOf(towers);
		this.segments = List.copyOf(segments);
		HashMap<Long, ArrayList<Integer>> t = new HashMap<>();
		for (int i = 0; i < n; i++) t.computeIfAbsent(key(cell(x[i]), cell(z[i])), k -> new ArrayList<>()).add(i);
		t.forEach((k, v) -> index.put(k, v.stream().mapToInt(Integer::intValue).toArray()));
	}

	private float[] floats(ByteBuffer b) {
		float[] a = new float[n];
		b.asFloatBuffer().get(a);
		b.position(b.position() + n * 4);
		return a;
	}

	private static int cell(double v) {
		return Math.floorDiv((int) Math.floor(v), B);
	}

	private static long key(int a, int b) {
		return ((long) a << 32) ^ (b & 0xFFFFFFFFL);
	}

	/** 歩いた合計の長さ。 */
	public int total() {
		return n - 1;
	}

	/** 崩れ具合 0〜1。 */
	public double ruin(int s) {
		return (ruin[clamp(s)] & 0xFF) / 255.0;
	}

	public int clamp(int s) {
		return Math.max(0, Math.min(n - 1, s));
	}

	public static double lerp(float[] a, double s) {
		int i = Math.max(0, Math.min(a.length - 2, (int) Math.floor(s)));
		double t = Math.max(0, Math.min(1, s - i));
		return a[i] + (a[i + 1] - a[i]) * t;
	}

	/** (px,pz) から max 以内で最も近い道の点。ブロックの列には中心 x+0.5, z+0.5 を渡す。無ければ null。 */
	public Hit nearest(double px, double pz, double max) {
		int best = -1;
		double bd = max * max;
		for (int a = cell(px - max); a <= cell(px + max); a++) {
			for (int b = cell(pz - max); b <= cell(pz + max); b++) {
				int[] v = index.get(key(a, b));
				if (v == null) continue;
				for (int i : v) {
					double dx = x[i] - px, dz = z[i] - pz, d = dx * dx + dz * dz;
					if (d <= bd) {
						bd = d;
						best = i;
					}
				}
			}
		}
		if (best < 0) return null;
		double bs = best, bu = 0, bb = Double.MAX_VALUE;
		for (int i = Math.max(0, best - 1); i <= Math.min(n - 2, best); i++) {
			double ex = x[i + 1] - x[i], ez = z[i + 1] - z[i], l = ex * ex + ez * ez;
			double t = l == 0 ? 0 : Math.max(0, Math.min(1, ((px - x[i]) * ex + (pz - z[i]) * ez) / l));
			double qx = px - (x[i] + ex * t), qz = pz - (z[i] + ez * t), d = Math.sqrt(qx * qx + qz * qz);
			if (d < bb) {
				bb = d;
				bs = i + t;
				bu = ex * qz - ez * qx >= 0 ? d : -d;
			}
		}
		return new Hit(bs, bu, bb);
	}

	/** この範囲(ブロック座標、両端含む)から margin 以内に道があるか。チャンクの早い足切り用。 */
	public boolean near(int x0, int z0, int x1, int z1, int margin) {
		for (int a = cell(x0 - margin); a <= cell(x1 + margin); a++) {
			for (int b = cell(z0 - margin); b <= cell(z1 + margin); b++) if (index.containsKey(key(a, b))) return true;
		}
		return false;
	}

	public Segment segmentAt(double s) {
		for (Segment g : segments) if (s < g.s1()) return g;
		return segments.get(segments.size() - 1);
	}
}
