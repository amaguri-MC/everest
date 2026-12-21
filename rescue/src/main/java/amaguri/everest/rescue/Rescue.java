package amaguri.everest.rescue;

import amaguri.everest.body.BodyTemp;
import amaguri.everest.body.Soup;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;

/**
 * 倒れる・手当て（W16）。エベレスト型の次元では体力が尽きても死なず「倒れた」状態になる。
 * 持ち物はそのまま。応急キットで手当てすると復活する。
 * /kill や奈落のような無敵を無視するダメージは、ふつうに死ぬ（抜け出せなくなるのを防ぐ）。
 */
public final class Rescue {
	private Rescue() {}

	/** 倒れているか（全員に同期・永続。死んでリスポーンしたら消える）。 */
	public static final AttachmentType<Boolean> DOWNED = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath("everest", "downed"),
		b -> b.persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** サーバーにいる人数と、エベレスト型の次元で生きている（倒れていない・スペクテイター以外の）人数。 */
	public record Census(int players, int alive) {}

	private record Treatment(ServerPlayer target, double x, double y, double z, int left) {}

	private static final Map<UUID, Treatment> TREATMENTS = new HashMap<>();
	/** テスト用: テストの世界はエベレストの次元ではなく、モックはクリエ固定なので、サバイバルでエベレストにいる扱いにする。 */
	private static final Set<UUID> FORCED = new HashSet<>();
	private static boolean wiped;

	static void init() {
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (!(entity instanceof ServerPlayer p) || !isEverestPlayer(p) || isExempt(p)
					|| source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
				return true;
			}
			down(p);
			return false;
		});
		// 倒れている間はそれ以上ダメージを受けない
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
			!(entity instanceof ServerPlayer p && isDowned(p) && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)));
		ServerTickEvents.END_SERVER_TICK.register(Rescue::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.getPlayer()));
		ServerLifecycleEvents.SERVER_STARTING.register(server -> reset());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> reset());
	}

	private static void reset() {
		TREATMENTS.clear();
		wiped = false;
	}

	// ---- 公開 API ----

	/** 倒れているか。クライアントでも読める。 */
	public static boolean isDowned(Player p) {
		return p.getAttachedOrElse(DOWNED, false);
	}

	public static boolean isSolo(MinecraftServer server) {
		return server.getPlayerList().getPlayers().size() <= 1;
	}

	/** 倒れた本人が自分のザックを開けてよいか（ソロか全滅）。 */
	public static boolean canOpenOwnPack(ServerPlayer p) {
		Census c = census(p.level().getServer());
		return RescueRules.canSelfTreat(isDowned(p), c.players(), c.alive());
	}

	// ---- 判定 ----

	public static boolean isEverestPlayer(ServerPlayer p) {
		return FORCED.contains(p.getUUID()) || BodyTemp.isEverestLevel(p.level());
	}

	private static boolean isExempt(ServerPlayer p) {
		return !FORCED.contains(p.getUUID()) && (p.isCreative() || p.isSpectator());
	}

	/** テスト用。 */
	public static void forceForTest(ServerPlayer p, boolean on) {
		if (on) {
			FORCED.add(p.getUUID());
		} else {
			FORCED.remove(p.getUUID());
		}
	}

	public static Census census(MinecraftServer server) {
		return census(server.getPlayerList().getPlayers());
	}

	public static Census census(List<ServerPlayer> players) {
		int alive = 0;
		for (ServerPlayer p : players) {
			if (isEverestPlayer(p) && !p.isSpectator() && p.isAlive() && !isDowned(p)) {
				alive++;
			}
		}
		return new Census(players.size(), alive);
	}

	/** 空腹は無し: エベレストにいる人の満腹度を満タンに保つ。 */
	public static void keepFed(ServerPlayer p) {
		if (isEverestPlayer(p) && p.getFoodData().getFoodLevel() < 20) {
			p.getFoodData().setFoodLevel(20);
		}
	}

	public static boolean holdsKit(Player p) {
		return p.getMainHandItem().getItem() == ModRescue.FIRST_AID_KIT
			|| p.getOffhandItem().getItem() == ModRescue.FIRST_AID_KIT;
	}

	// ---- 倒れる・復活 ----

	public static void down(ServerPlayer p) {
		p.setHealth(RescueRules.DOWNED_HEALTH);
		if (isDowned(p)) {
			return;
		}
		p.stopRiding();
		p.stopUsingItem();
		if (p.containerMenu != p.inventoryMenu) {
			p.closeContainer();
		}
		Soup.cancel(p, false);
		cancel(p, true);
		p.resetFallDistance();
		p.setAttached(DOWNED, true);
		p.setPose(Pose.SWIMMING);
		announceWipe(p.level().getServer());
	}

	public static void revive(ServerPlayer p) {
		p.removeAttached(DOWNED);
		p.setHealth(RescueRules.REVIVE_HEALTH);
		p.setPose(Pose.STANDING);
		p.resetFallDistance();
		p.invulnerableTime = RescueRules.REVIVE_GRACE_TICKS;
		p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.5F, 1.4F);
	}

	// ---- 手当て ----

	public static boolean isTreating(ServerPlayer rescuer) {
		return TREATMENTS.containsKey(rescuer.getUUID());
	}

	/** 手当てを始める（すでに同じ相手を手当て中なら続ける）。始められたら true。 */
	public static boolean startTreatment(ServerPlayer rescuer, ServerPlayer target, Census census) {
		if (!canTreat(rescuer, target, census)) {
			return false;
		}
		Treatment mine = TREATMENTS.get(rescuer.getUUID());
		if (mine != null && mine.target == target) {
			return true;
		}
		for (Treatment t : TREATMENTS.values()) {
			if (t.target == target) {
				actionbar(rescuer, Component.translatable("everest.rescue.busy"));
				return false;
			}
		}
		TREATMENTS.put(rescuer.getUUID(),
			new Treatment(target, rescuer.getX(), rescuer.getY(), rescuer.getZ(), RescueRules.TREAT_TICKS));
		rescuer.level().playSound(null, target.getX(), target.getY(), target.getZ(),
			SoundEvents.WOOL_PLACE, SoundSource.PLAYERS, 0.8F, 1.3F);
		progress(rescuer, target, 0);
		return true;
	}

	private static boolean canTreat(ServerPlayer rescuer, ServerPlayer target, Census census) {
		if (!isDowned(target) || !target.isAlive() || rescuer.isSpectator() || !holdsKit(rescuer)) {
			return false;
		}
		if (rescuer == target) {
			return RescueRules.canSelfTreat(true, census.players(), census.alive());
		}
		return !isDowned(rescuer) && rescuer.level() == target.level()
			&& rescuer.distanceToSqr(target) <= RescueRules.TREAT_RANGE * RescueRules.TREAT_RANGE;
	}

	/** 手当てを 1 tick 進める。 */
	public static void tickTreatment(ServerPlayer rescuer, Census census) {
		Treatment t = TREATMENTS.get(rescuer.getUUID());
		if (t == null) {
			return;
		}
		double dx = rescuer.getX() - t.x;
		double dy = rescuer.getY() - t.y;
		double dz = rescuer.getZ() - t.z;
		double max = RescueRules.MOVE_TOLERANCE;
		if (dx * dx + dy * dy + dz * dz > max * max || !canTreat(rescuer, t.target, census)) {
			cancel(rescuer, true);
			return;
		}
		int left = t.left - 1;
		if (left <= 0) {
			TREATMENTS.remove(rescuer.getUUID());
			revive(t.target);
			actionbar(t.target, Component.translatable("everest.rescue.revived"));
			if (rescuer != t.target) {
				actionbar(rescuer, Component.translatable("everest.rescue.done", t.target.getDisplayName()));
			}
			return;
		}
		TREATMENTS.put(rescuer.getUUID(), new Treatment(t.target, t.x, t.y, t.z, left));
		if (left % 5 == 0) {
			progress(rescuer, t.target, 100 * (RescueRules.TREAT_TICKS - left) / RescueRules.TREAT_TICKS);
		}
	}

	private static void cancel(ServerPlayer rescuer, boolean message) {
		Treatment t = TREATMENTS.remove(rescuer.getUUID());
		if (t == null || !message) {
			return;
		}
		actionbar(rescuer, Component.translatable("everest.rescue.cancel"));
		if (rescuer != t.target) {
			actionbar(t.target, Component.translatable("everest.rescue.cancel"));
		}
	}

	private static void forget(ServerPlayer p) {
		cancel(p, false);
		for (Map.Entry<UUID, Treatment> e : Map.copyOf(TREATMENTS).entrySet()) {
			if (e.getValue().target == p) {
				TREATMENTS.remove(e.getKey());
			}
		}
	}

	private static void progress(ServerPlayer rescuer, ServerPlayer target, int percent) {
		String bar = RescueRules.progressBar(percent);
		actionbar(rescuer, Component.translatable("everest.rescue.treating", bar, percent));
		if (rescuer != target) {
			actionbar(target, Component.translatable("everest.rescue.being_treated", bar, percent));
		}
	}

	static void actionbar(ServerPlayer p, Component text) {
		if (p.connection != null) {
			p.sendSystemMessage(text, true);
		}
	}

	// ---- 毎 tick ----

	private static void tick(MinecraftServer server) {
		List<ServerPlayer> players = server.getPlayerList().getPlayers();
		for (ServerPlayer p : players) {
			keepFed(p);
		}
		announceWipe(server);
		if (TREATMENTS.isEmpty()) {
			return;
		}
		Census c = census(server);
		for (ServerPlayer p : List.copyOf(players)) {
			tickTreatment(p, c);
		}
	}

	/** 全滅になった瞬間に全員へ知らせる。 */
	private static void announceWipe(MinecraftServer server) {
		List<ServerPlayer> players = server.getPlayerList().getPlayers();
		Census c = census(players);
		int downed = 0;
		for (ServerPlayer p : players) {
			if (isDowned(p)) {
				downed++;
			}
		}
		boolean now = RescueRules.isWipe(c.players(), c.alive(), downed);
		if (now && !wiped) {
			for (ServerPlayer p : players) {
				actionbar(p, Component.translatable("everest.rescue.wipe"));
			}
		}
		wiped = now;
	}
}
