import amaguri.everest.tent.TentShape;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * javac 単体の自己テスト。引数 "dump" で入口=南のセル（du dy dv 種類 部品 向き）とすそを標準出力（見本画像用）。
 * 第 2 引数にリソースの assets/everest を渡すと、部品ごとのモデルとブロックステートの有無も確かめる。
 */
public class TentShapeSelfTest {
	public static void main(String[] args) throws Exception {
		int[][] doors = {{0, 1}, {0, -1}, {1, 0}, {-1, 0}};
		for (int[] d : doors) {
			List<TentShape.Cell> shell = TentShape.shell(d[0], d[1]);
			Map<String, TentShape.Cell> seen = new HashMap<>();
			for (TentShape.Cell c : shell) {
				if (seen.put(c.du() + "," + c.dy() + "," + c.dv(), c) != null) {
					throw new AssertionError("重複");
				}
				if (TentShape.isInterior(c.du(), c.dv()) && c.dy() < TentShape.INNER_HEIGHT) {
					throw new AssertionError("中の空間にブロック");
				}
				if (c.part().kind != c.kind()) {
					throw new AssertionError("部品と種類が合わない " + c);
				}
			}
			// 外形 5×5: 外周 16 マス（四隅を含む）× 2 段 − 入口 2 ＋ 屋根 9
			if (shell.size() != 16 * 2 - 2 + 9) {
				throw new AssertionError("ブロック数 " + shell.size());
			}
			// 中の 3×3×2 は空き（hollow に入っていて、shell に無い）
			Set<String> hollow = new HashSet<>();
			for (int[] h : TentShape.hollow(d[0], d[1])) {
				hollow.add(h[0] + "," + h[1] + "," + h[2]);
			}
			for (int du = -1; du <= 1; du++) {
				for (int dv = -1; dv <= 1; dv++) {
					for (int dy = 0; dy < 2; dy++) {
						String k = du + "," + dy + "," + dv;
						if (!hollow.contains(k) || seen.containsKey(k)) {
							throw new AssertionError("中が空いていない " + k);
						}
					}
				}
			}
			// 入口の 2 マスは空いている（中から外へ出られる）
			for (int dy = 0; dy < TentShape.INNER_HEIGHT; dy++) {
				String k = (2 * d[0]) + "," + dy + "," + (2 * d[1]);
				if (seen.containsKey(k) || !hollow.contains(k)) {
					throw new AssertionError("入口が塞がっている");
				}
			}
			// 中の空間を囲む: 中の 3x3x2 の各セルの隣（上下左右）が、中・入口・ブロックのどれか
			int[][] n = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}};
			for (int[] h : TentShape.hollow(d[0], d[1])) {
				if (Math.abs(h[0]) > 1 || Math.abs(h[2]) > 1) {
					continue;
				}
				for (int[] k : n) {
					String s = (h[0] + k[0]) + "," + (h[1] + k[1]) + "," + (h[2] + k[2]);
					if (!hollow.contains(s) && !seen.containsKey(s)) {
						throw new AssertionError("すき間: " + s + " 入口 " + d[0] + "," + d[1]);
					}
				}
			}
			// 部品: 四隅は角、入口の両隣は入口の縁つき（入口の側が合っている）、入口の上はひさし
			int doorF = TentShape.facingOf(d[0], d[1]);
			for (TentShape.Cell c : shell) {
				boolean corner = TentShape.isCorner(c.du(), c.dv());
				if (TentShape.isRing(c.du(), c.dv())) {
					String p = c.part().name();
					if (corner != p.startsWith("CORNER")) {
						throw new AssertionError("角の部品 " + c);
					}
					if ((c.dy() == 0) == p.contains("UPPER")) {
						throw new AssertionError("段の部品 " + c);
					}
					int[] out = TentShape.dir(c.facing());
					if (!corner && (c.du() * out[0] + c.dv() * out[1]) != 2) {
						throw new AssertionError("外向きが違う " + c);
					}
					if (corner) {
						int[] b = TentShape.dir(c.facing() + 1);
						if (c.du() != 2 * (out[0] + b[0]) || c.dv() != 2 * (out[1] + b[1])) {
							throw new AssertionError("角の向きが違う " + c);
						}
					}
					int ddu = c.du() - 2 * d[0];
					int ddv = c.dv() - 2 * d[1];
					boolean nextToDoor = !corner && c.facing() == doorF && Math.abs(ddu) + Math.abs(ddv) == 1;
					if (nextToDoor != p.contains("DOOR")) {
						throw new AssertionError("入口の隣の部品 " + c);
					}
					if (nextToDoor) {
						// 東向きの型で +z 側に入口があれば A。向き f の +z（型）は 実際には dir(f+1)
						int[] side = TentShape.dir(c.facing() + 1);
						boolean a = (-ddu) * side[0] + (-ddv) * side[1] > 0;
						if (a != p.endsWith("_A")) {
							throw new AssertionError("入口の側が逆 " + c);
						}
					}
				} else {
					boolean door = c.du() == d[0] && c.dv() == d[1];
					if (door != (c.part() == TentShape.Part.TOP_DOOR)) {
						throw new AssertionError("ひさしの位置 " + c);
					}
					if (door && c.facing() != doorF) {
						throw new AssertionError("ひさしの向き " + c);
					}
				}
			}
			if (TentShape.skirtColumns(d[0], d[1]).size() != 15) {
				throw new AssertionError("すそ");
			}
		}
		if (args.length > 1) {
			Path res = Path.of(args[1]);
			String wall = Files.readString(res.resolve("blockstates/tent_wall.json"));
			String roof = Files.readString(res.resolve("blockstates/tent_roof.json"));
			for (TentShape.Part p : TentShape.Part.values()) {
				String name = p.name().toLowerCase();
				if (!Files.exists(res.resolve("models/block/tent_" + name + ".json"))) {
					throw new AssertionError("モデルが無い: " + name);
				}
				String bs = p.kind == TentShape.Kind.WALL ? wall : roof;
				for (String f : new String[] {"east", "south", "west", "north"}) {
					if (!bs.contains("\"facing=" + f + ",piece=" + name + "\"")) {
						throw new AssertionError("ブロックステートが無い: " + f + " " + name);
					}
				}
			}
		}
		if (args.length > 0 && args[0].equals("dump")) {
			for (TentShape.Cell c : TentShape.shell(0, 1)) {
				System.out.println(c.du() + " " + c.dy() + " " + c.dv() + " " + c.kind() + " " + c.part().name().toLowerCase() + " " + c.facing());
			}
			for (int[] s : TentShape.skirtColumns(0, 1)) {
				TentShape.Cell c = TentShape.skirtCell(s[0], s[1]);
				System.out.println(c.du() + " " + c.dy() + " " + c.dv() + " " + c.kind() + " " + c.part().name().toLowerCase() + " " + c.facing());
			}
		}
		System.out.println("OK");
	}
}
