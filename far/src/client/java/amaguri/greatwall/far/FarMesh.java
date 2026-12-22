package amaguri.greatwall.far;

/**
 * 遠景のメッシュ（Minecraft に依存しない）。起動時に1回、32×32 セルのパッチごとに粗さ 1/2/4/8 セルの4段を作ってキャッシュし、
 * 毎フレーム {@link #emit} でカメラに近い順に粗さを選んで頂点を出す。
 *
 * <p>描画距離の外の山は数 km〜数十 km 先にあり、バニラの投影の奥行き上限（depthFar）を超える。そこで各頂点を
 * カメラからの光線に沿って近づける（距離 d → d'、単調増加・境目までは等倍）。頂点が同じ光線上にあるので画面上の形は変わらず、
 * 奥行きの順も保たれる。
 */
public final class FarMesh {
	public static final int PATCH = 32;
	static final int[] STEPS = {1, 2, 4, 8, 16};
	/** 遠景を下げる量（描画距離の境目の隙間を目立たなくする）。 */
	public static final float SINK = 3f;
	/** 粗さの切り替え距離（パッチのいちばん近い点までの水平距離, m）。 */
	static final float[] LOD_DIST = {1800f, 4500f, 10000f, 20000f};
	/** 画面の向きの円錐の半角（投影行列が分からないときの値。広めの FOV・横長の画面でも欠けない）。 */
	static final double CONE_HALF_DEFAULT = Math.toRadians(78);
	/** 投影から求めた半角に足す余裕。 */
	static final double CONE_MARGIN = Math.toRadians(6);

	public interface Sink {
		void vertex(float x, float y, float z, int argb);

		/** 法線つき（シェーダー用の描き方で使う）。(nx,ny,nz) は面の向き（正規化済み、ワールドの向き）。 */
		default void vertex(float x, float y, float z, int argb, float nx, float ny, float nz) {
			vertex(x, y, z, argb);
		}
	}

	/** 1フレームの条件。 */
	public static final class Frame {
		final double cx, cy, cz;
		final double fx, fy, fz;
		final float innerR;
		final float depthFar;
		final float day;
		final boolean twoSided;
		double coneHalf = CONE_HALF_DEFAULT;
		/** シェーダー（Iris）が陰影・霧・昼夜を付けるとき true: 色は陰影なし・空気遠近なし・明るさ 1 で出す。 */
		boolean shaderLit;

		/**
		 * @param xRot     カメラの上下角(度, 下向きが正)
		 * @param yRot     カメラの水平角(度, マイクラの yaw)
		 * @param innerR   これより内側(水平距離)は描かない = (描画距離チャンク数 −1)×16
		 * @param depthFar 投影の奥行き上限（0 以下なら innerR から推定）
		 * @param day      明るさ(0〜1)
		 */
		public Frame(double cx, double cy, double cz, float xRot, float yRot, float innerR, float depthFar, float day, boolean twoSided) {
			this.cx = cx;
			this.cy = cy;
			this.cz = cz;
			double p = Math.toRadians(xRot), yw = Math.toRadians(yRot);
			this.fx = -Math.sin(yw) * Math.cos(p);
			this.fy = -Math.sin(p);
			this.fz = Math.cos(yw) * Math.cos(p);
			this.innerR = Math.max(16f, innerR);
			this.depthFar = depthFar > 0 ? depthFar : (this.innerR + 16f) * 4f;
			this.day = Math.max(0f, Math.min(1f, day));
			this.twoSided = twoSided;
		}

		public Frame withShaderLighting(boolean on) {
			shaderLit = on;
			return this;
		}

		/** 投影行列の m00・m11（= 1/tan(横の半角)・1/tan(縦の半角)）から、画面の対角を包む円錐の半角を決める。 */
		public Frame withProjection(float m00, float m11) {
			if (m00 > 0 && m11 > 0 && Float.isFinite(m00) && Float.isFinite(m11)) {
				double tx = 1.0 / m00, ty = 1.0 / m11;
				coneHalf = Math.min(Math.toRadians(89), Math.atan(Math.sqrt(tx * tx + ty * ty)) + CONE_MARGIN);
			}
			return this;
		}
	}

	/** パッチのある粗さの格子。 */
	static final class Lod {
		final int nx, nz;
		final float[] wx, wz; // 列・行のワールド座標
		final float[] y;      // nz*nx、NaN=データなし
		final int[] rgb;      // 陰影を焼き込んだ色
		final int[] rgbFlat;  // 陰影なしの色（シェーダー用）
		final boolean[] water; // 水面の頂点
		final float[] nrm;    // 法線 nx,ny,nz の並び

		Lod(int nx, int nz) {
			this.nx = nx;
			this.nz = nz;
			this.wx = new float[nx];
			this.wz = new float[nz];
			this.y = new float[nx * nz];
			this.rgb = new int[nx * nz];
			this.rgbFlat = new int[nx * nz];
			this.water = new boolean[nx * nz];
			this.nrm = new float[nx * nz * 3];
		}
	}

	static final class Patch {
		final float minX, maxX, minZ, maxZ;
		float minY = Float.POSITIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
		final Lod[] lods = new Lod[STEPS.length];
		boolean empty = true;

		Patch(float minX, float maxX, float minZ, float maxZ) {
			this.minX = minX;
			this.maxX = maxX;
			this.minZ = minZ;
			this.maxZ = maxZ;
		}
	}

	final Patch[] patches;
	final int px, pz;
	final int maxVerts;
	/** 毎フレームのパッチの粗さ（-1 = 描画距離の内側, 0〜 = STEPS の番号）と、描くかどうか。 */
	private final int[] frameLod;
	private final boolean[] frameDraw;
	// emit 用の作業領域（描画スレッドだけで使う）
	private final float[] tx, ty, tz;
	private final int[] tc;
	private final float[] bx, by, bz;
	private final int[] bc;
	private boolean[] tw; // 同じく水面かどうか
	private float[] twY; // 同じく高さ
	private float[] tn; // いま出しているパッチの法線（Lod.nrm を指す）

	// 奥行きの圧縮の係数（depthFar・innerR が変わったときだけ解き直す）
	private float cacheR = -1, cacheF = -1;
	private float compR1, compS;
	private static final float COMP_DMAX = 60000f;

	// 最後のフレームの統計
	public int lastQuads, lastPatches;

	private final float cell;

	private FarMesh(Patch[] patches, int px, int pz, int maxVerts, float cell) {
		this.cell = cell;
		this.patches = patches;
		this.px = px;
		this.pz = pz;
		this.frameLod = new int[patches.length];
		this.frameDraw = new boolean[patches.length];
		this.maxVerts = maxVerts;
		tx = new float[maxVerts];
		ty = new float[maxVerts];
		tz = new float[maxVerts];
		tc = new int[maxVerts];
		int edge = (PATCH + 2) * 4;
		bx = new float[edge];
		by = new float[edge];
		bz = new float[edge];
		bc = new int[edge];
	}

	// ------------------------------------------------------------------ 作る

	public static FarMesh build(FarData d) {
		int px = (d.w - 2) / PATCH + 1, pz = (d.h - 2) / PATCH + 1;
		Patch[] out = new Patch[px * pz];
		int maxVerts = 0, k = 0;
		for (int pj = 0; pj < pz; pj++) {
			for (int pi = 0; pi < px; pi++) {
				int i0 = pi * PATCH, j0 = pj * PATCH;
				int i1 = Math.min(i0 + PATCH, d.w - 1), j1 = Math.min(j0 + PATCH, d.h - 1);
				Patch p = new Patch(d.x0 + i0 * d.cell, d.x0 + i1 * d.cell, d.z0 + j0 * d.cell, d.z0 + j1 * d.cell);
				for (int l = 0; l < STEPS.length; l++) {
					Lod lod = buildLod(d, i0, i1, j0, j1, STEPS[l], p);
					p.lods[l] = lod;
					maxVerts = Math.max(maxVerts, lod.nx * lod.nz);
				}
				out[k++] = p;
			}
		}
		return new FarMesh(out, px, pz, maxVerts, d.cell);
	}

	private static int[] axis(int a0, int a1, int s) {
		int n = (a1 - a0 + s - 1) / s + 1;
		int[] r = new int[n];
		for (int t = 0; t < n; t++) r[t] = Math.min(a0 + t * s, a1);
		return r;
	}

	/** 粗い頂点の標高: 半径 s/2 セルの最大（山頂・稜線が低くならないように）。データなしは NODATA。 */
	private static int sample(FarData d, int i, int j, int s) {
		int c = d.elevAt(i, j);
		if (c == FarData.NODATA) return FarData.NODATA;
		int r = s / 2, best = c;
		for (int jj = Math.max(0, j - r); jj <= Math.min(d.h - 1, j + r); jj++) {
			for (int ii = Math.max(0, i - r); ii <= Math.min(d.w - 1, i + r); ii++) {
				int v = d.elevAt(ii, jj);
				if (v != FarData.NODATA && v > best) best = v;
			}
		}
		return best;
	}

	private static Lod buildLod(FarData d, int i0, int i1, int j0, int j1, int s, Patch p) {
		int[] is = axis(i0, i1, s), js = axis(j0, j1, s);
		Lod lod = new Lod(is.length, js.length);
		for (int a = 0; a < is.length; a++) lod.wx[a] = d.x0 + is[a] * d.cell;
		for (int b = 0; b < js.length; b++) lod.wz[b] = d.z0 + js[b] * d.cell;
		for (int b = 0; b < js.length; b++) {
			for (int a = 0; a < is.length; a++) {
				int i = is[a], j = js[b];
				// 水面はその点の高さのまま（粗い格子で周りの崖の高さまで持ち上げない）
				int e = d.clsAt(i, j) >= FarColors.BASE.length - 1 ? d.elevAt(i, j) : sample(d, i, j, s);
				int idx = b * lod.nx + a;
				if (e == FarData.NODATA) {
					lod.y[idx] = Float.NaN;
					continue;
				}
				float y = e - SINK;
				lod.y[idx] = y;
				p.empty = false;
				p.minY = Math.min(p.minY, y);
				p.maxY = Math.max(p.maxY, y);
				// 法線: この粗さの間隔での中心差分（パッチの外のデータも使う）
				float gx = slope(d, i, j, s, true), gz = slope(d, i, j, s, false);
				float inv = (float) (1.0 / Math.sqrt(gx * gx + 1 + gz * gz));
				float sh = FarColors.shade(-gx * inv, inv, -gz * inv);
				int color = color(d, i, j, s);
				lod.water[idx] = d.clsAt(i, j) >= FarColors.BASE.length - 1;
				lod.rgb[idx] = FarColors.baked(color, sh, FarColors.hash(i / s, j / s));
				lod.rgbFlat[idx] = FarColors.baked(color, 1f, FarColors.hash(i / s, j / s));
				lod.nrm[idx * 3] = -gx * inv;
				lod.nrm[idx * 3 + 1] = inv;
				lod.nrm[idx * 3 + 2] = -gz * inv;
			}
		}
		return lod;
	}

	/** 頂点の色: まわりの地面の色の平均（粗い格子で斑が市松模様にならないように）。水面は混ぜない。 */
	private static int color(FarData d, int i, int j, int s) {
		int water = FarColors.BASE.length - 1;
		if (d.clsAt(i, j) >= water) return FarColors.BASE[water];
		int r = Math.max(1, s / 2), n = 0, red = 0, green = 0, blue = 0;
		for (int jj = Math.max(0, j - r); jj <= Math.min(d.h - 1, j + r); jj++) {
			for (int ii = Math.max(0, i - r); ii <= Math.min(d.w - 1, i + r); ii++) {
				int cls = d.clsAt(ii, jj);
				if (cls >= water) continue;
				int c = FarColors.BASE[cls];
				red += c >> 16;
				green += (c >> 8) & 0xff;
				blue += c & 0xff;
				n++;
			}
		}
		return FarColors.rgb((float) red / n, (float) green / n, (float) blue / n);
	}

	/** 標高の勾配 dh/dx（alongX）または dh/dz。 */
	private static float slope(FarData d, int i, int j, int s, boolean alongX) {
		int a0 = alongX ? Math.max(0, i - s) : Math.max(0, j - s);
		int a1 = alongX ? Math.min(d.w - 1, i + s) : Math.min(d.h - 1, j + s);
		int e0 = alongX ? d.elevAt(a0, j) : d.elevAt(i, a0);
		int e1 = alongX ? d.elevAt(a1, j) : d.elevAt(i, a1);
		if (e0 == FarData.NODATA || e1 == FarData.NODATA || a1 == a0) return 0f;
		return (e1 - e0) / ((a1 - a0) * d.cell);
	}

	// ------------------------------------------------------------------ 描く

	/** 奥行きの圧縮: d ≤ r1 は等倍、それより先は r1 + S·ln(1 + (d−r1)/S)。COMP_DMAX が far の 0.92 倍に収まる S を解く。 */
	private void solveCompression(float innerR, float depthFar) {
		if (innerR == cacheR && depthFar == cacheF) return;
		cacheR = innerR;
		cacheF = depthFar;
		float f = depthFar * 0.92f;
		// innerR まで等倍にすると、遠景が描画距離の内側の実ブロックより手前に来ない
		float r1 = Math.min(innerR, f * 0.5f);
		double span = f - r1;
		if (COMP_DMAX - r1 <= span) { // 圧縮しなくても入る
			compR1 = Float.POSITIVE_INFINITY;
			compS = 1f;
			return;
		}
		double lo = 1e-3, hi = span; // g(S) = S ln(1 + (D−r1)/S) は S について増加
		for (int it = 0; it < 60; it++) {
			double mid = 0.5 * (lo + hi);
			double g = mid * Math.log1p((COMP_DMAX - r1) / mid);
			if (g > span) hi = mid; else lo = mid;
		}
		compR1 = r1;
		compS = (float) lo;
	}

	float compress(float d) {
		if (d <= compR1) return d;
		return compR1 + compS * (float) Math.log1p((d - compR1) / compS);
	}

	private static int lodFor(float nearest) {
		for (int l = 0; l < LOD_DIST.length; l++) if (nearest < LOD_DIST[l]) return l;
		return LOD_DIST.length;
	}

	/** 1フレーム分の頂点を出す（四角形 = 4頂点ずつ）。座標はカメラ基準（カメラが原点）。戻り値は四角形の数。 */
	public int emit(Frame f, Sink sink) {
		solveCompression(f.innerR, f.depthFar);
		float r = f.innerR, r2 = r * r;
		int quads = 0, drawn = 0;
		// 1回目: パッチごとに粗さと描くかを決める
		for (int n = 0; n < patches.length; n++) {
			Patch p = patches[n];
			frameDraw[n] = false;
			frameLod[n] = -1;
			if (p.empty) continue;
			double dxn = Math.max(0, Math.max(p.minX - f.cx, f.cx - p.maxX));
			double dzn = Math.max(0, Math.max(p.minZ - f.cz, f.cz - p.maxZ));
			double dxf = Math.max(Math.abs(p.minX - f.cx), Math.abs(p.maxX - f.cx));
			double dzf = Math.max(Math.abs(p.minZ - f.cz), Math.abs(p.maxZ - f.cz));
			if (dxf * dxf + dzf * dzf <= r2) continue; // 全部が描画距離の内側
			double near = Math.sqrt(dxn * dxn + dzn * dzn);
			frameLod[n] = near < r ? 0 : lodFor((float) near);
			// 向きの円錐で間引く（包む球で判定）
			double mx = 0.5 * (p.minX + p.maxX) - f.cx, my = 0.5 * (p.minY + p.maxY) - f.cy, mz = 0.5 * (p.minZ + p.maxZ) - f.cz;
			double hx = 0.5 * (p.maxX - p.minX), hy = 0.5 * (p.maxY - p.minY), hz = 0.5 * (p.maxZ - p.minZ);
			double rad = Math.sqrt(hx * hx + hy * hy + hz * hz);
			double dist = Math.sqrt(mx * mx + my * my + mz * mz);
			if (dist > rad) {
				double cos = (mx * f.fx + my * f.fy + mz * f.fz) / dist;
				double ang = Math.acos(Math.max(-1, Math.min(1, cos)));
				if (ang - Math.asin(Math.min(1.0, rad / dist)) > f.coneHalf) continue;
			}
			frameDraw[n] = true;
		}
		// 2回目: 出す
		for (int n = 0; n < patches.length; n++) {
			if (!frameDraw[n]) continue;
			Patch p = patches[n];
			int l = frameLod[n];
			double dxn = Math.max(0, Math.max(p.minX - f.cx, f.cx - p.maxX));
			double dzn = Math.max(0, Math.max(p.minZ - f.cz, f.cz - p.maxZ));
			boolean straddle = dxn * dxn + dzn * dzn < r2;
			int pi = n % px, pj = n / px;
			int edges = straddle ? 0
					: (differs(l, pi, pj - 1) ? 1 : 0) | (differs(l, pi, pj + 1) ? 2 : 0)
					| (differs(l, pi - 1, pj) ? 4 : 0) | (differs(l, pi + 1, pj) ? 8 : 0);
			quads += emitPatch(p, p.lods[l], STEPS[l], straddle, edges, f, sink);
			drawn++;
		}
		lastQuads = quads;
		lastPatches = drawn;
		return quads;
	}

	void transform(float wx, float wy, float wz, int rgb, Frame f, float[] ox, float[] oy, float[] oz, int[] oc, int k) {
		float x = (float) (wx - f.cx), y = (float) (wy - f.cy), z = (float) (wz - f.cz);
		float d = (float) Math.sqrt(x * x + y * y + z * z);
		float s = d > 1e-3f ? compress(d) / d : 1f;
		ox[k] = x * s;
		oy[k] = y * s;
		oz[k] = z * s;
		oc[k] = f.shaderLit ? FarColors.finalArgb(rgb, 0f, 1f) : FarColors.finalArgb(rgb, FarColors.haze(d, f.innerR), f.day);
	}

	/** 隣のパッチ (pi,pj) と粗さが違うか（隣が無い・内側なら false）。 */
	private boolean differs(int l, int pi, int pj) {
		if (pi < 0 || pj < 0 || pi >= px || pj >= pz) return false;
		int o = frameLod[pj * px + pi];
		return o >= 0 && o != l;
	}

	private int emitPatch(Patch p, Lod lod, int step, boolean straddle, int edges, Frame f, Sink sink) {
		int nx = lod.nx, nz = lod.nz;
		int[] col = f.shaderLit ? lod.rgbFlat : lod.rgb;
		tn = lod.nrm;
		tw = lod.water;
		twY = lod.y;
		for (int b = 0; b < nz; b++) {
			for (int a = 0; a < nx; a++) {
				int k = b * nx + a;
				if (Float.isNaN(lod.y[k])) continue;
				transform(lod.wx[a], lod.y[k], lod.wz[b], col[k], f, tx, ty, tz, tc, k);
			}
		}
		float r2 = f.innerR * f.innerR;
		int quads = 0;
		for (int b = 0; b + 1 < nz; b++) {
			for (int a = 0; a + 1 < nx; a++) {
				int k00 = b * nx + a, k10 = k00 + 1, k01 = k00 + nx, k11 = k01 + 1;
				if (Float.isNaN(lod.y[k00]) || Float.isNaN(lod.y[k10]) || Float.isNaN(lod.y[k01]) || Float.isNaN(lod.y[k11])) continue;
				if (straddle) {
					double qx = 0.5 * (lod.wx[a] + lod.wx[a + 1]) - f.cx, qz = 0.5 * (lod.wz[b] + lod.wz[b + 1]) - f.cz;
					if (qx * qx + qz * qz < r2) continue;
				}
				// 上から見て反時計回り（X=東が右, Z=南が下）: (a,b) → (a,b+1) → (a+1,b+1) → (a+1,b)
				quad(sink, k00, k01, k11, k10, 1f);
				quads++;
				if (f.twoSided) {
					quad(sink, k10, k11, k01, k00, -1f);
					quads++;
				}
			}
		}
		if (edges != 0) quads += skirts(lod, step, edges, f, sink);
		return quads;
	}

	/** 四角形を出す。sg=-1 は裏面（法線を逆向きに）。 */
	private void quad(Sink s, int a, int b, int c, int d, float sg) {
		int land = -1;
		if (tw[a] || tw[b] || tw[c] || tw[d]) land = shoreColor(a, b, c, d);
		v(s, a, sg, land);
		v(s, b, sg, land);
		v(s, c, sg, land);
		v(s, d, sg, land);
	}

	/** 水面と崖にまたがる面は、崖に水の色がにじまないよう陸の頂点の番号を返す（平らな水辺は -1 でそのまま）。 */
	private int shoreColor(int a, int b, int c, int d) {
		int land = !tw[a] ? a : !tw[b] ? b : !tw[c] ? c : !tw[d] ? d : -1;
		if (land < 0) return -1;
		float lo = Math.min(Math.min(twY[a], twY[b]), Math.min(twY[c], twY[d]));
		float hi = Math.max(Math.max(twY[a], twY[b]), Math.max(twY[c], twY[d]));
		return hi - lo > 3f ? land : -1;
	}

	private void v(Sink s, int k, float sg, int land) {
		s.vertex(tx[k], ty[k], tz[k], land >= 0 && tw[k] ? tc[land] : tc[k], sg * tn[k * 3], sg * tn[k * 3 + 1], sg * tn[k * 3 + 2]);
	}

	/** パッチの縁から下へ垂らす帯（隣のパッチと粗さが違うときの割れ目を隠す）。 */
	private int skirts(Lod lod, int step, int edges, Frame f, Sink sink) {
		float depth = 30f + 25f * step;
		int nx = lod.nx, nz = lod.nz, quads = 0;
		if ((edges & 1) != 0) quads += skirtLine(lod, 0, 1, nx, depth, f, sink);             // 北の縁
		if ((edges & 2) != 0) quads += skirtLine(lod, (nz - 1) * nx, 1, nx, depth, f, sink); // 南の縁
		if ((edges & 4) != 0) quads += skirtLine(lod, 0, nx, nz, depth, f, sink);            // 西の縁
		if ((edges & 8) != 0) quads += skirtLine(lod, nx - 1, nx, nz, depth, f, sink);       // 東の縁
		return quads;
	}

	private int skirtLine(Lod lod, int start, int stride, int n, float depth, Frame f, Sink sink) {
		int nx = lod.nx;
		for (int t = 0; t < n; t++) {
			int k = start + t * stride;
			if (Float.isNaN(lod.y[k])) continue;
			int a = k % nx, b = k / nx;
			transform(lod.wx[a], lod.y[k] - depth, lod.wz[b], (f.shaderLit ? lod.rgbFlat : lod.rgb)[k], f, bx, by, bz, bc, t);
		}
		int quads = 0;
		for (int t = 0; t + 1 < n; t++) {
			int k0 = start + t * stride, k1 = k0 + stride;
			if (Float.isNaN(lod.y[k0]) || Float.isNaN(lod.y[k1])) continue;
			// 帯の法線は上の点の法線（縦の帯でも陰影が周りの斜面とつながる）
			float n0x = tn[k0 * 3], n0y = tn[k0 * 3 + 1], n0z = tn[k0 * 3 + 2];
			float n1x = tn[k1 * 3], n1y = tn[k1 * 3 + 1], n1z = tn[k1 * 3 + 2];
			sink.vertex(tx[k0], ty[k0], tz[k0], tc[k0], n0x, n0y, n0z);
			sink.vertex(tx[k1], ty[k1], tz[k1], tc[k1], n1x, n1y, n1z);
			sink.vertex(bx[t + 1], by[t + 1], bz[t + 1], bc[t + 1], n1x, n1y, n1z);
			sink.vertex(bx[t], by[t], bz[t], bc[t], n0x, n0y, n0z);
			sink.vertex(bx[t], by[t], bz[t], bc[t], n0x, n0y, n0z);
			sink.vertex(bx[t + 1], by[t + 1], bz[t + 1], bc[t + 1], n1x, n1y, n1z);
			sink.vertex(tx[k1], ty[k1], tz[k1], tc[k1], n1x, n1y, n1z);
			sink.vertex(tx[k0], ty[k0], tz[k0], tc[k0], n0x, n0y, n0z);
			quads += 2;
		}
		return quads;
	}

	/** いまのフレームで描いている粗さの地面の高さ（三角形の分け方も描画と同じ）。emit の後に呼ぶ。 */
	float surfaceY(float x, float z) {
		float size = PATCH * cell;
		int i = Math.max(0, Math.min(px - 1, (int) ((x - patches[0].minX) / size)));
		int j = Math.max(0, Math.min(pz - 1, (int) ((z - patches[0].minZ) / size)));
		int n = j * px + i, l = Math.max(0, frameLod[n]);
		Lod lod = patches[n].lods[l];
		float step = STEPS[l] * cell;
		int a = Math.max(0, Math.min(lod.nx - 2, (int) ((x - lod.wx[0]) / step)));
		int b = Math.max(0, Math.min(lod.nz - 2, (int) ((z - lod.wz[0]) / step)));
		float u = Math.max(0, Math.min(1, (x - lod.wx[a]) / (lod.wx[a + 1] - lod.wx[a])));
		float v = Math.max(0, Math.min(1, (z - lod.wz[b]) / (lod.wz[b + 1] - lod.wz[b])));
		int k = b * lod.nx + a;
		float y00 = lod.y[k], y10 = lod.y[k + 1], y01 = lod.y[k + lod.nx], y11 = lod.y[k + lod.nx + 1];
		return v >= u ? y00 + (y01 - y00) * v + (y11 - y01) * u : y00 + (y10 - y00) * u + (y11 - y10) * v;
	}

	public int patchCount() {
		return patches.length;
	}
}
