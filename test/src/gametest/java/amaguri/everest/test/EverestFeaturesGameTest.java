package amaguri.everest.test;

import amaguri.everest.feat.EverestFeatures;
import amaguri.everest.feat.FixedRopeBlock;
import amaguri.everest.feat.FixedRopeClimbBlock;
import amaguri.everest.feat.ModBlocks;
import amaguri.everest.feat.RopeConn;
import amaguri.everest.feat.TentBlock;
import amaguri.everest.feat.plan.FeatureData;
import amaguri.everest.feat.plan.FeaturePlan;
import amaguri.everest.feat.plan.Placed;
import amaguri.everest.feat.plan.Surface;
import amaguri.everest.feat.plan.Tent;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

/**
 * W3（固定ロープ・テント・旗・看板）の gametest。
 * 合成の地表と features で placeInChunk を呼び、結果をワールドから読み戻して確かめる。
 * テストごとに x を 1024 ずつずらした別の場所を使うので、互いに干渉しない。
 */
public class EverestFeaturesGameTest {
	private static final int BX = 8192;
	private static final int BZ = 8192;

	/** 合成の features。ロープはチャンク境界（x=BX, BX+16, z=BZ+16）をまたぎ、斜めと 1 段の登りを含む。 */
	private static FeatureData data(int ox) {
		FeatureData d = new FeatureData();
		int x = BX + ox - 20;
		int z = BZ + 3;
		for (; x <= BX + ox + 8; x++) {
			d.rope.add(new int[] {x, 64, z});
		}
		for (int i = 1; i <= 16; i++) {
			d.rope.add(new int[] {BX + ox + 8 + i, 64, BZ + 3 + i});
		}
		for (int i = 1; i <= 10; i++) {
			int xx = BX + ox + 24 + i;
			d.rope.add(new int[] {xx, xx >= BX + ox + 30 ? 65 : 64, BZ + 19});
		}
		d.camps.add(new FeatureData.Camp("c1", "c1", BX + ox - 8, 64, BZ + 25, 6000));
		d.signs.add(new FeatureData.Sign(BX + ox - 6, 64, BZ + 25, List.of("test", "1")));
		return d;
	}

	private static Surface surface(int ox) {
		return new Surface() {
			private boolean inside(int x, int z) {
				return x >= BX + ox - 32 && x <= BX + ox + 47 && z >= BZ - 16 && z <= BZ + 47;
			}

			@Override
			public int surfaceY(int x, int z) {
				if (!inside(x, z)) {
					return NONE;
				}
				return x >= BX + ox + 30 ? 65 : 64;
			}

			@Override
			public int cls(int x, int z) {
				return inside(x, z) ? 1 : 255;
			}
		};
	}

	private static void placeAll(ServerLevel level, FeaturePlan plan, int ox) {
		for (int cx = (BX + ox - 32) >> 4; cx <= (BX + ox + 47) >> 4; cx++) {
			for (int cz = (BZ - 16) >> 4; cz <= (BZ + 47) >> 4; cz++) {
				ChunkAccess chunk = level.getChunk(cx, cz);
				EverestFeatures.placeInChunk(chunk, plan);
			}
		}
	}

	private static RopeConn conn(BlockState s, int dir) {
		return s.getValue(FixedRopeBlock.DIRS.get(dir));
	}

	private static int dirOf(int dx, int dz) {
		int[] ddx = {0, 1, 1, 1, 0, -1, -1, -1};
		int[] ddz = {-1, -1, 0, 1, 1, 1, 0, -1};
		for (int k = 0; k < 8; k++) {
			if (ddx[k] == dx && ddz[k] == dz) {
				return k;
			}
		}
		return -1;
	}

	/** ロープがチャンク境界をまたいでも、点列のすべての隣り合う点が両側から接続されている。 */
	@GameTest
	public void ropeIsContinuousAcrossChunkBorders(GameTestHelper helper) {
		int ox = 0;
		ServerLevel level = helper.getLevel();
		FeatureData d = data(ox);
		FeaturePlan plan = EverestFeatures.planFrom(d, surface(ox));
		placeAll(level, plan, ox);
		int crossing = 0;
		int ups = 0;
		for (int i = 1; i < d.rope.size(); i++) {
			int[] a = d.rope.get(i - 1);
			int[] b = d.rope.get(i);
			BlockState sa = level.getBlockState(new BlockPos(a[0], a[1] + 1, a[2]));
			BlockState sb = level.getBlockState(new BlockPos(b[0], b[1] + 1, b[2]));
			if (!(sa.getBlock() instanceof FixedRopeBlock) || !(sb.getBlock() instanceof FixedRopeBlock)) {
				helper.fail("ロープのブロックが無い: 点 " + i);
				return;
			}
			int k = dirOf(b[0] - a[0], b[2] - a[2]);
			if (k < 0 || conn(sa, k) == RopeConn.NONE || conn(sb, (k + 4) % 8) == RopeConn.NONE) {
				helper.fail("点 " + i + " で途切れている");
				return;
			}
			if (b[1] > a[1]) {
				ups++;
				if (conn(sa, k) != RopeConn.UP) {
					helper.fail("段差の下側が UP になっていない: 点 " + i);
					return;
				}
			}
			if ((a[0] >> 4) != (b[0] >> 4) || (a[2] >> 4) != (b[2] >> 4)) {
				crossing++;
			}
		}
		if (crossing < 3) {
			helper.fail("チャンク境界をまたぐ区間がテストデータに足りない: " + crossing);
			return;
		}
		if (ups < 1) {
			helper.fail("登りの段差がテストデータに無い");
			return;
		}
		helper.succeed();
	}

	/** テントがルート（ロープ）の上や 1 マス以内に無い。キャンプごとに張る数も満たす。 */
	@GameTest
	public void tentsAreNotOnTheRoute(GameTestHelper helper) {
		int ox = 1024;
		ServerLevel level = helper.getLevel();
		FeatureData d = data(ox);
		FeaturePlan plan = EverestFeatures.planFrom(d, surface(ox));
		placeAll(level, plan, ox);
		List<Tent> tents = plan.tents();
		if (tents.size() < 4) {
			helper.fail("テントが少ない: " + tents.size());
			return;
		}
		for (Tent t : tents) {
			for (int[] c : t.cells()) {
				if (!(level.getBlockState(new BlockPos(c[0], t.baseY() + 1, c[1])).getBlock() instanceof TentBlock)) {
					helper.fail("テントのブロックが無い: " + c[0] + "," + c[1]);
					return;
				}
			}
		}
		for (int[] p : d.rope) {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					for (int y = 64; y <= 72; y++) {
						BlockState s = level.getBlockState(new BlockPos(p[0] + dx, y, p[2] + dz));
						if (s.getBlock() instanceof TentBlock) {
							helper.fail("テントがルートの近くにある: " + (p[0] + dx) + "," + y + "," + (p[2] + dz));
							return;
						}
					}
				}
			}
		}
		helper.succeed();
	}

	/** placeInChunk は渡されたチャンクの外に書かない。同じ呼び出しを繰り返しても結果が変わらない。 */
	@GameTest
	public void placeInChunkStaysInsideAndIsDeterministic(GameTestHelper helper) {
		int ox = 2048;
		ServerLevel level = helper.getLevel();
		FeaturePlan plan = EverestFeatures.planFrom(data(ox), surface(ox));
		int cx = (BX + ox) >> 4;
		int cz = (BZ + 3) >> 4;
		// 材料になるチャンクだけ読み込んでおく（書き込みはまだしない）
		for (int x = cx - 3; x <= cx + 3; x++) {
			for (int z = cz - 1; z <= cz + 2; z++) {
				level.getChunk(x, z);
			}
		}
		ChunkAccess center = level.getChunk(cx, cz);
		EverestFeatures.placeInChunk(center, plan);
		EverestFeatures.placeInChunk(center, plan);
		int inside = 0;
		for (int x = cx - 3; x <= cx + 3; x++) {
			for (int z = cz - 1; z <= cz + 2; z++) {
				for (Placed p : plan.blocksIn(x, z)) {
					BlockState now = level.getBlockState(new BlockPos(p.x(), p.y(), p.z()));
					boolean ours = p.spec().id().startsWith("everest:");
					if (x == cx && z == cz) {
						if (!now.equals(EverestFeatures.toState(p.spec()))) {
							helper.fail("自分のチャンクの中身が置かれていない: " + p);
							return;
						}
						inside++;
					} else if (ours && now.getBlock() == EverestFeatures.toState(p.spec()).getBlock()) {
						helper.fail("他のチャンクに書いている: " + p);
						return;
					}
				}
			}
		}
		if (inside == 0) {
			helper.fail("中央チャンクに置くものがテストデータに無い");
			return;
		}
		helper.succeed();
	}

	/**
	 * はしご: FACING どおりに置かれ、壁（facing の反対側の隣）に付いていて、チャンク境界をまたいでも全段そろう。
	 * はしごの列にはロープを置かないが、はしごのすぐ手前のロープはそちらへつながっている。
	 */
	@GameTest
	public void laddersFollowFacingAndCrossChunkBorders(GameTestHelper helper) {
		int ox = 3072;
		ServerLevel level = helper.getLevel();
		FeatureData d = data(ox);
		// 追加の合成はしご。y0..y1 は地表(64)より上で、y=64 のサブチャンク境界をまたぐ。
		// A: 自分の列がチャンク境界の西側で、壁が隣のチャンク  B: z 方向の境界  C, D: 東と南向き
		String[] facings = {"west", "north", "east", "south"};
		int[][] cols = {{BX + ox + 15, BZ + 4}, {BX + ox + 4, BZ + 15}, {BX + ox + 8, BZ + 30}, {BX + ox + 24, BZ + 30}};
		for (int i = 0; i < 4; i++) {
			d.ladders.add(new FeatureData.Ladder(cols[i][0], cols[i][1], 62, 67, facings[i]));
		}
		// A の列を通るロープ
		d.rope.clear();
		for (int x = BX + ox + 8; x <= BX + ox + 22; x++) {
			d.rope.add(new int[] {x, 64, BZ + 4});
		}
		FeaturePlan plan = EverestFeatures.planFrom(d, surface(ox));
		placeAll(level, plan, ox);
		for (int i = 0; i < 4; i++) {
			Direction face = Direction.valueOf(facings[i].toUpperCase(java.util.Locale.ROOT));
			for (int y = 62; y <= 67; y++) {
				BlockPos pos = new BlockPos(cols[i][0], y, cols[i][1]);
				BlockState st = level.getBlockState(pos);
				if (st.getBlock() != ModBlocks.FIXED_ROPE_CLIMB) {
					helper.fail("はしごが無い: " + pos);
					return;
				}
				if (st.getValue(FixedRopeClimbBlock.FACING) != face) {
					helper.fail("FACING が違う: " + pos + " " + st.getValue(FixedRopeClimbBlock.FACING));
					return;
				}
				// 壁は facing の反対側。壁を立てて、はしごが付ける（生き残れる）ことを確かめる
				BlockPos wall = pos.relative(face.getOpposite());
				level.setBlock(wall, Blocks.STONE.defaultBlockState(), 2);
				if (!st.is(BlockTags.CLIMBABLE) || !st.getCollisionShape(level, pos).isEmpty()) {
					helper.fail("登れない（climbable でない）か、当たり判定がある: " + pos);
					return;
				}
			}
			if (level.getBlockState(new BlockPos(cols[i][0], 61, cols[i][1])).getBlock() == ModBlocks.FIXED_ROPE_CLIMB
				|| level.getBlockState(new BlockPos(cols[i][0], 68, cols[i][1])).getBlock() == ModBlocks.FIXED_ROPE_CLIMB) {
				helper.fail("はしごが範囲の外にもある: " + i);
				return;
			}
		}
		// 地面を這うロープは climbable でない（歩くと減速しない）
		if (ModBlocks.FIXED_ROPE.defaultBlockState().is(BlockTags.CLIMBABLE)
			|| ModBlocks.FIXED_ROPE_RED.defaultBlockState().is(BlockTags.CLIMBABLE)
			|| ModBlocks.ROPE_ANCHOR.defaultBlockState().is(BlockTags.CLIMBABLE)) {
			helper.fail("地面のロープが climbable になっている");
			return;
		}
		// はしごの列にロープは無い。手前のロープははしごの列の向きへつながっている
		for (int y = 62; y <= 67; y++) {
			if (level.getBlockState(new BlockPos(cols[0][0], y, cols[0][1])).getBlock() instanceof FixedRopeBlock) {
				helper.fail("はしごの列にロープがある");
				return;
			}
		}
		BlockState before = level.getBlockState(new BlockPos(cols[0][0] - 1, 65, cols[0][1]));
		if (!(before.getBlock() instanceof FixedRopeBlock)
			|| conn(before, 2) == RopeConn.NONE) {
			helper.fail("はしごの手前のロープが、はしごへつながっていない");
			return;
		}
		helper.succeed();
	}
}
