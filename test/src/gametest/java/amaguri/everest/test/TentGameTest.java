package amaguri.everest.test;

import amaguri.everest.tent.CampSite;
import amaguri.everest.tent.TentBlocks;
import amaguri.everest.tent.TentData;
import amaguri.everest.tent.TentPartBlock;
import amaguri.everest.tent.TentRoofBlock;
import amaguri.everest.tent.TentWallBlock;
import amaguri.everest.tent.Tents;
import com.mojang.serialization.DataResult;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * W11（テント）の gametest。テストごとに別の場所（x を 1024 ずつずらす）に平らな足場を作って使う。
 * キャンプ地は合成（Tents.setCampProvider）。
 */
public class TentGameTest {
	private static final int BX = 24576;
	private static final int BZ = 24576;
	private static final int GY = 64;

	/** 足場 (x0-30..x0+30, z0-30..z0+30) を石で作り、その上 12 段を空気にする。 */
	private static void flatGround(ServerLevel level, int x0, int z0) {
		for (int x = x0 - 30; x <= x0 + 30; x++) {
			for (int z = z0 - 30; z <= z0 + 30; z++) {
				level.setBlock(new BlockPos(x, GY - 1, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
				level.setBlock(new BlockPos(x, GY, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
				for (int y = GY + 1; y <= GY + 12; y++) {
					level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				}
			}
		}
	}

	private static List<BlockState> snapshot(ServerLevel level, int x0, int z0) {
		List<BlockState> out = new ArrayList<>();
		for (int x = x0 - 6; x <= x0 + 6; x++) {
			for (int z = z0 - 6; z <= z0 + 6; z++) {
				for (int y = GY - 3; y <= GY + 8; y++) {
					out.add(level.getBlockState(new BlockPos(x, y, z)));
				}
			}
		}
		return out;
	}

	private static int countTentBlocks(ServerLevel level, int x0, int z0) {
		int n = 0;
		for (int x = x0 - 6; x <= x0 + 6; x++) {
			for (int z = z0 - 6; z <= z0 + 6; z++) {
				for (int y = GY - 3; y <= GY + 8; y++) {
					if (level.getBlockState(new BlockPos(x, y, z)).getBlock() instanceof TentPartBlock) {
						n++;
					}
				}
			}
		}
		return n;
	}

	private static void campAt(int x, int z, String id) {
		Tents.setCampProvider(() -> List.of(new CampSite(id, x, z, CampSite.radiusOf(id))));
	}

	/** キャンプ地の内側では張れる。外側・半径ぎりぎりの外では張れない（半径は id ごと）。 */
	@GameTest
	public void pitchOnlyInsideCamp(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		int x0 = BX;
		int z0 = BZ;
		flatGround(level, x0, z0);
		try {
			campAt(x0 - 39, z0, "c3"); // 半径 40
			// 内側（中心から 39m）
			BlockPos inside = new BlockPos(x0, GY, z0);
			// 範囲の外（中心から 41m）
			BlockPos outside = new BlockPos(x0 + 2, GY, z0);
			if (CampSite.radiusOf("c3") != 40 || CampSite.radiusOf("bc") != 120 || CampSite.radiusOf("c1") != 80
				|| CampSite.radiusOf("c2") != 100 || CampSite.radiusOf("southcol") != 80) {
				helper.fail("キャンプの半径が決まりと違う");
				return;
			}
			UUID a = UUID.randomUUID();
			Tents.PitchResult r1 = Tents.pitch(level, a, outside, Direction.SOUTH);
			if (r1 != Tents.PitchResult.NOT_IN_CAMP) {
				helper.fail("キャンプの外で張れてしまう / 理由が違う: " + r1);
				return;
			}
			if (countTentBlocks(level, outside.getX(), outside.getZ()) != 0) {
				helper.fail("張れなかったのにブロックが置かれた");
				return;
			}
			Tents.PitchResult r2 = Tents.pitch(level, a, inside, Direction.SOUTH);
			if (r2 != Tents.PitchResult.OK) {
				helper.fail("キャンプの中で張れない: " + r2);
				return;
			}
			if (countTentBlocks(level, inside.getX(), inside.getZ()) != 39) {
				helper.fail("テントのブロックの数が違う（外周 16×2−入口 2＋屋根 9=39）: " + countTentBlocks(level, inside.getX(), inside.getZ()));
				return;
			}
			// キャンプ地が一つも無いとき（features なし）は張れない
			Tents.setCampProvider(List::of);
			Tents.PitchResult r3 = Tents.pitch(level, UUID.randomUUID(), new BlockPos(x0, GY, z0 + 20), Direction.SOUTH);
			if (r3 != Tents.PitchResult.NOT_IN_CAMP) {
				helper.fail("キャンプが無いのに張れる: " + r3);
				return;
			}
			helper.succeed();
		} finally {
			Tents.setCampProvider(null);
		}
	}

	/** 設営してから撤収すると、周りの地形が元どおり（ブロックの状態がすべて同じ）。凹凸の地面（すそを使う）でも同じ。 */
	@GameTest
	public void pitchThenPackRestoresTerrain(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		int x0 = BX + 1024;
		int z0 = BZ;
		flatGround(level, x0, z0);
		// 手前（入口と反対の北側）の地面を 1 段だけ低くして、すそが要る形にする
		for (int x = x0 - 2; x <= x0 + 2; x++) {
			level.setBlock(new BlockPos(x, GY, z0 - 2), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		}
		// 外側（すその外）に岩を 1 つ置く（壊されないこと）
		level.setBlock(new BlockPos(x0 + 4, GY + 1, z0), Blocks.COBBLESTONE.defaultBlockState(), Block.UPDATE_ALL);
		try {
			campAt(x0, z0, "bc");
			List<BlockState> before = snapshot(level, x0, z0);
			UUID owner = UUID.randomUUID();
			Tents.PitchResult r = Tents.pitch(level, owner, new BlockPos(x0, GY, z0), Direction.SOUTH);
			if (r != Tents.PitchResult.OK) {
				helper.fail("張れない: " + r);
				return;
			}
			int placed = countTentBlocks(level, x0, z0);
			if (placed != 39 + 5) {
				// 39 ＋ 低くした北の 1 列（四隅を含む 5 本）のすそ
				helper.fail("ブロック数が違う: " + placed);
				return;
			}
			// 床の上（GY+1）に入口の穴がある（南側の真ん中）
			if (!level.getBlockState(new BlockPos(x0, GY + 1, z0 + 2)).isAir() || !level.getBlockState(new BlockPos(x0, GY + 2, z0 + 2)).isAir()) {
				helper.fail("入口が空いていない");
				return;
			}
			if (!(level.getBlockState(new BlockPos(x0, GY + 3, z0)).getBlock() == TentBlocks.TENT_ROOF)) {
				helper.fail("屋根が無い");
				return;
			}
			// 地面（石）は 1 ブロックも変わっていない（空気の所だけに置いた）
			if (level.getBlockState(new BlockPos(x0, GY, z0)).getBlock() != Blocks.STONE) {
				helper.fail("地面が変わった");
				return;
			}
			Tents.PackResult p = Tents.pack(level, owner, new BlockPos(x0 + 2, GY + 1, z0 - 1));
			if (p != Tents.PackResult.OK) {
				helper.fail("撤収できない: " + p);
				return;
			}
			List<BlockState> after = snapshot(level, x0, z0);
			if (!before.equals(after)) {
				helper.fail("撤収したのに地形が元と違う");
				return;
			}
			if (countTentBlocks(level, x0, z0) != 0) {
				helper.fail("テントのブロックが残っている");
				return;
			}
			// 撤収後はまた張れる（1 人 1 張りの記録も消えている）
			if (Tents.pitch(level, owner, new BlockPos(x0, GY, z0), Direction.EAST) != Tents.PitchResult.OK) {
				helper.fail("撤収後に張り直せない");
				return;
			}
			Tents.pack(level, owner, new BlockPos(x0, GY + 1, z0));
			helper.succeed();
		} finally {
			Tents.setCampProvider(null);
		}
	}

	/** isSheltered は中の空間にいるときだけ true。入口の外・屋根の上・撤収後は false。仲間のテントでも true。 */
	@GameTest
	public void shelteredOnlyInside(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		int x0 = BX + 2048;
		int z0 = BZ;
		flatGround(level, x0, z0);
		try {
			campAt(x0, z0, "bc");
			UUID owner = UUID.randomUUID();
			if (Tents.pitch(level, owner, new BlockPos(x0, GY, z0), Direction.SOUTH) != Tents.PitchResult.OK) {
				helper.fail("張れない");
				return;
			}
			ServerPlayer player = helper.makeMockServerPlayerInLevel();
			player.snapTo(x0 + 0.5, GY + 1.0, z0 + 0.5);
			if (!Tents.isSheltered(player)) {
				helper.fail("中心にいるのに false");
				return;
			}
			player.snapTo(x0 - 0.5, GY + 1.0, z0 + 1.5); // 中の隅
			if (!Tents.isSheltered(player)) {
				helper.fail("中の隅で false");
				return;
			}
			player.snapTo(x0 + 0.5, GY + 1.0, z0 + 2.5); // 入口の穴
			if (Tents.isSheltered(player)) {
				helper.fail("入口の外で true");
				return;
			}
			player.snapTo(x0 + 0.5, GY + 1.0, z0 + 4.5);
			if (Tents.isSheltered(player)) {
				helper.fail("離れた所で true");
				return;
			}
			player.snapTo(x0 + 0.5, GY + 4.0, z0 + 0.5); // 屋根の上
			if (Tents.isSheltered(player)) {
				helper.fail("屋根の上で true");
				return;
			}
			player.snapTo(x0 + 3.5, GY + 1.0, z0 + 0.5); // 壁の外
			if (Tents.isSheltered(player)) {
				helper.fail("壁の外で true");
				return;
			}
			// 持ち主でない人（仲間）も中なら true
			player.snapTo(x0 + 0.5, GY + 1.0, z0 - 0.5);
			if (!Tents.isSheltered(player)) {
				helper.fail("仲間が中で false");
				return;
			}
			Tents.pack(level, owner, new BlockPos(x0, GY + 3, z0));
			player.snapTo(x0 + 0.5, GY + 1.0, z0 + 0.5);
			if (Tents.isSheltered(player)) {
				helper.fail("撤収後に true");
				return;
			}
			helper.succeed();
		} finally {
			Tents.setCampProvider(null);
		}
	}

	/** 他人は撤収できない。持ち主はできる。1 人 1 張り。重なる所・傾斜がきつい所には張れない。 */
	@GameTest
	public void ownershipAndPlacementRules(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		int x0 = BX + 3072;
		int z0 = BZ;
		flatGround(level, x0, z0);
		try {
			campAt(x0, z0, "c2");
			UUID a = UUID.randomUUID();
			UUID b = UUID.randomUUID();
			BlockPos spot = new BlockPos(x0, GY, z0);
			if (Tents.pitch(level, a, spot, Direction.NORTH) != Tents.PitchResult.OK) {
				helper.fail("張れない");
				return;
			}
			int n = countTentBlocks(level, x0, z0);
			if (Tents.pack(level, b, new BlockPos(x0 + 1, GY + 1, z0 + 1)) != Tents.PackResult.NOT_OWNER) {
				helper.fail("他人が撤収できてしまう");
				return;
			}
			if (countTentBlocks(level, x0, z0) != n) {
				helper.fail("他人の撤収でブロックが変わった");
				return;
			}
			if (Tents.pack(level, a, new BlockPos(x0 + 20, GY + 1, z0)) != Tents.PackResult.NONE) {
				helper.fail("テントの無い所で NONE にならない");
				return;
			}
			// 1 人 1 張り
			if (Tents.pitch(level, a, new BlockPos(x0 + 12, GY, z0), Direction.NORTH) != Tents.PitchResult.ALREADY_HAS) {
				helper.fail("1 人で 2 張り張れてしまう");
				return;
			}
			// 他の人は、重なる所に張れない
			if (Tents.pitch(level, b, new BlockPos(x0 + 2, GY, z0), Direction.NORTH) == Tents.PitchResult.OK) {
				helper.fail("既存のテントと重なる所に張れてしまう");
				return;
			}
			// 別の場所には張れる（中の 3×3 が 1 段の差までは可）
			level.setBlock(new BlockPos(x0 + 12, GY + 1, z0 + 1), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
			// 中の 3×3 の隅に 1 段の出っ張り → 高低差 1 まで OK だが、出っ張りが床の高さになり、周りは低い（すそ）
			Tents.PitchResult step = Tents.pitch(level, b, new BlockPos(x0 + 12, GY, z0), Direction.NORTH);
			if (step != Tents.PitchResult.OK) {
				helper.fail("高低差 1 の地面に張れない: " + step);
				return;
			}
			// 高低差 2 は張れない
			UUID c = UUID.randomUUID();
			level.setBlock(new BlockPos(x0 - 12, GY + 1, z0 + 1), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
			level.setBlock(new BlockPos(x0 - 12, GY + 2, z0 + 1), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
			Tents.PitchResult steep = Tents.pitch(level, c, new BlockPos(x0 - 12, GY, z0), Direction.NORTH);
			if (steep != Tents.PitchResult.STEEP && steep != Tents.PitchResult.BLOCKED) {
				helper.fail("傾斜がきつい所に張れてしまう: " + steep);
				return;
			}
			if (countTentBlocks(level, x0 - 12, z0) != 0) {
				helper.fail("張れなかったのにブロックがある");
				return;
			}
			// 空中（足場が無い）にも張れない
			Tents.PitchResult air = Tents.pitch(level, c, new BlockPos(x0 - 20, GY + 5, z0), Direction.NORTH);
			if (air != Tents.PitchResult.STEEP) {
				helper.fail("空中に張れる: " + air);
				return;
			}
			// 持ち主の撤収
			if (Tents.pack(level, a, new BlockPos(x0 + 1, GY + 1, z0 + 1)) != Tents.PackResult.OK) {
				helper.fail("持ち主が撤収できない");
				return;
			}
			helper.succeed();
		} finally {
			Tents.setCampProvider(null);
		}
	}

	/**
	 * 形: 外形 5×5（四隅も置く）、中の 3×3×2 は空気、入口（前の真ん中 1×2）は空気で外から歩いて入れる。
	 * 部品と向き: 南東の角は角の部品、入口の上の屋根はひさしの部品で入口の向き、入口の両隣は入口の縁つき。
	 */
	@GameTest
	public void domeShapeAndInterior(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		int x0 = BX + 5120;
		int z0 = BZ;
		flatGround(level, x0, z0);
		try {
			campAt(x0, z0, "bc");
			UUID owner = UUID.randomUUID();
			if (Tents.pitch(level, owner, new BlockPos(x0, GY, z0), Direction.SOUTH) != Tents.PitchResult.OK) {
				helper.fail("張れない");
				return;
			}
			int base = GY + 1;
			for (int du = -2; du <= 2; du++) {
				for (int dv = -2; dv <= 2; dv++) {
					for (int dy = 0; dy < 2; dy++) {
						BlockState st = level.getBlockState(new BlockPos(x0 + du, base + dy, z0 + dv));
						boolean inner = Math.abs(du) <= 1 && Math.abs(dv) <= 1;
						boolean door = du == 0 && dv == 2;
						if ((inner || door) != st.isAir()) {
							helper.fail("形が違う (" + du + "," + dy + "," + dv + "): " + st);
							return;
						}
						if (!inner && !door && st.getBlock() != TentBlocks.TENT_WALL) {
							helper.fail("外周が側面のブロックでない (" + du + "," + dy + "," + dv + ")");
							return;
						}
					}
					boolean roof = Math.abs(du) <= 1 && Math.abs(dv) <= 1;
					if (roof != (level.getBlockState(new BlockPos(x0 + du, base + 2, z0 + dv)).getBlock() == TentBlocks.TENT_ROOF)) {
						helper.fail("屋根の形が違う (" + du + "," + dv + ")");
						return;
					}
				}
			}
			// 入口の外 → 入口 → 中 と歩ける（2 マスの高さが空いている）
			for (int dv = 3; dv >= 0; dv--) {
				for (int dy = 0; dy < 2; dy++) {
					if (!level.getBlockState(new BlockPos(x0, base + dy, z0 + dv)).isAir()) {
						helper.fail("入口から入れない: dv=" + dv);
						return;
					}
				}
			}
			BlockState corner = level.getBlockState(new BlockPos(x0 + 2, base, z0 + 2));
			if (corner.getValue(TentWallBlock.PIECE) != TentWallBlock.Piece.CORNER || corner.getValue(TentPartBlock.FACING) != Direction.EAST) {
				helper.fail("南東の角の部品が違う: " + corner);
				return;
			}
			BlockState cornerUp = level.getBlockState(new BlockPos(x0 - 2, base + 1, z0 - 2));
			if (cornerUp.getValue(TentWallBlock.PIECE) != TentWallBlock.Piece.CORNER_UPPER || cornerUp.getValue(TentPartBlock.FACING) != Direction.WEST) {
				helper.fail("北西の角の上の部品が違う: " + cornerUp);
				return;
			}
			BlockState visor = level.getBlockState(new BlockPos(x0, base + 2, z0 + 1));
			if (visor.getValue(TentRoofBlock.PIECE) != TentRoofBlock.Piece.TOP_DOOR || visor.getValue(TentPartBlock.FACING) != Direction.SOUTH) {
				helper.fail("ひさしの部品が違う: " + visor);
				return;
			}
			BlockState left = level.getBlockState(new BlockPos(x0 - 1, base, z0 + 2));
			BlockState right = level.getBlockState(new BlockPos(x0 + 1, base + 1, z0 + 2));
			if (left.getValue(TentWallBlock.PIECE) != TentWallBlock.Piece.SIDE_DOOR_B || right.getValue(TentWallBlock.PIECE) != TentWallBlock.Piece.SIDE_UPPER_DOOR_A) {
				helper.fail("入口の両隣の部品が違う: " + left + " / " + right);
				return;
			}
			BlockState side = level.getBlockState(new BlockPos(x0 - 2, base, z0));
			if (side.getValue(TentWallBlock.PIECE) != TentWallBlock.Piece.SIDE || side.getValue(TentPartBlock.FACING) != Direction.WEST) {
				helper.fail("西の辺の部品が違う: " + side);
				return;
			}
			// 見た目はドーム（1 マスを埋めない）だが、当たり判定は 1 マスの箱（中に閉じこもれる・外から入れない）
			if (!corner.isCollisionShapeFullBlock(level, new BlockPos(x0 + 2, base, z0 + 2)) || corner.canOcclude()) {
				helper.fail("当たり判定／隠面の設定が違う");
				return;
			}
			Tents.pack(level, owner, new BlockPos(x0, base, z0));
			helper.succeed();
		} finally {
			Tents.setCampProvider(null);
		}
	}

	/** 保存: コーデックで往復しても持ち主・位置・向きが同じ。ディメンションごとに別の保存名。 */
	@GameTest
	public void dataRoundTripAndPerDimensionId(GameTestHelper helper) {
		TentData d = new TentData();
		UUID u = UUID.randomUUID();
		d.add(new TentData.Entry(u, new BlockPos(1, -1200, -3), Direction.WEST));
		DataResult<Tag> enc = TentData.CODEC.encodeStart(NbtOps.INSTANCE, d);
		if (enc.result().isEmpty()) {
			helper.fail("保存の形にできない");
			return;
		}
		DataResult<TentData> dec = TentData.CODEC.parse(NbtOps.INSTANCE, enc.result().get());
		if (dec.result().isEmpty() || dec.result().get().all().size() != 1) {
			helper.fail("読み戻せない");
			return;
		}
		TentData.Entry e = dec.result().get().all().get(0);
		if (!e.owner().equals(u) || !e.pos().equals(new BlockPos(1, -1200, -3)) || e.facing() != Direction.WEST) {
			helper.fail("内容が変わった");
			return;
		}
		var overworld = TentData.typeFor(net.minecraft.resources.Identifier.fromNamespaceAndPath("minecraft", "overworld"));
		var everest = TentData.typeFor(net.minecraft.resources.Identifier.fromNamespaceAndPath("everest", "everest"));
		if (overworld.id().equals(everest.id()) || !everest.id().getPath().contains("everest")) {
			helper.fail("保存名にディメンション名が入っていない");
			return;
		}
		if (TentData.typeFor(net.minecraft.resources.Identifier.fromNamespaceAndPath("everest", "everest")) != everest) {
			helper.fail("同じディメンションで別の保存の種類になる");
			return;
		}
		helper.succeed();
	}

	/** 撤収のクリック（しゃがみ右クリック）: 持ち主のテントなら撤収されアイテムが戻る。他人のなら残る。 */
	@GameTest
	public void sneakClickPacksOnlyOwnTent(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		int x0 = BX + 4096;
		int z0 = BZ;
		flatGround(level, x0, z0);
		try {
			campAt(x0, z0, "bc");
			ServerPlayer player = helper.makeMockServerPlayerInLevel();
			ServerPlayer other = helper.makeMockServerPlayerInLevel();
			if (Tents.pitch(level, player.getUUID(), new BlockPos(x0, GY, z0), Direction.SOUTH) != Tents.PitchResult.OK) {
				helper.fail("張れない");
				return;
			}
			BlockPos wall = new BlockPos(x0 + 2, GY + 1, z0);
			BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(wall), Direction.EAST, wall, false);
			// しゃがまない右クリックでは何も起きない
			player.setShiftKeyDown(false);
			InteractionResult plain = UseBlockCallback.EVENT.invoker().interact(player, level, InteractionHand.MAIN_HAND, hit);
			if (plain != InteractionResult.PASS || countTentBlocks(level, x0, z0) == 0) {
				helper.fail("しゃがまないのに反応した");
				return;
			}
			if (player.getUUID().equals(other.getUUID())) {
				// 同じ UUID のモックしか作れない環境では、他人のテストを省く
				player.setShiftKeyDown(true);
			} else {
				other.setShiftKeyDown(true);
				InteractionResult denied = UseBlockCallback.EVENT.invoker().interact(other, level, InteractionHand.MAIN_HAND, hit);
				if (denied != InteractionResult.FAIL || countTentBlocks(level, x0, z0) == 0) {
					helper.fail("他人のクリックで撤収された / 結果が違う");
					return;
				}
				player.setShiftKeyDown(true);
			}
			InteractionResult ok = UseBlockCallback.EVENT.invoker().interact(player, level, InteractionHand.MAIN_HAND, hit);
			if (ok == InteractionResult.PASS || ok == InteractionResult.FAIL) {
				helper.fail("持ち主のしゃがみクリックで撤収されない: " + ok);
				return;
			}
			if (countTentBlocks(level, x0, z0) != 0) {
				helper.fail("撤収後にブロックが残っている");
				return;
			}
			helper.succeed();
		} finally {
			Tents.setCampProvider(null);
		}
	}
}
