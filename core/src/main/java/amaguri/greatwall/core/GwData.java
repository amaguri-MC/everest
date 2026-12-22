package amaguri.greatwall.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

/** jar 内 gw_data/ の読み込み。route() はクライアントでも使える（軽い）。grid() は地形生成用（約60MB）。Minecraft に依存しない。 */
public final class GwData {
	private GwData() {}

	public static final int MIN_Y = -64, HEIGHT = 2096;
	/** 地表の種類。 */
	public static final int GRASS = 0, ROCK = 1, LOESS = 2, SAND = 3, SEABED = 4, DRY = 5;

	private static final class R {
		static final JsonObject META = meta();
		static final GwRoute ROUTE = loadRoute();
	}

	private static final class G {
		static final Grid GRID = loadGrid();
	}

	public static GwRoute route() {
		return R.ROUTE;
	}

	public static Grid grid() {
		return G.GRID;
	}

	public static InputStream open(String name) {
		InputStream in = GwData.class.getResourceAsStream("/gw_data/" + name);
		if (in == null) throw new IllegalStateException("jar に gw_data/" + name + " が無い");
		return in;
	}

	private static JsonElement json(String name) {
		try (InputStreamReader r = new InputStreamReader(open(name), StandardCharsets.UTF_8)) {
			return JsonParser.parseReader(r);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static JsonObject meta() {
		JsonObject m = json("meta.json").getAsJsonObject();
		if (m.get("y_min").getAsInt() != MIN_Y || m.get("height").getAsInt() != HEIGHT) throw new IllegalStateException("高さの範囲が合わない");
		return m;
	}

	private static GwRoute loadRoute() {
		List<GwRoute.Tower> t = new ArrayList<>();
		for (JsonElement e : json("towers.json").getAsJsonArray()) {
			JsonObject o = e.getAsJsonObject();
			t.add(new GwRoute.Tower(o.get("no").getAsInt(), o.get("s").getAsInt(), o.get("style").getAsInt(), o.get("ruin").getAsDouble(),
					o.get("x").getAsDouble(), o.get("z").getAsDouble(), o.get("y").getAsInt(), o.get("dx").getAsDouble(), o.get("dz").getAsDouble()));
		}
		List<GwRoute.Segment> g = new ArrayList<>();
		for (JsonElement e : R.META.getAsJsonArray("segments")) {
			JsonObject o = e.getAsJsonObject();
			g.add(new GwRoute.Segment(o.get("kind").getAsString().equals("part"), o.get("id").getAsString(), o.get("label").getAsString(),
					o.get("s0").getAsInt(), o.get("s1").getAsInt(), o.get("region").getAsString()));
		}
		try (InputStream in = open("route.bin")) {
			return new GwRoute(in, t, g);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static Grid loadGrid() {
		try (InputStream in = open("grid.bin")) {
			return new Grid(ByteBuffer.wrap(new GZIPInputStream(in).readAllBytes()).order(ByteOrder.LITTLE_ENDIAN));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** 8ブロック格子の地形。間は双一次補間。 */
	public static final class Grid {
		private static final short NONE = Short.MIN_VALUE;
		public final int w, h, x0, z0, cell, x1, z1;
		private final short[] elev, water;
		private final byte[] cls;

		Grid(ByteBuffer b) throws IOException {
			w = b.getInt();
			h = b.getInt();
			x0 = b.getInt();
			z0 = b.getInt();
			cell = b.getInt();
			x1 = x0 + (w - 1) * cell;
			z1 = z0 + (h - 1) * cell;
			if (b.remaining() != (long) w * h * 5) throw new IOException("grid.bin のサイズが合わない");
			elev = undelta(b);
			water = undelta(b);
			cls = new byte[w * h];
			b.get(cls);
		}

		private short[] undelta(ByteBuffer b) {
			short[] a = new short[w * h];
			for (int j = 0, k = 0; j < h; j++) {
				short v = 0;
				for (int i = 0; i < w; i++, k++) a[k] = v = (short) (v + b.getShort());
			}
			return a;
		}

		/** 世界の範囲内か（端の1列は見えない壁）。 */
		public boolean inside(int x, int z) {
			return x >= x0 && x <= x1 && z >= z0 && z <= z1;
		}

		public boolean border(int x, int z) {
			return inside(x, z) && (x == x0 || x == x1 || z == z0 || z == z1);
		}

		/** 地面の高さ(m = Y)。範囲外は端の値。 */
		public double height(double x, double z) {
			double fx = Math.max(0, Math.min(w - 1.001, (x - x0) / cell)), fz = Math.max(0, Math.min(h - 1.001, (z - z0) / cell));
			int i = (int) fx, j = (int) fz, k = j * w + i;
			double a = fx - i, c = fz - j;
			return ((elev[k] * (1 - a) + elev[k + 1] * a) * (1 - c) + (elev[k + w] * (1 - a) + elev[k + w + 1] * a) * c) / 8.0;
		}

		private int near(int x, int z) {
			int i = Math.max(0, Math.min(w - 1, Math.floorDiv(x - x0 + cell / 2, cell)));
			int j = Math.max(0, Math.min(h - 1, Math.floorDiv(z - z0 + cell / 2, cell)));
			return j * w + i;
		}

		/** 一番上の地面ブロックの Y。 */
		public int surfaceY(int x, int z) {
			return (int) Math.floor(height(x + 0.5, z + 0.5)) - 1;
		}

		/** 水面のブロックの Y（一番上の水）。水が無ければ Integer.MIN_VALUE。surfaceY より下なら水は見えない。 */
		public int waterY(int x, int z) {
			double fx = (x + 0.5 - x0) / cell, fz = (z + 0.5 - z0) / cell;
			int i = Math.max(0, Math.min(w - 2, (int) fx)), j = Math.max(0, Math.min(h - 2, (int) fz));
			short m = NONE; // 囲む4点のどれかが水なら水面を延ばし、岸の形は地面の高さで決まる
			for (int k = 0; k < 4; k++) m = (short) Math.max(m, water[(j + (k >> 1)) * w + i + (k & 1)]);
			return m == NONE ? Integer.MIN_VALUE : (int) Math.floor(m / 8.0) - 1;
		}

		public int cls(int x, int z) {
			return cls[near(x, z)];
		}
	}

	/** 決定的な座標ハッシュ（非負）。 */
	public static int hash(int x, int y, int z) {
		int h = x * 0x27d4eb2d ^ y * 0x165667b1 ^ z * 0x9e3779b1;
		h ^= h >>> 15;
		h *= 0x85ebca6b;
		h ^= h >>> 13;
		h *= 0xc2b2ae35;
		h ^= h >>> 16;
		return h & 0x7fffffff;
	}

	/** 0〜1 の決定的な乱数。 */
	public static double rand(int x, int y, int z) {
		return hash(x, y, z) / 2147483648.0;
	}
}
