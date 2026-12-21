import amaguri.everest.tent.TentShape;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** javac 単体の自己テスト。引数 "dump" でセルを標準出力（見本画像用）。 */
public class TentShapeSelfTest {
	public static void main(String[] args) {
		int[][] doors = {{0, 1}, {0, -1}, {1, 0}, {-1, 0}};
		for (int[] d : doors) {
			List<TentShape.Cell> shell = TentShape.shell(d[0], d[1]);
			Set<String> seen = new HashSet<>();
			for (TentShape.Cell c : shell) {
				if (!seen.add(c.du() + "," + c.dy() + "," + c.dv())) {
					throw new AssertionError("重複");
				}
				if (TentShape.isInterior(c.du(), c.dv()) && c.dy() < TentShape.INNER_HEIGHT) {
					throw new AssertionError("中の空間にブロック");
				}
			}
			// 入口の 2 マスは空いている
			for (int dy = 0; dy < TentShape.INNER_HEIGHT; dy++) {
				if (seen.contains((2 * d[0]) + "," + dy + "," + (2 * d[1]))) {
					throw new AssertionError("入口が塞がっている");
				}
			}
			// 中の空間を囲む: 中の 3x3x2 の各セルの隣（上下左右）が、中・入口・ブロックのどれか
			Set<String> hollow = new HashSet<>();
			for (int[] h : TentShape.hollow(d[0], d[1])) {
				hollow.add(h[0] + "," + h[1] + "," + h[2]);
			}
			int[][] n = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}};
			for (int[] h : TentShape.hollow(d[0], d[1])) {
				if (Math.abs(h[0]) > 1 || Math.abs(h[2]) > 1) {
					continue;
				}
				for (int[] k : n) {
					String s = (h[0] + k[0]) + "," + (h[1] + k[1]) + "," + (h[2] + k[2]);
					if (!hollow.contains(s) && !seen.contains(s)) {
						throw new AssertionError("すき間: " + s + " 入口 " + d[0] + "," + d[1]);
					}
				}
			}
			if (shell.size() != 31) {
				throw new AssertionError("ブロック数 " + shell.size());
			}
			if (TentShape.skirtColumns(d[0], d[1]).size() != 11) {
				throw new AssertionError("すそ");
			}
		}
		if (args.length > 0 && args[0].equals("dump")) {
			for (TentShape.Cell c : TentShape.shell(0, 1)) {
				System.out.println(c.du() + " " + c.dy() + " " + c.dv() + " " + c.kind());
			}
		}
		System.out.println("OK");
	}
}
