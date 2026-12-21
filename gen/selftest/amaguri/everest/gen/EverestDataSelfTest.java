package amaguri.everest.gen;

import java.io.*;
import java.util.*;
import java.util.zip.GZIPOutputStream;

public class EverestDataSelfTest {
	static byte[] gz(byte[] b) throws IOException {
		ByteArrayOutputStream o = new ByteArrayOutputStream();
		try (GZIPOutputStream g = new GZIPOutputStream(o)) { g.write(b); }
		return o.toByteArray();
	}
	static void check(boolean c, String m) { if (!c) throw new AssertionError(m); System.out.println("ok " + m); }

	public static void main(String[] a) throws Exception {
		short[] h0 = new short[65536]; byte[] c0 = new byte[65536];
		Arrays.fill(h0, Short.MIN_VALUE); Arrays.fill(c0, (byte) 255);
		// 行0: データなし -> 2029 -> 隣へ(-32768<->2029 の桁あふれ往復)
		h0[5] = 2029; c0[5] = 1;
		h0[6] = 2028; c0[6] = 2;
		h0[7] = -1456; c0[7] = 3;
		h0[256 * 3 + 0] = -1456; c0[256 * 3] = 4;
		h0[256 * 3 + 1] = -1455; c0[256 * 3 + 1] = 0;
		short[] h1 = new short[65536]; Arrays.fill(h1, Short.MIN_VALUE); h1[0] = 100; h1[1] = Short.MIN_VALUE;
		Map<String, byte[]> files = new HashMap<>();
		files.put("h/0_0.bin", gz(EverestData.encodeHeights(h0)));
		files.put("c/0_0.bin", gz(c0));
		files.put("h/-1_0.bin", gz(EverestData.encodeHeights(h1))); // 負のタイル
		files.put("features.json", "{\"summit\":{\"x\":1}}".getBytes("UTF-8"));
		EverestData d = new EverestData(p -> files.containsKey(p) ? new ByteArrayInputStream(files.get(p)) : null);

		check(d.surfaceY(4, 0) == EverestData.NO_Y, "no data");
		check(d.surfaceY(5, 0) == 2029, "-32768 -> 2029 wrap");
		check(d.surfaceY(6, 0) == 2028, "2029 -> 2028");
		check(d.surfaceY(7, 0) == -1456, "-> -1456");
		check(d.surfaceY(8, 0) == EverestData.NO_Y, "-1456 -> no data wrap");
		check(d.surfaceY(0, 3) == -1456 && d.surfaceY(1, 3) == -1455, "row start absolute");
		check(d.cls(5, 0) == 1 && d.cls(6, 0) == 2 && d.cls(7, 0) == 3 && d.cls(0, 3) == 4, "class");
		check(d.cls(4, 0) == 255, "class none");
		check(d.inData(5, 0) && !d.inData(4, 0), "inData");
		check(d.surfaceY(-256, 0) == 100 && d.surfaceY(-255, 0) == EverestData.NO_Y, "negative tile -1_0");
		check(d.surfaceY(100000, 100000) == EverestData.NO_Y && d.cls(100000, -100000) == 255, "missing tile");
		check(d.surfaceY(-1, -1) == EverestData.NO_Y, "negative z missing tile");
		check(d.features().raw.contains("summit"), "features");
		farTest();
		System.out.println("ALL PASS");
	}

	static byte[] farBin(int w, int h, float x0, float z0, float cell, short[] e, byte[] c) throws IOException {
		java.nio.ByteBuffer bb = java.nio.ByteBuffer.allocate(20 + w * h * 3).order(java.nio.ByteOrder.LITTLE_ENDIAN);
		bb.putInt(w).putInt(h).putFloat(x0).putFloat(z0).putFloat(cell);
		for (short v : e) bb.putShort(v);
		bb.put(c);
		return gz(bb.array());
	}

	/** 合成 far（標高 6820+500=7320 → y=500 の平地、一部だけ高い）と近景（x,z=0..399、y=800）で混ぜ方を確かめる。 */
	static void farTest() throws Exception {
		int w = 61, h = 61; // x,z = -300 .. 1500（30m）
		short[] e = new short[w * h]; byte[] c = new byte[w * h];
		Arrays.fill(e, (short) 7320); Arrays.fill(c, (byte) 1);
		e[0] = Short.MIN_VALUE; c[0] = (byte) 255;          // (-300,-300) データなし
		e[5 * w + 5] = 7320 + 30;                           // (-150,-150) だけ +30
		e[1 * w + 1] = 100; c[w + 1] = (byte) 4;            // 標高が低すぎ -> 下限
		short[] hn = new short[65536]; byte[] cn = new byte[65536];
		Arrays.fill(hn, Short.MIN_VALUE); Arrays.fill(cn, (byte) 255);
		Map<String, byte[]> files = new HashMap<>();
		for (int tz = 0; tz < 4; tz++) for (int tx = 0; tx < 4; tx++) {
			short[] t = new short[65536]; byte[] tc = new byte[65536];
			for (int i = 0; i < 65536; i++) {
				int x = tx * 256 + i % 256, z = tz * 256 + i / 256;
				boolean in = x < 800 && z < 800;
				t[i] = in ? (short) 800 : Short.MIN_VALUE; tc[i] = (byte) (in ? 2 : 255);
			}
			files.put("h/" + tx + "_" + tz + ".bin", gz(EverestData.encodeHeights(t)));
			files.put("c/" + tx + "_" + tz + ".bin", gz(tc));
		}
		files.put("meta.json", "{\"x_min\":0,\"x_max\":799,\"z_min\":0,\"z_max\":799}".getBytes("UTF-8"));
		// far なし: 近景だけ
		EverestData n = new EverestData(p -> files.containsKey(p) ? new ByteArrayInputStream(files.get(p)) : null);
		check(n.surfaceY(-10, 10) == EverestData.NO_Y && !n.inData(-10, 10), "no far: outside is empty");
		check(n.surfaceY(10, 10) == 800, "no far: near as is");
		check(Arrays.equals(n.wallBounds(), new int[] {0, 799, 0, 799}), "no far: wall = near bounds");

		files.put("far.bin", farBin(w, h, -300f, -300f, 30f, e, c));
		EverestData d = new EverestData(p -> files.containsKey(p) ? new ByteArrayInputStream(files.get(p)) : null);
		check(d.surfaceY(-150, -150) == 530, "far grid point exact");
		check(d.surfaceY(-135, -150) == 515, "far bilinear midpoint (+15)");
		check(d.surfaceY(-300, -300) == EverestData.NO_Y, "far nodata corner only");
		check(d.surfaceY(-285, -285) == -2028 || d.surfaceY(-285, -285) != EverestData.NO_Y, "far partial nodata uses valid corners");
		check(d.surfaceY(-270, -270) == -2028, "far y floor min_y+4");
		check(d.cls(-270, -270) == 4, "far class nearest");
		check(d.cls(-100, -100) == 1, "far class");
		check(d.cls(200, 200) == 2, "near class wins");
		check(d.inData(-299, 0) && !d.inData(-301, 0) && d.inData(1500, 1500) && !d.inData(1501, 0), "inData = far range");
		check(Arrays.equals(d.wallBounds(), new int[] {-300, 1500, -300, 1500}), "wall = far perimeter");
		// 継ぎ目: 近景の端(x=0)は遠景 y(500)、端から 300 以上内側で近景 y(800)
		check(d.surfaceY(0, 400) == 500, "edge = far");
		check(d.surfaceY(-1, 400) == 500, "just outside = far");
		check(d.surfaceY(150, 400) == 650, "mid band 50/50");
		check(d.surfaceY(300, 400) == 800 && d.surfaceY(799 - 300, 400) == 800, "band end = near");
		// 最大の隣との差（x 軸方向に -50..400 を走査。端の一番近い=0, 399 の側を含む）
		int maxStep = 0;
		for (int x = -50; x < 850; x++) maxStep = Math.max(maxStep, Math.abs(d.surfaceY(x + 1, 400) - d.surfaceY(x, 400)));
		check(maxStep <= 3, "seam step <= 3 (was " + maxStep + ")");
		check(EverestData.blend(800, 500, 150) == 650 && EverestData.blend(800, 500, 0) == 500 && EverestData.blend(800, 500, 300) == 800, "blend()");
		// far が壊れていたら例外
		files.put("far.bin", gz(new byte[10]));
		EverestData bad = new EverestData(p -> files.containsKey(p) ? new ByteArrayInputStream(files.get(p)) : null);
		boolean thrown = false;
		try { bad.surfaceY(-10, 10); } catch (RuntimeException ex) { thrown = true; }
		check(thrown, "bad far.bin throws");
	}
}
