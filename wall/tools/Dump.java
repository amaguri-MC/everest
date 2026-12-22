import amaguri.greatwall.core.*;
import amaguri.greatwall.wall.*;
/** 確認用: s の周りの床の高さを数字で出す。 */
public final class Dump {
	public static void main(String[] a) {
		World w = new World();
		GwRoute r = GwData.route();
		for (String q : a) {
			int s = Integer.parseInt(q), x0 = (int) Math.floor(r.x[s]), z0 = (int) Math.floor(r.z[s]);
			System.out.println("s=" + s + " deck " + w.plan.deck(s) + " route " + r.deck[s] + " style " + r.style[s]);
			for (GwRoute.Tower t : r.towers) if (Math.abs(t.s() - s) < 20) System.out.println("塔 " + t);
			for (int z = z0 - 7; z <= z0 + 7; z++) {
				StringBuilder b = new StringBuilder();
				for (int x = x0 - 7; x <= x0 + 7; x++) {
					GwRoute.Hit h = r.nearest(x + .5, z + .5, 12);
					int y = (int) w.plan.deck(s) + 8;
					while (w.at(x, y, z) == 0 || w.at(x, y, z) > 0 && Blk.mat(w.at(x, y, z)).soft()) y--;
					int c = w.at(x, y, z);
					b.append(String.format("%5d%s%s", y + 1, c < 0 ? "g" : new String[]{" ", "-", "^", ">", "", "", ""}[Blk.form(c).ordinal()].replace(">", "" + "EWSN".charAt(Blk.dir(c) & 3)), h.dist() <= 1.5 ? "*" : h.dist() <= 2.5 ? "." : " "));
				}
				System.out.println(b);
			}
		}
	}
}
