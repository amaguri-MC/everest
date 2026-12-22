package amaguri.greatwall.test;

import amaguri.greatwall.core.GwData;
import amaguri.greatwall.core.GwRoute;
import amaguri.greatwall.wall.Blk;
import amaguri.greatwall.wall.WallBuilder;
import amaguri.greatwall.wall.WallPlan;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** W2: 壁の指定が全部 BlockState になり、実物の当たり判定が計画（模擬歩行に使った形）と同じこと。 */
public class WallGameTest {
	private static void check(boolean ok, String msg) {
		if (!ok) throw new AssertionError(msg);
	}

	@GameTest
	public void statesMatchPlan(GameTestHelper helper) {
		GwRoute r = GwData.route();
		Map<Integer, Boolean> used = new HashMap<>();
		for (int s = 0; s < r.n; s += 40) {
			WallPlan.get().chunk((int) Math.floor(r.x[s]) >> 4, (int) Math.floor(r.z[s]) >> 4, (x, y, z, b) -> used.put(b, true));
		}
		check(used.size() > 40, "few kinds: " + used.size());
		for (int b : used.keySet()) {
			String name = Blk.mat(b) + "/" + Blk.form(b) + "/" + Blk.dir(b);
			BlockState st = WallBuilder.state(b);
			check(st != null, "no state for " + name);
			if (Blk.mat(b).soft()) continue; // 草・看板・はしごは道をふさがない（模擬歩行で確認済み）
			VoxelShape v = st.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
			for (int q = 0; q < 8; q++) {
				double x = 0.25 + (q & 1) * 0.5, y = 0.25 + (q >> 1 & 1) * 0.5, z = 0.25 + (q >> 2) * 0.5;
				boolean in = v.toAabbs().stream().anyMatch(a -> a.contains(x, y, z));
				check(in == Blk.solid(b, q & 1, q >> 1 & 1, q >> 2), "shape differs " + name);
			}
		}
		helper.succeed();
	}

	@GameTest
	public void signs(GameTestHelper helper) {
		GwRoute r = GwData.route();
		int n = 0;
		for (GwRoute.Tower t : r.towers) {
			int cx = (int) Math.floor(t.x()) >> 4, cz = (int) Math.floor(t.z()) >> 4;
			for (int k = 0; k < 9; k++) {
				int a = cx + k % 3 - 1, c = cz + k / 3 - 1;
				List<WallPlan.Sign> l = WallPlan.get().signsIn(a, c);
				if (l.isEmpty()) continue;
				boolean[] ok = new boolean[1];
				WallPlan.Sign s = l.get(0);
				WallPlan.get().chunk(a, c, (x, y, z, b) -> ok[0] |= x == s.x() && y == s.y() && z == s.z() && WallBuilder.state(b).getBlock() instanceof SignBlock);
				check(ok[0], "sign block missing " + s);
				n++;
			}
		}
		check(n > 150, "signs " + n);
		helper.succeed();
	}
}
