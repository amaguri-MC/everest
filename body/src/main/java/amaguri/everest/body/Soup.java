package amaguri.everest.body;

import amaguri.everest.tent.Tents;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * スープ作り。ガスバーナーにコッヘルを持って右クリック → 5 秒（吹雪中の屋外は 10 秒）煮て、その場で飲む。
 * 何も消費しない。調理中に離れる・バーナーが無くなる・次元が変わると中止。
 * しゃがみ右クリックでバーナーをアイテムに戻す。
 */
public final class Soup {
	/** この距離（ブロック）より離れたら中止。 */
	public static final double LEAVE_DISTANCE = 6.0;

	private record Session(ServerLevel level, BlockPos pos, int total, int left) {
		Session tick() {
			return new Session(level, pos, total, left - 1);
		}
	}

	private static final Map<UUID, Session> SESSIONS = new HashMap<>();

	private Soup() {}

	static void init() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			BlockPos pos = hit.getBlockPos();
			if (!(level.getBlockState(pos).getBlock() instanceof GasBurnerBlock)) {
				return InteractionResult.PASS;
			}
			if (hand != InteractionHand.MAIN_HAND || player.isSpectator()) {
				return InteractionResult.PASS;
			}
			if (level.isClientSide() || !(player instanceof ServerPlayer sp)) {
				return InteractionResult.SUCCESS;
			}
			if (sp.isShiftKeyDown()) {
				pickUp(sp, pos);
			} else if (holdsKocher(sp)) {
				start(sp, pos);
			} else {
				BodyTemp.actionbar(sp, "everest.body.cook.need_kocher");
			}
			return InteractionResult.SUCCESS;
		});
	}

	static void reset() {
		SESSIONS.clear();
	}

	public static boolean holdsKocher(ServerPlayer p) {
		return isKocher(p.getMainHandItem()) || isKocher(p.getOffhandItem());
	}

	private static boolean isKocher(ItemStack s) {
		return s.getItem() == ModBody.KOCHER;
	}

	public static boolean isCooking(ServerPlayer p) {
		return SESSIONS.containsKey(p.getUUID());
	}

	private static boolean burnerBusy(BlockPos pos) {
		for (Session s : SESSIONS.values()) {
			if (s.pos.equals(pos)) {
				return true;
			}
		}
		return false;
	}

	/** 調理を始める。始められたら true。 */
	public static boolean start(ServerPlayer p, BlockPos pos) {
		ServerLevel level = p.level();
		BlockState st = level.getBlockState(pos);
		if (!(st.getBlock() instanceof GasBurnerBlock)) {
			return false;
		}
		Session mine = SESSIONS.get(p.getUUID());
		if (mine != null && mine.pos.equals(pos)) {
			return false;
		}
		if (burnerBusy(pos)) {
			BodyTemp.actionbar(p, "everest.body.cook.busy");
			return false;
		}
		cancel(p, false);
		boolean blizzardOutdoors = BodyTemp.isBlizzard(level) && !Tents.isSheltered(p);
		int total = BodyModel.cookTicks(BodyTemp.isBlizzard(level), Tents.isSheltered(p));
		level.setBlock(pos, st.setValue(GasBurnerBlock.LIT, true), Block.UPDATE_ALL);
		level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 0.8F, 1.1F);
		SESSIONS.put(p.getUUID(), new Session(level, pos, total, total));
		BodyTemp.actionbar(p, blizzardOutdoors ? "everest.body.cook.start_slow" : "everest.body.cook.start");
		return true;
	}

	/** 毎 tick、調理中のプレイヤーだけ進める。 */
	public static void tick(ServerPlayer p) {
		Session s = SESSIONS.get(p.getUUID());
		if (s == null) {
			return;
		}
		BlockState st = s.level.getBlockState(s.pos);
		if (!p.isAlive() || p.level() != s.level || !(st.getBlock() instanceof GasBurnerBlock)) {
			cancel(p, true);
			return;
		}
		double dx = p.getX() - (s.pos.getX() + 0.5);
		double dy = p.getY() - (s.pos.getY() + 0.5);
		double dz = p.getZ() - (s.pos.getZ() + 0.5);
		if (dx * dx + dy * dy + dz * dz > LEAVE_DISTANCE * LEAVE_DISTANCE) {
			cancel(p, true);
			return;
		}
		Session n = s.tick();
		double x = s.pos.getX() + 0.5;
		double y = s.pos.getY() + 1.1;
		double z = s.pos.getZ() + 0.5;
		int t = s.total - n.left;
		// 湯気（server から出すので、見ている全員に見える）
		s.level.sendParticles(ParticleTypes.CLOUD, x, y + 0.45, z, 1, 0.12, 0.02, 0.12, 0.012);
		if (t % 40 == 1) {
			s.level.playSound(null, x, y, z, ModBody.SIMMER, SoundSource.BLOCKS, 0.7F, 1.0F);
		}
		if (n.left <= 0) {
			SESSIONS.remove(p.getUUID());
			s.level.setBlock(s.pos, st.setValue(GasBurnerBlock.LIT, false), Block.UPDATE_ALL);
			s.level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.GENERIC_DRINK, SoundSource.PLAYERS, 0.9F, 1.0F);
			BodyTemp.drinkSoup(p);
			BodyTemp.actionbar(p, "everest.body.cook.done");
		} else {
			SESSIONS.put(p.getUUID(), n);
		}
	}

	/** 調理を中止する（バーナーの炎を消す）。 */
	public static void cancel(ServerPlayer p, boolean message) {
		Session s = SESSIONS.remove(p.getUUID());
		if (s == null) {
			return;
		}
		BlockState st = s.level.getBlockState(s.pos);
		if (st.getBlock() instanceof GasBurnerBlock && st.getValue(GasBurnerBlock.LIT)) {
			s.level.setBlock(s.pos, st.setValue(GasBurnerBlock.LIT, false), Block.UPDATE_ALL);
			s.level.playSound(null, s.pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5F, 1.2F);
		}
		if (message) {
			BodyTemp.actionbar(p, "everest.body.cook.cancel");
		}
	}

	/** しゃがみ右クリック: バーナーをアイテムに戻す（持ち物がいっぱいなら足元に落とす）。 */
	private static void pickUp(ServerPlayer p, BlockPos pos) {
		ServerLevel level = p.level();
		for (Map.Entry<UUID, Session> e : Map.copyOf(SESSIONS).entrySet()) {
			if (e.getValue().pos.equals(pos)) {
				ServerPlayer cook = level.getServer().getPlayerList().getPlayer(e.getKey());
				if (cook != null) {
					cancel(cook, true);
				} else {
					SESSIONS.remove(e.getKey());
				}
			}
		}
		level.removeBlock(pos, false);
		ItemStack stack = new ItemStack(ModBody.GAS_BURNER_ITEM);
		if (!p.getInventory().add(stack)) {
			Block.popResource(level, pos, stack);
		}
		level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.4F, 1.4F);
	}
}
