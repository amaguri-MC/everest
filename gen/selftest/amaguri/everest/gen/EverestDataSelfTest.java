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
		System.out.println("ALL PASS");
	}
}
