// 確認用レンダーの元データを出す: PlantDump <出力先>
import amaguri.greatwall.core.GwData;
import amaguri.greatwall.core.GwRoute;
import amaguri.greatwall.plants.PlantPlan;

import java.io.PrintWriter;

public class PlantDump {
	public static void main(String[] a) throws Exception {
		GwData.Grid g = GwData.grid();
		GwRoute r = GwData.route();
		String[] names = {"jinshanling", "badaling", "laoniuwan", "shandan"};
		for (int k = 0; k < names.length; k++) {
			GwRoute.Segment seg = null;
			for (GwRoute.Segment q : r.segments) if (q.id().equals(names[k])) seg = q;
			int s = (seg.s0() + seg.s1()) / 2;
			int x0 = (int) r.x[s] - 64, z0 = (int) r.z[s] - 64;
			try (PrintWriter o = new PrintWriter(a[0] + "/" + names[k] + ".txt")) {
				for (int z = z0; z < z0 + 128; z++) {
					for (int x = x0; x < x0 + 128; x++) {
						GwRoute.Hit h = r.nearest(x + 0.5, z + 0.5, 3.5);
						int wall = h == null ? -999 : (int) Math.floor(GwRoute.lerp(r.deck, h.s()));
						o.println("C " + (x - x0) + " " + (z - z0) + " " + g.surfaceY(x, z) + " " + g.cls(x, z) + " " + (g.waterY(x, z) > g.surfaceY(x, z) ? g.waterY(x, z) : -999) + " " + wall);
					}
				}
				PlantPlan.plan(x0, z0, x0 + 127, z0 + 127, (x, y, z, m, d) -> o.println("B " + (x - x0) + " " + y + " " + (z - z0) + " " + m + " " + d));
			}
		}
		// 単体図: 上段 広葉(5,6,8)・白樺、下段 松(5,6,8)・幼木・枯れ木
		int[][] list = {{0, 5}, {0, 6}, {0, 7}, {0, 8}, {4, 6}, {4, 8}, {1, 5}, {1, 6}, {1, 7}, {1, 8}, {2, 4}, {3, 4}};
		try (PrintWriter o = new PrintWriter(a[0] + "/trees.txt")) {
			for (int k = 0; k < list.length; k++) {
				int ox = (k % 6) * 11 + (k / 6) * 6 + 5, oz = -(k % 6) * 11 + (k / 6) * 14 + 66;
				PlantPlan.sample(list[k][0], list[k][1], 7 + k * 13, (x, y, z, m, d) -> o.println("B " + (x + ox) + " " + y + " " + (z + oz) + " " + m + " " + d));
			}
			for (int z = 0; z < 100; z++) for (int x = 0; x < 80; x++) o.println("C " + x + " " + z + " -1 0 -999 -999");
		}
	}
}
