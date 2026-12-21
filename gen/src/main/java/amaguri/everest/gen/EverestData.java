package amaguri.everest.gen;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;

/** 地形データ（jar 内 everest_data/）の遅延読み込み。タイルは 256x256、スレッド安全。 */
public final class EverestData {
	public static final int NO_Y = Integer.MIN_VALUE;
	public static final int NO_CLS = 255;
	private static final int TILE = 256;
	private static final short NO_H = Short.MIN_VALUE;
	/** 近景の端から内側へ、遠景と混ぜる帯の幅（m）。 */
	public static final int BLEND = 300;
	static final int Y_OFFSET = 6820;
	static final int MIN_Y = -2032;
	private static final int[] NO_BOUNDS = new int[0];
	private static final Far NO_FAR = new Far(2, 2, 0, 0, 1, new short[4], new byte[4]);

	/** リソースの取得元（テスト用に差し替え可能）。無ければ null。 */
	public interface Source {
		InputStream open(String path) throws IOException;
	}

	private static volatile EverestData INSTANCE;

	public static EverestData get() {
		EverestData d = INSTANCE;
		if (d == null) {
			synchronized (EverestData.class) {
				d = INSTANCE;
				if (d == null) {
					d = new EverestData(path -> EverestData.class.getResourceAsStream("/everest_data/" + path));
					INSTANCE = d;
				}
			}
		}
		return d;
	}

	private static final short[] EMPTY_H = new short[TILE * TILE];
	private static final byte[] EMPTY_C = new byte[TILE * TILE];
	static {
		java.util.Arrays.fill(EMPTY_H, NO_H);
		java.util.Arrays.fill(EMPTY_C, (byte) 255);
	}

	private final Source source;
	private final ConcurrentHashMap<Long, short[]> hTiles = new ConcurrentHashMap<>();
	private final ConcurrentHashMap<Long, byte[]> cTiles = new ConcurrentHashMap<>();
	private volatile Far far;
	private volatile int[] nearB;
	private volatile JsonObject features;
	private volatile JsonObject meta;

	public EverestData(Source source) {
		this.source = source;
	}

	private static long key(int tx, int tz) {
		return ((long) tx << 32) ^ (tz & 0xFFFFFFFFL);
	}

	/** 近景データ（1m）だけの地表 y。無ければ NO_Y。 */
	int nearY(int x, int z) {
		short v = hTile(Math.floorDiv(x, TILE), Math.floorDiv(z, TILE))[Math.floorMod(z, TILE) * TILE + Math.floorMod(x, TILE)];
		return v == NO_H ? NO_Y : v;
	}

	int nearCls(int x, int z) {
		return cTile(Math.floorDiv(x, TILE), Math.floorDiv(z, TILE))[Math.floorMod(z, TILE) * TILE + Math.floorMod(x, TILE)] & 0xFF;
	}

	/** 近景の範囲（meta.json の x_min 等）{xMin,xMax,zMin,zMax}。無ければ null。 */
	int[] nearBounds() {
		int[] nb = nearB;
		if (nb == null) {
			JsonObject m = meta();
			if (m.has("x_min") && m.has("x_max") && m.has("z_min") && m.has("z_max")) {
				nb = new int[] {m.get("x_min").getAsInt(), m.get("x_max").getAsInt(), m.get("z_min").getAsInt(), m.get("z_max").getAsInt()};
			} else {
				nb = NO_BOUNDS;
			}
			nearB = nb;
		}
		return nb == NO_BOUNDS ? null : nb;
	}

	/** 近景の端から内側へ何 m か（範囲外・範囲不明は -1）。 */
	private int nearEdgeDist(int x, int z) {
		int[] nb = nearBounds();
		if (nb == null || x < nb[0] || x > nb[1] || z < nb[2] || z > nb[3]) return -1;
		return Math.min(Math.min(x - nb[0], nb[1] - x), Math.min(z - nb[2], nb[3] - z));
	}

	public int surfaceY(int x, int z) {
		int near = nearY(x, z);
		Far f = far();
		if (f == null) return near;
		if (near == NO_Y) return f.y(x, z);
		int d = nearEdgeDist(x, z);
		if (d < 0 || d >= BLEND) return near;
		int fy = f.y(x, z);
		if (fy == NO_Y) return near;
		return blend(near, fy, d);
	}

	/** 近景 y と遠景 y を端からの距離 d で線形に混ぜる（d=0 で遠景、d>=BLEND で近景）。 */
	static int blend(int near, int far, int d) {
		if (d >= BLEND) return near;
		if (d <= 0) return far;
		return (int) Math.round(far + (near - (double) far) * d / BLEND);
	}

	public int cls(int x, int z) {
		if (nearY(x, z) != NO_Y) return nearCls(x, z);
		Far f = far();
		return f == null ? NO_CLS : f.cls(x, z);
	}

	/** 近景にデータがあるか、遠景の範囲内なら true。 */
	public boolean inData(int x, int z) {
		if (nearY(x, z) != NO_Y) return true;
		Far f = far();
		return f != null && f.inRange(x, z);
	}

	/** バリア壁を置く範囲 {xMin,xMax,zMin,zMax}（遠景の外周。遠景が無ければ近景の範囲。どちらも無ければ null）。 */
	public int[] wallBounds() {
		Far f = far();
		return f != null ? f.bounds() : nearBounds();
	}

	/** 遠景の読み込み（無ければ null）。 */
	private Far far() {
		Far f = far;
		if (f == null) {
			synchronized (this) {
				f = far;
				if (f == null) {
					f = loadFar();
					far = f == null ? NO_FAR : f;
				}
			}
		}
		return f == NO_FAR ? null : f;
	}

	private Far loadFar() {
		try (InputStream raw = source.open("far.bin")) {
			if (raw == null) return null;
			byte[] b = new GZIPInputStream(raw).readAllBytes();
			return Far.parse(b);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** 遠景（30m 格子）。標高 short と分類 byte をそのまま持つ。 */
	static final class Far {
		final int w, h;
		final float x0, z0, cell;
		final short[] elev;
		final byte[] cls;

		Far(int w, int h, float x0, float z0, float cell, short[] elev, byte[] cls) {
			this.w = w; this.h = h; this.x0 = x0; this.z0 = z0; this.cell = cell; this.elev = elev; this.cls = cls;
		}

		static Far parse(byte[] b) throws IOException {
			if (b.length < 20) throw new IOException("bad far.bin size " + b.length);
			ByteBuffer bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
			int w = bb.getInt();
			int h = bb.getInt();
			float x0 = bb.getFloat();
			float z0 = bb.getFloat();
			float cell = bb.getFloat();
			long n = (long) w * h;
			if (w < 2 || h < 2 || cell <= 0 || n * 3 + 20 != b.length) throw new IOException("bad far.bin header " + w + "x" + h);
			short[] e = new short[(int) n];
			bb.asShortBuffer().get(e);
			bb.position(bb.position() + (int) n * 2);
			byte[] c = new byte[(int) n];
			bb.get(c);
			return new Far(w, h, x0, z0, cell, e, c);
		}

		boolean inRange(int x, int z) {
			double fx = (x - x0) / cell, fz = (z - z0) / cell;
			return fx >= 0 && fx <= w - 1 && fz >= 0 && fz <= h - 1;
		}

		/** 範囲内の整数ブロック座標の {xMin,xMax,zMin,zMax}。 */
		int[] bounds() {
			return new int[] {(int) Math.ceil(x0), (int) Math.floor(x0 + (w - 1) * (double) cell),
					(int) Math.ceil(z0), (int) Math.floor(z0 + (h - 1) * (double) cell)};
		}

		/** 双一次補間した地表 y。範囲外・データなしは NO_Y。 */
		int y(int x, int z) {
			double fx = (x - x0) / cell, fz = (z - z0) / cell;
			if (fx < 0 || fx > w - 1 || fz < 0 || fz > h - 1) return NO_Y;
			int i = Math.min((int) fx, w - 2), j = Math.min((int) fz, h - 2);
			double tx = fx - i, tz = fz - j;
			double sum = 0, wsum = 0;
			for (int k = 0; k < 4; k++) {
				int ci = i + (k & 1), cj = j + (k >> 1);
				short e = elev[cj * w + ci];
				if (e == NO_H) continue;
				double wt = ((k & 1) == 0 ? 1 - tx : tx) * ((k >> 1) == 0 ? 1 - tz : tz);
				sum += e * wt;
				wsum += wt;
			}
			if (wsum <= 1e-9) return NO_Y;
			int y = (int) Math.round(sum / wsum) - Y_OFFSET;
			return Math.max(y, MIN_Y + 4);
		}

		/** 最近傍の分類。標高があるのに分類なしなら岩(0)。範囲外は 255。 */
		int cls(int x, int z) {
			int i = (int) Math.round((x - x0) / cell), j = (int) Math.round((z - z0) / cell);
			if (i < 0 || i >= w || j < 0 || j >= h) return NO_CLS;
			int c = cls[j * w + i] & 0xFF;
			if (c == NO_CLS && y(x, z) != NO_Y) return 0;
			return c;
		}
	}

	/** meta.json の x_min 等。無ければ空。 */
	public JsonObject meta() {
		JsonObject m = meta;
		if (m == null) {
			m = readJson("meta.json");
			meta = m;
		}
		return m;
	}

	public JsonObject features() {
		JsonObject f = features;
		if (f == null) {
			f = readJson("features.json");
			features = f;
		}
		return f;
	}

	private JsonObject readJson(String name) {
		try (InputStream in = source.open(name)) {
			if (in == null) return new JsonObject();
			return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private short[] hTile(int tx, int tz) {
		return hTiles.computeIfAbsent(key(tx, tz), k -> loadH(tx, tz));
	}

	private byte[] cTile(int tx, int tz) {
		return cTiles.computeIfAbsent(key(tx, tz), k -> loadC(tx, tz));
	}

	private short[] loadH(int tx, int tz) {
		try (InputStream raw = source.open("h/" + tx + "_" + tz + ".bin")) {
			if (raw == null) return EMPTY_H;
			byte[] b = new GZIPInputStream(raw).readAllBytes();
			return decodeHeights(b);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private byte[] loadC(int tx, int tz) {
		try (InputStream raw = source.open("c/" + tx + "_" + tz + ".bin")) {
			if (raw == null) return EMPTY_C;
			byte[] b = new GZIPInputStream(raw).readAllBytes();
			if (b.length != TILE * TILE) throw new IOException("bad class tile size " + b.length);
			return b;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** 行ごとの差分符号化を戻す。差分は int16 で桁あふれするので (short) に戻して足す。 */
	static short[] decodeHeights(byte[] b) throws IOException {
		if (b.length != TILE * TILE * 2) throw new IOException("bad height tile size " + b.length);
		short[] out = new short[TILE * TILE];
		for (int row = 0; row < TILE; row++) {
			short prev = 0;
			for (int col = 0; col < TILE; col++) {
				int i = (row * TILE + col) * 2;
				short d = (short) ((b[i] & 0xFF) | (b[i + 1] << 8));
				short v = col == 0 ? d : (short) (prev + d);
				out[row * TILE + col] = v;
				prev = v;
			}
		}
		return out;
	}

	/** 自己テスト用: 行ごと差分符号化（int16 で桁あふれさせる）。 */
	static byte[] encodeHeights(short[] v) {
		byte[] b = new byte[TILE * TILE * 2];
		for (int row = 0; row < TILE; row++) {
			for (int col = 0; col < TILE; col++) {
				short cur = v[row * TILE + col];
				short d = col == 0 ? cur : (short) (cur - v[row * TILE + col - 1]);
				int i = (row * TILE + col) * 2;
				b[i] = (byte) d;
				b[i + 1] = (byte) (d >> 8);
			}
		}
		return b;
	}
}
