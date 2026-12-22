import amaguri.greatwall.core.GwData;
import amaguri.greatwall.core.GwRoute;
import amaguri.greatwall.wall.Blk;
import amaguri.greatwall.wall.Blk.Mat;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;

/**
 * 確認用の絵。使い方: WallView 出力フォルダ 名前:種類:s[:左右][:距離] ...
 * 種類 air=斜め上 / eye=歩き目線(西向き) / back=歩き目線(東向き) / cut=横からの断面 / side=外側の下から
 */
public final class WallView {
	static final int WD = 1100, HI = 700;
	static final double[] SUN = norm(0.45, 0.75, -0.48);
	static World w;
	static int bx, by, bz, nx, ny, nz;
	static int[] cells;
	static byte[] cls;

	static double[] norm(double x, double y, double z) {
		double l = Math.sqrt(x * x + y * y + z * z);
		return new double[]{x / l, y / l, z / l};
	}

	static void load(double cx, double cz, int half, int y0, int y1) {
		bx = (int) cx - half;
		bz = (int) cz - half;
		by = y0;
		nx = nz = 2 * half;
		ny = y1 - y0;
		cells = new int[nx * ny * nz];
		cls = new byte[nx * nz];
		for (int i = 0; i < nx; i++) for (int k = 0; k < nz; k++) {
			cls[k * nx + i] = (byte) w.grid.cls(bx + i, bz + k);
			int wy = w.grid.waterY(bx + i, bz + k);
			for (int j = 0; j < ny; j++) {
				int b = w.at(bx + i, by + j, bz + k);
				cells[(k * nx + i) * ny + j] = b == 0 && by + j <= wy ? -3 : b;
			}
		}
	}

	static int cell(int x, int y, int z) {
		return x < 0 || y < 0 || z < 0 || x >= nx || y >= ny || z >= nz ? 0 : cells[(z * nx + x) * ny + y];
	}

	/** [t, 面(0x 1y 2z), 半マスx,y,z] 当たらなければ null。 */
	static double[] trace(double ox, double oy, double oz, double dx, double dy, double dz, double max) {
		// 半ブロック単位の DDA
		double px = (ox - bx) * 2, py = (oy - by) * 2, pz = (oz - bz) * 2;
		int x = fl(px), y = fl(py), z = fl(pz), sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1, ax = 1;
		double ix = Math.abs(0.5 / dx), iy = Math.abs(0.5 / dy), iz = Math.abs(0.5 / dz);
		double tx = (sx > 0 ? x + 1 - px : px - x) * ix, ty = (sy > 0 ? y + 1 - py : py - y) * iy, tz = (sz > 0 ? z + 1 - pz : pz - z) * iz, t = 0;
		while (t < max) {
			if (sx > 0 && x >= 2 * nx || sx < 0 && x < 0 || sy > 0 && y >= 2 * ny || sy < 0 && y < 0 || sz > 0 && z >= 2 * nz || sz < 0 && z < 0) return null;
			int b = cell(x >> 1, y >> 1, z >> 1);
			if (b != 0 && x >= 0 && y >= 0 && z >= 0) {
				if (b < 0 || Blk.solid(b, x & 1, y & 1, z & 1)) return new double[]{t, ax, b, x >> 1, y >> 1, z >> 1};
				if (Blk.mat(b).soft()) {
					double q = soft(b, px / 2 + dx * t - (x >> 1), py / 2 + dy * t - (y >> 1), pz / 2 + dz * t - (z >> 1), dx, dy, dz, Math.min(tx, Math.min(ty, tz)) - t, x >> 1, z >> 1);
					if (q >= 0) return new double[]{t + q, 3, b, x >> 1, y >> 1, z >> 1};
				}
			}
			if (tx <= ty && tx <= tz) {
				t = tx;
				tx += ix;
				x += sx;
				ax = 0;
			} else if (ty <= tz) {
				t = ty;
				ty += iy;
				y += sy;
				ax = 1;
			} else {
				t = tz;
				tz += iz;
				z += sz;
				ax = 2;
			}
		}
		return null;
	}

	/** 草・はしご・看板のおおまかな形。 */
	static double soft(int b, double x, double y, double z, double dx, double dy, double dz, double len, int cx, int cz) {
		for (double q = 0; q < len; q += 0.03) {
			double a = x + dx * q, h = y + dy * q, c = z + dz * q;
			Mat m = Blk.mat(b);
			if (m == Mat.LADDER) {
				int d = Blk.dir(b);
				double back = d == Blk.E ? a : d == Blk.W ? 1 - a : d == Blk.S ? c : 1 - c, side = d < 2 ? c : a;
				if (back < 0.12 && (Math.abs(side - 0.15) < 0.07 || Math.abs(side - 0.85) < 0.07 || h * 4 % 1 < 0.4)) return q;
			} else if (m == Mat.SIGN) {
				double r = Math.toRadians(Blk.dir(b) * 22.5), u = (a - 0.5) * Math.cos(r) + (c - 0.5) * Math.sin(r), v = -(a - 0.5) * Math.sin(r) + (c - 0.5) * Math.cos(r);
				if (Math.abs(v) < 0.05 && (h > 0.5 && Math.abs(u) < 0.5 || Math.abs(u) < 0.05)) return q;
			} else if (Math.min(Math.abs(a - c), Math.abs(a + c - 1)) < 0.03) {
				int k = (int) (a * 16);
				if (h < 0.25 + 0.6 * GwData.rand(cx * 16 + k, b, cz) && (k & 1) == 0) return q;
			}
		}
		return -1;
	}

	static int fl(double v) {
		return (int) Math.floor(v);
	}

	static double[] shade(double ox, double oy, double oz, double dx, double dy, double dz) {
		double[] h = trace(ox, oy, oz, dx, dy, dz, 500);
		double sky = Math.max(0, dy);
		double[] fog = {0.72 + 0 * sky, 0.82, 0.93};
		if (h == null) return new double[]{0.62 - 0.25 * sky, 0.77 - 0.17 * sky, 0.95};
		double t = h[0], x = ox + dx * t, y = oy + dy * t, z = oz + dz * t;
		int b = (int) h[2], ax = (int) h[1], cx = (int) h[3], cy = (int) h[4], cz = (int) h[5];
		double n0 = ax == 0 ? -Math.signum(dx) : 0, n1 = ax == 1 ? -Math.signum(dy) : ax == 3 ? 1 : 0, n2 = ax == 2 ? -Math.signum(dz) : 0;
		int rgb = b == -3 ? 0x3F6FB5 : b == -2 ? new int[]{0x6E8C4C, 0x858585, 0xB08A58, 0xDACFA2, 0x9A9078, 0x958A55}[cls[cz * nx + cx]] : Blk.mat(b).rgb;
		double u = ax == 0 ? z : x, v = ax == 1 ? z : y, tex = 1;
		int tu = fl(u * 16), tv = fl(v * 16);
		tex += (GwData.rand(tu, ax, tv) - 0.5) * 0.10 + (GwData.rand(cx, cy, cz) - 0.5) * 0.05;
		if (b > 0) {
			String m = Blk.mat(b).name();
			boolean dark = false;
			int pu = Math.floorMod(tu, 16), pv = Math.floorMod(tv, 16);
			if (m.contains("BRICKS") && !m.contains("MUD")) dark = pv % 8 == 0 || (pu + (pv < 8 ? 0 : 8)) % 16 == 0;
			else if (m.contains("MUD_BRICKS")) dark = pv % 5 == 0 || (pu + (pv / 5) * 5) % 8 == 0;
			else if (m.contains("TILES")) dark = pv % 8 == 0 || pu % 8 == 0;
			else if (m.contains("POLISHED")) dark = pv == 0 || pu == 0;
			else if (m.contains("COBBLE")) dark = GwData.rand(tu / 3, 5, tv / 3) < 0.25;
			else if (m.contains("PLANKS")) dark = pv % 4 == 0;
			else if (m.contains("CRACKED")) dark = GwData.rand(tu / 2, 6, tv) < 0.12;
			if (dark) tex *= 0.78;
		}
		double e = 1e-3, qx = x + n0 * e, qy = y + n1 * e, qz = z + n2 * e, lit = Math.max(0, n0 * SUN[0] + n1 * SUN[1] + n2 * SUN[2]);
		if (lit > 0 && trace(qx, qy, qz, SUN[0], SUN[1], SUN[2], 60) != null) lit = 0;
		double ao = 0;
		for (int k = 0; k < 6; k++) {
			double r1 = GwData.rand(tu, k, tv + ax * 99) * 2 * Math.PI, r2 = GwData.rand(tu + 7, k, tv), s = Math.sqrt(r2), c = Math.sqrt(1 - r2) + 0.05;
			double p = Math.cos(r1) * s, q = Math.sin(r1) * s;
			double[] d = ax == 0 ? new double[]{n0 * c, p, q} : ax == 2 ? new double[]{p, q, n2 * c} : new double[]{p, n1 * c, q};
			if (trace(qx, qy, qz, d[0] + 1e-9, d[1] + 1e-9, d[2] + 1e-9, 5) == null) ao++;
		}
		double l = 0.22 + 0.33 * ao / 6 + 0.62 * lit, f = 1 - Math.exp(-t / 700);
		double[] o = new double[3];
		for (int k = 0; k < 3; k++) o[k] = Math.min(1, (rgb >> 16 - 8 * k & 255) / 255.0 * tex * l * (k == 2 ? 1.05 : 1.1)) * (1 - f) + fog[k] * f;
		return o;
	}

	static void render(File f, double[] eye, double[] at, double fov) throws Exception {
		double[] d = norm(at[0] - eye[0], at[1] - eye[1], at[2] - eye[2]), r = norm(-d[2], 0, d[0]);
		double[] up = {-r[2] * d[1], r[2] * d[0] - r[0] * d[2], r[0] * d[1]};
		if (up[1] < 0) for (int i = 0; i < 3; i++) up[i] = -up[i];
		double k = Math.tan(Math.toRadians(fov) / 2);
		BufferedImage im = new BufferedImage(WD, HI, BufferedImage.TYPE_INT_RGB);
		IntStream.range(0, HI).parallel().forEach(j -> {
			for (int i = 0; i < WD; i++) {
				double a = (2.0 * i / WD - 1) * k, b = (1 - 2.0 * j / HI) * k * HI / WD;
				double[] v = norm(d[0] + r[0] * a + up[0] * b, d[1] + up[1] * b, d[2] + r[2] * a + up[2] * b);
				double[] c = shade(eye[0], eye[1], eye[2], v[0] + 1e-9, v[1] + 1e-9, v[2] + 1e-9);
				im.setRGB(i, j, (int) (255 * c[0]) << 16 | (int) (255 * c[1]) << 8 | (int) (255 * c[2]));
			}
		});
		ImageIO.write(im, "png", f);
	}

	public static void main(String[] a) throws Exception {
		w = new World();
		GwRoute r = GwData.route();
		for (int q = 1; q < a.length; q++) {
			String[] p = a[q].split(":");
			int s = r.clamp(w.plan.landmarks().getOrDefault(p[2], p[2].matches("\\d+") ? Integer.parseInt(p[2]) : 0));
			double side = p.length > 3 ? Double.parseDouble(p[3]) : 1, dist = p.length > 4 ? Double.parseDouble(p[4]) : 60;
			double[] t = WallCheck.pt(r, s, 0);
			int s2 = r.clamp(s + 3), s1 = r.clamp(s - 3);
			double dx = r.x[s2] - r.x[s1], dz = r.z[s2] - r.z[s1], l = Math.hypot(dx, dz), y = w.plan.deck(s);
			dx /= l;
			dz /= l;
			int half = p[1].equals("cut") ? 40 : 170;
			int lo = (int) y - (p[1].equals("cut") ? 40 : 130);
			load(t[0], t[1], half, lo, (int) y + 110);
			File f = new File(a[0], p[0] + ".png");
			double[] at = {t[0], y + 1, t[1]}, eye;
			double fov = 65;
			switch (p[1]) {
				case "air" -> eye = new double[]{t[0] - dx * dist * 0.75 - dz * side * dist * 0.6, y + dist * 0.55, t[1] - dz * dist * 0.75 + dx * side * dist * 0.6};
				case "side" -> eye = new double[]{t[0] - dx * dist * 0.5 - dz * side * dist, y + 4, t[1] - dz * dist * 0.5 + dx * side * dist};
				case "eye", "back" -> {
					int g = p[1].equals("eye") ? 1 : -1;
					double[] c = WallCheck.pt(r, r.clamp(s + 14 * g), 0);
					eye = new double[]{t[0], y + 1.7, t[1]};
					at = new double[]{c[0], w.plan.deck(r.clamp(s + 14 * g)) + 1.3, c[1]};
					fov = 80;
				}
				default -> { // 断面: s より手前を消して道に沿って見る
					for (int i = 0; i < nx; i++) for (int k = 0; k < nz; k++) if ((bx + i + 0.5 - t[0]) * dx + (bz + k + 0.5 - t[1]) * dz < 0) for (int j = 0; j < ny; j++) cells[(k * nx + i) * ny + j] = 0;
					eye = new double[]{t[0] - dx * 22, y + 2, t[1] - dz * 22};
					at = new double[]{t[0], y - 2, t[1]};
					fov = 55;
				}
			}
			while (p[1].matches("air|side") && w.surface((int) eye[0], (int) eye[2]) > eye[1] - 4) eye[1] += 4;
			render(f, eye, at, fov);
			System.out.println(f);
		}
	}
}
