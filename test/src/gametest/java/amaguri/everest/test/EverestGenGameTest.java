package amaguri.everest.test;

import amaguri.everest.gen.EverestChunkGenerator;
import amaguri.everest.gen.EverestColumn;
import amaguri.everest.gen.EverestColumn.Mat;
import amaguri.everest.gen.EverestData;
import amaguri.everest.gen.EverestGen;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;

/** W2: 地形データ・1列分の処理・ChunkGenerator の assert（サーバー gametest）。 */
public class EverestGenGameTest {
	private static void check(boolean ok, String msg) {
		if (!ok) throw new AssertionError(msg);
	}

	@GameTest
	public void dataValues(GameTestHelper helper) {
		EverestData d = EverestData.get();
		JsonObject f = d.features();
		int[] bc = EverestGen.destination(f, "bc");
		check(bc != null, "bc camp missing");
		check(Math.abs(bc[1] - (-1456)) <= 20, "BC y near -1456 but was " + bc[1]);
		check(d.surfaceY(bc[0], bc[2]) == bc[1], "BC surfaceY matches features");
		int[] summit = EverestGen.destination(f, "summit");
		check(summit != null, "summit missing");
		check(summit[1] == 2029, "summit y == 2029 but was " + summit[1]);
		check(d.inData(summit[0], summit[2]), "summit inData");
		check(d.surfaceY(summit[0], summit[2]) == 2029, "summit surfaceY 2029");
		for (String id : EverestGen.DESTINATIONS) check(EverestGen.destination(f, id) != null, "destination " + id);
		helper.succeed();
	}

	@GameTest
	public void farTerrain(GameTestHelper helper) {
		EverestData d = EverestData.get();
		int[] bc = EverestGen.destination(d.features(), "bc");
		check(bc != null, "bc camp missing");
		// BC から西 3km（近景の外）に地面がある
		int wx = bc[0] - 3000;
		check(d.inData(wx, bc[2]), "inData 3km west of BC");
		check(d.surfaceY(wx, bc[2]) != EverestData.NO_Y, "ground 3km west of BC");
		check(d.cls(wx, bc[2]) != 255, "class 3km west of BC");
		// 近景の端の内外で y が連続（隣との差 <= 3）
		JsonObject m = d.meta();
		int xMin = m.get("x_min").getAsInt(), xMax = m.get("x_max").getAsInt();
		int zMin = m.get("z_min").getAsInt(), zMax = m.get("z_max").getAsInt();
		int zMid = (zMin + zMax) / 2, xMid = (xMin + xMax) / 2;
		for (int i = -6; i <= 6; i++) {
			stepOk(d, xMin + i, zMid, xMin + i + 1, zMid, "west edge");
			stepOk(d, xMax + i, zMid, xMax + i + 1, zMid, "east edge");
			stepOk(d, xMid, zMin + i, xMid, zMin + i + 1, "north edge");
			stepOk(d, xMid, zMax + i, xMid, zMax + i + 1, "south edge");
		}
		// バリア壁は遠景の外周だけ（近景の端には無い）
		int[] w = d.wallBounds();
		check(w != null && w[0] < xMin && w[1] > xMax && w[2] < zMin && w[3] > zMax, "wall encloses near data");
		check(!EverestColumn.isWall(xMin, zMid, w[0], w[1], w[2], w[3]), "no wall at near edge");
		helper.succeed();
	}

	private static void stepOk(EverestData d, int x1, int z1, int x2, int z2, String where) {
		int a = d.surfaceY(x1, z1), b = d.surfaceY(x2, z2);
		check(a != EverestData.NO_Y && b != EverestData.NO_Y, where + " has ground at " + x1 + "," + z1);
		check(Math.abs(a - b) <= 3, where + " step " + a + " -> " + b + " at " + x1 + "," + z1);
	}

	@GameTest
	public void columnPure(GameTestHelper helper) {
		// 4段目以下は stone
		for (int cls = 0; cls <= 4; cls++) check(EverestColumn.material(cls, 4, 1, 2, 3) == Mat.STONE, "depth4 stone cls" + cls);
		// 雪
		check(EverestColumn.material(1, 0, 5, 5, 5) == Mat.SNOW_BLOCK, "snow");
		// 氷河氷: 表面は packed_ice、2段目以下に blue_ice が混じる
		boolean blue = false;
		for (int i = 0; i < 400; i++) {
			check(EverestColumn.material(2, 0, i, 7, 9) == Mat.PACKED_ICE, "glacier surface packed");
			Mat m = EverestColumn.material(2, 1 + i % 3, i, 7, 9);
			check(m == Mat.PACKED_ICE || m == Mat.BLUE_ICE, "glacier mat");
			blue |= m == Mat.BLUE_ICE;
		}
		check(blue, "blue ice mixed in");
		// 決定的
		check(EverestColumn.material(3, 1, 10, 20, 30) == EverestColumn.material(3, 1, 10, 20, 30), "deterministic");
		// 混ざり方
		boolean g = false, c = false, a = false, yt = false, sa = false, st = false, an = false, tf = false;
		for (int i = 0; i < 500; i++) {
			Mat m3 = EverestColumn.material(3, 0, i, 0, i * 7);
			g |= m3 == Mat.GRAVEL; c |= m3 == Mat.COBBLESTONE; a |= m3 == Mat.ANDESITE;
			Mat m4 = EverestColumn.material(4, 0, i, 0, i * 7);
			yt |= m4 == Mat.YELLOW_TERRACOTTA; sa |= m4 == Mat.SANDSTONE;
			Mat m0 = EverestColumn.material(0, 0, i, 0, i * 7);
			st |= m0 == Mat.STONE; an |= m0 == Mat.ANDESITE; tf |= m0 == Mat.TUFF;
		}
		check(g && c && a, "moraine mix");
		check(yt && sa, "yellow band mix");
		check(st && an && tf, "rock mix");
		// 下端: 近傍の最低地表 -8、minY で打ち切り
		check(EverestColumn.bottomY(100, Integer.MAX_VALUE, -2032) == 92, "bottom no neighbor");
		check(EverestColumn.bottomY(100, 40, -2032) == 32, "bottom neighbor lower");
		check(EverestColumn.bottomY(100, 300, -2032) == 92, "bottom neighbor higher");
		check(EverestColumn.bottomY(-2030, -2030, -2032) == -2032, "bottom clamp");
		// blockAt: 地表の上は空気、下端の下は空気（空洞）、データなしは空気
		check(EverestColumn.blockAt(100, 1, 92, 0, 101, 0) == null, "above surface air");
		check(EverestColumn.blockAt(100, 1, 92, 0, 91, 0) == null, "below bottom hollow");
		check(EverestColumn.blockAt(100, 1, 92, 0, 100, 0) == Mat.SNOW_BLOCK, "surface snow");
		check(EverestColumn.blockAt(100, 1, 92, 0, 96, 0) == Mat.STONE, "deep stone");
		check(EverestColumn.blockAt(EverestData.NO_Y, 255, 0, 0, 0, 0) == null, "no data air");
		// 壁
		check(EverestColumn.isWall(0, 5, 0, 10, 0, 10), "wall x_min");
		check(EverestColumn.isWall(10, 5, 0, 10, 0, 10), "wall x_max");
		check(EverestColumn.isWall(5, 10, 0, 10, 0, 10), "wall z_max");
		check(!EverestColumn.isWall(5, 5, 0, 10, 0, 10), "inside not wall");
		check(!EverestColumn.isWall(11, 5, 0, 10, 0, 10), "outside not wall");
		helper.succeed();
	}

	@GameTest
	public void generatorBlocks(GameTestHelper helper) {
		check(EverestChunkGenerator.state(Mat.SNOW_BLOCK).getBlock() == Blocks.SNOW_BLOCK, "snow state");
		check(EverestChunkGenerator.state(Mat.YELLOW_TERRACOTTA).getBlock() == Blocks.DYED_TERRACOTTA.yellow(), "yellow terracotta state");
		check(EverestChunkGenerator.state(Mat.BARRIER).getBlock() == Blocks.BARRIER, "barrier state");
		check(EverestChunkGenerator.MIN_Y == -2032 && EverestChunkGenerator.HEIGHT == 4064, "dimension size");
		helper.succeed();
	}
}
