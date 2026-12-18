package amaguri.everest.gen;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;

/** 地形データ（jar 内 everest_data/）の遅延読み込み。タイルは 256x256、スレッド安全。 */
public final class EverestData {
	public static final int NO_Y = Integer.MIN_VALUE;
	public static final int NO_CLS = 255;
	private static final int TILE = 256;
	private static final short NO_H = Short.MIN_VALUE;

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
	private volatile JsonObject features;
	private volatile JsonObject meta;

	public EverestData(Source source) {
		this.source = source;
	}

	private static long key(int tx, int tz) {
		return ((long) tx << 32) ^ (tz & 0xFFFFFFFFL);
	}

	public int surfaceY(int x, int z) {
		short v = hTile(Math.floorDiv(x, TILE), Math.floorDiv(z, TILE))[Math.floorMod(z, TILE) * TILE + Math.floorMod(x, TILE)];
		return v == NO_H ? NO_Y : v;
	}

	public int cls(int x, int z) {
		return cTile(Math.floorDiv(x, TILE), Math.floorDiv(z, TILE))[Math.floorMod(z, TILE) * TILE + Math.floorMod(x, TILE)] & 0xFF;
	}

	public boolean inData(int x, int z) {
		return surfaceY(x, z) != NO_Y;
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
