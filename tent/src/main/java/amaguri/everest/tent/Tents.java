package amaguri.everest.tent;

import amaguri.everest.gen.EverestData;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * テント（W11）。キャンプ地の中だけで、一瞬で設営・撤収できる。
 * 公開 API: {@link #isSheltered(ServerPlayer)}。
 */
public final class Tents {
	public enum PitchResult {
		OK,
		/** キャンプ地の外 */
		NOT_IN_CAMP,
		/** すでに 1 張り張っている */
		ALREADY_HAS,
		/** 傾斜がきつい・地面が無い */
		STEEP,
		/** 既存の物と重なる */
		BLOCKED,
		/** 地面の上の面ではない */
		BAD_FACE
	}

	public enum PackResult {
		OK,
		/** そこにテントは無い */
		NONE,
		/** 他人のテント */
		NOT_OWNER
	}

	private static final Supplier<List<CampSite>> DEFAULT_CAMPS = () -> {
		try {
			return CampSite.fromFeatures(EverestData.get().features());
		} catch (RuntimeException | LinkageError e) {
			return List.of();
		}
	};
	private static volatile Supplier<List<CampSite>> campProvider = DEFAULT_CAMPS;

	private Tents() {}

	public static void init() {
		TentBlocks.init();
		UseBlockCallback.EVENT.register(Tents::onUseBlock);
	}

	/** テスト用: キャンプ地を差し替える（null で本来のデータに戻す）。 */
	public static void setCampProvider(Supplier<List<CampSite>> provider) {
		campProvider = provider == null ? DEFAULT_CAMPS : provider;
	}

	public static List<CampSite> camps() {
		return campProvider.get();
	}

	public static boolean inCamp(int x, int z) {
		for (CampSite c : camps()) {
			if (c.contains(x, z)) {
				return true;
			}
		}
		return false;
	}

	// ---- イベント（撤収） ----

	private static InteractionResult onUseBlock(Player player, Level level, InteractionHand hand, net.minecraft.world.phys.BlockHitResult hit) {
		if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown()) {
			return InteractionResult.PASS;
		}
		if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp)) {
			return InteractionResult.PASS;
		}
		if (!(sl.getBlockState(hit.getBlockPos()).getBlock() instanceof TentPartBlock)) {
			return InteractionResult.PASS;
		}
		PackResult r = pack(sl, sp.getUUID(), hit.getBlockPos());
		switch (r) {
			case NONE:
				return InteractionResult.PASS;
			case NOT_OWNER:
				sp.sendOverlayMessage(Component.translatable("everest.tent.not_yours"));
				return InteractionResult.FAIL;
			default:
				giveBack(sp);
				sp.sendOverlayMessage(Component.translatable("everest.tent.packed"));
				return InteractionResult.SUCCESS_SERVER;
		}
	}

	private static void giveBack(ServerPlayer player) {
		ItemStack stack = new ItemStack(TentBlocks.TENT_ITEM);
		if (!player.getInventory().add(stack) || !stack.isEmpty()) {
			player.drop(stack, false);
		}
	}

	public static Component message(PitchResult r) {
		return Component.translatable(switch (r) {
			case ALREADY_HAS -> "everest.tent.already_pitched";
			default -> "everest.tent.cannot_pitch";
		});
	}

	// ---- 設営 ----

	private static BlockPos at(int x, int y, int z) {
		return new BlockPos(x, y, z);
	}

	/** (x,z) の柱の地面の高さ。hi から lo まで下りながら「空気でない物の上が空気」の最初の y。無ければ MIN_VALUE。 */
	private static int groundY(Level level, int x, int z, int hi, int lo) {
		for (int y = hi; y >= lo; y--) {
			if (!level.getBlockState(at(x, y, z)).isAir() && level.getBlockState(at(x, y + 1, z)).isAir()) {
				return y;
			}
		}
		return Integer.MIN_VALUE;
	}

	private static boolean solidGround(Level level, int x, int y, int z) {
		BlockState s = level.getBlockState(at(x, y, z));
		return !s.isAir() && s.getFluidState().isEmpty() && s.isFaceSturdy(level, at(x, y, z), Direction.UP);
	}

	/**
	 * 地面 clicked（その上面）にテントを張る。入口は door（水平の向き）。
	 * 地形は壊さない。空気の所だけに置く。置けなければ何も変えずに理由を返す。
	 */
	public static PitchResult pitch(ServerLevel level, UUID owner, BlockPos clicked, Direction door) {
		if (door.getAxis().isVertical()) {
			door = Direction.NORTH;
		}
		int dx = door.getStepX();
		int dz = door.getStepZ();
		TentData data = TentData.get(level);
		purgeStale(level, data);
		if (data.byOwner(owner) != null) {
			return PitchResult.ALREADY_HAS;
		}
		if (!inCamp(clicked.getX(), clicked.getZ())) {
			return PitchResult.NOT_IN_CAMP;
		}
		int cx = clicked.getX();
		int cz = clicked.getZ();
		int cy = clicked.getY();
		if (level.isOutsideBuildHeight(cy - 4) || level.isOutsideBuildHeight(cy + 6)) {
			return PitchResult.STEEP;
		}
		for (int u = -TentShape.HALF; u <= TentShape.HALF; u++) {
			for (int v = -TentShape.HALF; v <= TentShape.HALF; v++) {
				if (!level.isLoaded(at(cx + u, cy, cz + v))) {
					return PitchResult.BLOCKED;
				}
			}
		}
		if (!solidGround(level, cx, cy, cz)) {
			return PitchResult.STEEP;
		}
		// 中の 3×3 の地面の高低差
		int minG = Integer.MAX_VALUE;
		int maxG = Integer.MIN_VALUE;
		for (int v = -1; v <= 1; v++) {
			for (int u = -1; u <= 1; u++) {
				int g = (u == 0 && v == 0) ? cy : groundY(level, cx + u, cz + v, cy + 1, cy - 2);
				if (g == Integer.MIN_VALUE || !solidGround(level, cx + u, g, cz + v)) {
					return PitchResult.STEEP;
				}
				minG = Math.min(minG, g);
				maxG = Math.max(maxG, g);
			}
		}
		if (maxG - minG > 1) {
			return PitchResult.STEEP;
		}
		int base = maxG + 1;
		// 外周の地面（すその長さ）と入口の段差
		List<int[]> skirt = TentShape.skirtColumns(dx, dz);
		int[] skirtGround = new int[skirt.size()];
		for (int i = 0; i < skirt.size(); i++) {
			int g = groundY(level, cx + skirt.get(i)[0], cz + skirt.get(i)[1], base, base - 3);
			if (g == Integer.MIN_VALUE || g < base - 2) {
				return PitchResult.STEEP;
			}
			if (g > base - 1) {
				return PitchResult.BLOCKED;
			}
			skirtGround[i] = g;
		}
		int[] dc = TentShape.doorColumn(dx, dz);
		int doorG = groundY(level, cx + dc[0], cz + dc[1], base, base - 3);
		if (doorG == Integer.MIN_VALUE || doorG < base - 2) {
			return PitchResult.STEEP;
		}
		if (doorG > base - 1) {
			return PitchResult.BLOCKED;
		}
		if (level.isOutsideBuildHeight(base + TentShape.INNER_HEIGHT)) {
			return PitchResult.STEEP;
		}
		// 置く所がすべて空気か
		for (int[] h : TentShape.hollow(dx, dz)) {
			if (!level.getBlockState(at(cx + h[0], base + h[1], cz + h[2])).isAir()) {
				return PitchResult.BLOCKED;
			}
		}
		List<TentShape.Cell> shell = TentShape.shell(dx, dz);
		for (TentShape.Cell c : shell) {
			if (!level.getBlockState(at(cx + c.du(), base + c.dy(), cz + c.dv())).isAir()) {
				return PitchResult.BLOCKED;
			}
		}
		for (int i = 0; i < skirt.size(); i++) {
			for (int y = skirtGround[i] + 1; y < base; y++) {
				if (!level.getBlockState(at(cx + skirt.get(i)[0], y, cz + skirt.get(i)[1])).isAir()) {
					return PitchResult.BLOCKED;
				}
			}
		}
		// 置く
		BlockState wall = TentBlocks.TENT_WALL.defaultBlockState();
		BlockState roof = TentBlocks.TENT_ROOF.defaultBlockState();
		for (TentShape.Cell c : shell) {
			level.setBlock(at(cx + c.du(), base + c.dy(), cz + c.dv()), c.kind() == TentShape.Kind.ROOF ? roof : wall, Block.UPDATE_ALL);
		}
		for (int i = 0; i < skirt.size(); i++) {
			for (int y = skirtGround[i] + 1; y < base; y++) {
				level.setBlock(at(cx + skirt.get(i)[0], y, cz + skirt.get(i)[1]), wall, Block.UPDATE_ALL);
			}
		}
		data.add(new TentData.Entry(owner, at(cx, base, cz), door));
		level.playSound(null, at(cx, base, cz), SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1.0F, 0.8F);
		return PitchResult.OK;
	}

	// ---- 撤収 ----

	/** at を含むテントを探す（外形の箱の中）。 */
	private static TentData.Entry find(TentData data, BlockPos p) {
		for (TentData.Entry e : data.all()) {
			BlockPos o = e.pos();
			if (Math.abs(p.getX() - o.getX()) <= TentShape.HALF && Math.abs(p.getZ() - o.getZ()) <= TentShape.HALF
				&& p.getY() >= o.getY() - 2 && p.getY() <= o.getY() + TentShape.INNER_HEIGHT) {
				return e;
			}
		}
		return null;
	}

	/** actor が at のテントを撤収する。持ち主でなければ何もしない。 */
	public static PackResult pack(ServerLevel level, UUID actor, BlockPos at) {
		TentData data = TentData.get(level);
		TentData.Entry e = find(data, at);
		if (e == null) {
			return PackResult.NONE;
		}
		if (!e.owner().equals(actor)) {
			return PackResult.NOT_OWNER;
		}
		remove(level, data, e);
		return PackResult.OK;
	}

	private static void remove(ServerLevel level, TentData data, TentData.Entry e) {
		BlockPos o = e.pos();
		int dx = e.facing().getStepX();
		int dz = e.facing().getStepZ();
		for (TentShape.Cell c : TentShape.shell(dx, dz)) {
			clear(level, at(o.getX() + c.du(), o.getY() + c.dy(), o.getZ() + c.dv()));
		}
		for (int[] col : TentShape.skirtColumns(dx, dz)) {
			for (int y = o.getY() - 1; y >= o.getY() - 3; y--) {
				if (!clear(level, at(o.getX() + col[0], y, o.getZ() + col[1]))) {
					break;
				}
			}
		}
		data.remove(e);
		level.playSound(null, o, SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 1.0F, 0.9F);
	}

	/** テントのブロックなら空気にして true。 */
	private static boolean clear(ServerLevel level, BlockPos p) {
		if (level.getBlockState(p).getBlock() instanceof TentPartBlock) {
			level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			return true;
		}
		return false;
	}

	/** 屋根が無くなった（クリエで壊された等）テントの記録を消す。 */
	private static void purgeStale(ServerLevel level, TentData data) {
		for (TentData.Entry e : data.all()) {
			BlockPos o = e.pos();
			if (level.isLoaded(o) && !(level.getBlockState(o.above(TentShape.INNER_HEIGHT)).getBlock() instanceof TentPartBlock)) {
				remove(level, data, e);
			}
		}
	}

	// ---- 公開 API ----

	/** 自分か仲間のテントの中（中の空間）にいるか。 */
	public static boolean isSheltered(ServerPlayer player) {
		ServerLevel level = player.level();
		TentData data = TentData.get(level);
		double px = player.getX();
		double py = player.getY();
		double pz = player.getZ();
		int bx = (int) Math.floor(px);
		int bz = (int) Math.floor(pz);
		for (TentData.Entry e : data.all()) {
			BlockPos o = e.pos();
			if (Math.abs(bx - o.getX()) <= 1 && Math.abs(bz - o.getZ()) <= 1
				&& py >= o.getY() - 1.2 && py < o.getY() + TentShape.INNER_HEIGHT) {
				return true;
			}
		}
		return false;
	}
}
