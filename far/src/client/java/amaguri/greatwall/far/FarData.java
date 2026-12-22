package amaguri.greatwall.far;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.GZIPInputStream;

/** gw_data/far.bin（形式は CONTRACT.md）。Minecraft に依存しない。 */
public final class FarData {
	public static final short NODATA = -32768;

	public final int w;
	public final int h;
	/** セル(0,0)の中心のブロック座標（X=東, Z=南, X=東の世界座標）。 */
	public final float x0;
	public final float z0;
	public final float cell;
	/** 標高(m)。並びは z 行ごと（行内 x 増加）。 */
	public final short[] elev;
	/** 種類（GwData の地表の種類 0〜5、6=水面）。 */
	public final byte[] cls;

	public FarData(int w, int h, float x0, float z0, float cell, short[] elev, byte[] cls) {
		if (w < 2 || h < 2 || elev.length != w * h || cls.length != w * h) throw new IllegalArgumentException("far: サイズが不正");
		this.w = w;
		this.h = h;
		this.x0 = x0;
		this.z0 = z0;
		this.cell = cell;
		this.elev = elev;
		this.cls = cls;
	}

	public static FarData read(InputStream gz) throws IOException {
		byte[] raw;
		try (DataInputStream in = new DataInputStream(new GZIPInputStream(gz, 1 << 16))) {
			raw = in.readAllBytes();
		}
		if (raw.length < 20) throw new IOException("far.bin が短い");
		ByteBuffer b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
		int w = b.getInt();
		int h = b.getInt();
		float x0 = b.getFloat();
		float z0 = b.getFloat();
		float cell = b.getFloat();
		long n = (long) w * h;
		if (w < 2 || h < 2 || 20 + 3 * n != raw.length) throw new IOException("far.bin のサイズが合わない: " + raw.length);
		short[] elev = new short[(int) n];
		b.asShortBuffer().get(elev);
		byte[] cls = new byte[(int) n];
		System.arraycopy(raw, (int) (20 + 2 * n), cls, 0, (int) n);
		return new FarData(w, h, x0, z0, cell, elev, cls);
	}

	public int elevAt(int i, int j) {
		return elev[j * w + i];
	}

	public int clsAt(int i, int j) {
		return cls[j * w + i] & 0xff;
	}
}
