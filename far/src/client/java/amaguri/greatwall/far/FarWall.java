package amaguri.greatwall.far;

import amaguri.greatwall.core.GwRoute;

/**
 * 遠くの長城（Minecraft に依存しない）。道を幅7の帯、塔を箱にして、遠景の地面に沿わせて出す。
 * 粗い地面に埋まらないように、上面は「deck」と「描いている地面＋壁の高さ」の高い方にする。
 */
public final class FarWall {
	/** 帯の点の間隔（道の添字）と、まとめて間引く単位。 */
	static final int BASE = 8, CHUNK = 512;
	static final float HALF = 3.5f;
	/** 粗さを倍にする距離（帯の間隔 8→16→32→64）。 */
	static final float[] LOD_DIST = {1200f, 3000f, 7000f};
	/** 煉瓦・崩れ・土の色。塔は少し暗く。 */
	static final int[] WALL = {0xB4AFA0, 0x9F9A8A, 0xCFAA70};
	static final int[] TOWER = {0x99958A, 0x87837A, 0xB28A56};

	private final GwRoute route;
	private final Chunk[] chunks;
	/** 最後のフレームの統計。 */
	public int lastQuads;

	private record Chunk(int s0, int s1, double mx, double my, double mz, double rad, GwRoute.Tower[] towers) {}

	private FarWall(GwRoute route, Chunk[] chunks) {
		this.route = route;
		this.chunks = chunks;
	}

	public static FarWall build(GwRoute r) {
		Chunk[] out = new Chunk[(r.total() + CHUNK - 1) / CHUNK];
		for (int c = 0; c < out.length; c++) {
			int s0 = c * CHUNK, s1 = Math.min(r.total(), s0 + CHUNK);
			float[] lo = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, hi = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
			for (int s = s0; s <= s1; s++) {
				float[] p = {r.x[s], r.deck[s], r.z[s]};
				for (int k = 0; k < 3; k++) {
					lo[k] = Math.min(lo[k], p[k]);
					hi[k] = Math.max(hi[k], p[k]);
				}
			}
			double rad = 0.5 * Math.sqrt(sq(hi[0] - lo[0]) + sq(hi[1] - lo[1]) + sq(hi[2] - lo[2])) + 40;
			int from = s0, to = c == out.length - 1 ? s1 + 1 : s1;
			out[c] = new Chunk(s0, s1, (lo[0] + hi[0]) / 2, (lo[1] + hi[1]) / 2, (lo[2] + hi[2]) / 2, rad,
					r.towers.stream().filter(t -> t.s() >= from && t.s() < to).toArray(GwRoute.Tower[]::new));
		}
		return new FarWall(r, out);
	}

	private static double sq(double v) {
		return v * v;
	}

	/** 帯の1点: 左右の角の位置と上下の高さ。 */
	private record Point(float lx, float lz, float rx, float rz, float top, float bottom, boolean far) {}

	private Point point(FarMesh m, FarMesh.Frame f, int s, int stride) {
		int a = Math.max(0, s - 4), b = Math.min(route.total(), s + 4);
		float dx = route.x[b] - route.x[a], dz = route.z[b] - route.z[a];
		float len = (float) Math.max(1e-3, Math.sqrt(dx * dx + dz * dz));
		float nx = -dz / len * HALF, nz = dx / len * HALF;
		float x = route.x[s], z = route.z[s];
		// 前後の区間の中ほどまで地面を見て、間で地面に潜らないようにする
		float g = m.surfaceY(x, z), lowest = g, highest = g;
		for (int t = -1; t <= 1; t += 2) {
			int q = route.clamp(s + t * stride / 2);
			float v = m.surfaceY(route.x[q], route.z[q]);
			lowest = Math.min(lowest, v);
			highest = Math.max(highest, v);
		}
		float h = Math.max(1.5f, Math.min(8f, route.deck[s] - route.ground[s]));
		float top = Math.max(route.deck[s], highest + FarMesh.SINK + h);
		float bottom = Math.min(lowest, route.deck[s] - h) - 3f;
		boolean far = sq(x - f.cx) + sq(z - f.cz) >= sq(f.innerR + HALF);
		return new Point(x + nx, z + nz, x - nx, z - nz, top, bottom, far);
	}

	/** 1フレーム分の頂点を出す。mesh.emit の後に呼ぶ。戻り値は四角形の数。 */
	public int emit(FarMesh m, FarMesh.Frame f, FarMesh.Sink sink) {
		int quads = 0;
		for (Chunk c : chunks) {
			double mx = c.mx - f.cx, my = c.my - f.cy, mz = c.mz - f.cz;
			double dist = Math.sqrt(mx * mx + my * my + mz * mz);
			if (dist + c.rad <= f.innerR) continue;
			if (dist > c.rad) {
				double cos = (mx * f.fx + my * f.fy + mz * f.fz) / dist;
				if (Math.acos(Math.max(-1, Math.min(1, cos))) - Math.asin(c.rad / dist) > f.coneHalf) continue;
			}
			double near = Math.max(0, dist - c.rad);
			int stride = BASE;
			for (float d : LOD_DIST) if (near >= d) stride *= 2;
			Point prev = null;
			for (int s = c.s0; ; s = Math.min(c.s1, s + stride)) {
				Point p = point(m, f, s, stride);
				if (prev != null && p.far && prev.far) quads += band(m, f, sink, prev, p, WALL[route.style[s]]);
				prev = p;
				if (s == c.s1) break;
			}
			for (GwRoute.Tower t : c.towers) quads += tower(m, f, sink, t);
		}
		lastQuads = quads;
		return quads;
	}

	/** 上面と左右の側面。 */
	private int band(FarMesh m, FarMesh.Frame f, FarMesh.Sink sink, Point a, Point b, int color) {
		int q = face(m, f, sink, color, a.lx, a.top, a.lz, a.rx, a.top, a.rz, b.rx, b.top, b.rz, b.lx, b.top, b.lz);
		q += face(m, f, sink, color, a.lx, a.bottom, a.lz, a.lx, a.top, a.lz, b.lx, b.top, b.lz, b.lx, b.bottom, b.lz);
		q += face(m, f, sink, color, b.rx, b.bottom, b.rz, b.rx, b.top, b.rz, a.rx, a.top, a.rz, a.rx, a.bottom, a.rz);
		return q;
	}

	private int tower(FarMesh m, FarMesh.Frame f, FarMesh.Sink sink, GwRoute.Tower t) {
		float x = (float) t.x(), z = (float) t.z();
		if (sq(x - f.cx) + sq(z - f.cz) < sq(f.innerR + 8)) return 0;
		boolean earth = t.style() == GwRoute.EARTH;
		float half = earth ? 4f : 5.5f;
		float g = m.surfaceY(x, z);
		float top = Math.max(t.y(), g + FarMesh.SINK + 5f) + (earth ? 4f : 7f) * (1f - 0.6f * (float) t.ruin());
		float low = Math.min(g, t.y() - 6) - 3f;
		float ax = (float) t.dx() * half, az = (float) t.dz() * half;
		float[] cx = {x + ax - az, x + ax + az, x - ax + az, x - ax - az};
		float[] cz = {z + az + ax, z + az - ax, z - az - ax, z - az + ax};
		int color = TOWER[t.style()];
		int q = face(m, f, sink, color, cx[0], top, cz[0], cx[1], top, cz[1], cx[2], top, cz[2], cx[3], top, cz[3]);
		for (int i = 0; i < 4; i++) {
			int j = (i + 1) % 4;
			q += face(m, f, sink, color, cx[i], low, cz[i], cx[i], top, cz[i], cx[j], top, cz[j], cx[j], low, cz[j]);
		}
		return q;
	}

	private final float[] vx = new float[4], vy = new float[4], vz = new float[4];
	private final int[] vc = new int[4];

	/** 1面を出す（向きに頼らず表裏とも）。 */
	private int face(FarMesh m, FarMesh.Frame f, FarMesh.Sink sink, int color,
			float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3) {
		// 対角線の外積で法線を出し、上向き（側面は視点側）にする
		float ax = x2 - x0, ay = y2 - y0, az = z2 - z0, bx = x3 - x1, by = y3 - y1, bz = z3 - z1;
		float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
		float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
		if (l < 1e-6f) return 0;
		nx /= l;
		ny /= l;
		nz /= l;
		boolean flip = Math.abs(ny) > 0.5f ? ny < 0 : nx * (f.cx - x0) + nz * (f.cz - z0) < 0;
		if (flip) {
			nx = -nx;
			ny = -ny;
			nz = -nz;
		}
		int c = f.shaderLit ? color : shaded(color, FarColors.shade(nx, ny, nz));
		m.transform(x0, y0, z0, c, f, vx, vy, vz, vc, 0);
		m.transform(x1, y1, z1, c, f, vx, vy, vz, vc, 1);
		m.transform(x2, y2, z2, c, f, vx, vy, vz, vc, 2);
		m.transform(x3, y3, z3, c, f, vx, vy, vz, vc, 3);
		for (int k = 0; k < 4; k++) sink.vertex(vx[k], vy[k], vz[k], vc[k], nx, ny, nz);
		if (!f.twoSided) return 1;
		for (int k = 3; k >= 0; k--) sink.vertex(vx[k], vy[k], vz[k], vc[k], -nx, -ny, -nz);
		return 2;
	}

	private static int shaded(int c, float k) {
		return FarColors.rgb(((c >> 16) & 0xff) * k, ((c >> 8) & 0xff) * k, (c & 0xff) * k);
	}
}
