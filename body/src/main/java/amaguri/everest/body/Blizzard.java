package amaguri.everest.body;

import java.util.List;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;

/**
 * 吹雪（サーバー全体のイベント）。いずれかのプレイヤーが 6500m 以上にいる間だけ次の吹雪までの時間が進み、
 * 15〜25 分に 1 回、2〜4 分続く。状態は {@link BlizzardPayload} でクライアントへ送る。
 */
public final class Blizzard {
	private static final int MIN_GAP = 15 * 60 * 20;
	private static final int MAX_GAP = 25 * 60 * 20;
	private static final int MIN_LEN = 2 * 60 * 20;
	private static final int MAX_LEN = 4 * 60 * 20;

	private static boolean active;
	/** 残り tick。-1 は止めるまで続く（撮影用コマンド）。 */
	private static int ticksLeft;
	private static int untilNext = -1;

	private Blizzard() {}

	public static boolean active() {
		return active;
	}

	/** 撮影用: 止めるまで続ける（seconds が 0 以下）か、指定秒数だけ。 */
	public static void start(MinecraftServer server, int seconds) {
		begin(server, seconds > 0 ? seconds * 20 : -1);
	}

	public static void stop(MinecraftServer server) {
		if (!active) {
			return;
		}
		active = false;
		ticksLeft = 0;
		broadcast(server, false);
	}

	/** サーバー起動・停止で状態を捨てる。 */
	static void reset() {
		active = false;
		ticksLeft = 0;
		untilNext = -1;
	}

	private static void begin(MinecraftServer server, int ticks) {
		boolean was = active;
		active = true;
		ticksLeft = ticks;
		if (!was) {
			broadcast(server, true);
		}
	}

	static void tick(MinecraftServer server) {
		if (active) {
			if (ticksLeft > 0 && --ticksLeft == 0) {
				stop(server);
				untilNext = nextGap(server);
			}
			return;
		}
		List<ServerPlayer> players = server.getPlayerList().getPlayers();
		boolean someoneHigh = false;
		for (ServerPlayer p : players) {
			if (BodyTemp.isEverestLevel(p.level()) && !p.isSpectator()
				&& BodyModel.elevationOfY(p.getY()) >= BodyModel.BLIZZARD_MIN_ELEVATION) {
				someoneHigh = true;
				break;
			}
		}
		if (!someoneHigh) {
			return;
		}
		if (untilNext < 0) {
			untilNext = nextGap(server);
		}
		if (--untilNext <= 0) {
			RandomSource r = server.overworld().getRandom();
			begin(server, MIN_LEN + r.nextInt(MAX_LEN - MIN_LEN + 1));
		}
	}

	private static int nextGap(MinecraftServer server) {
		return MIN_GAP + server.overworld().getRandom().nextInt(MAX_GAP - MIN_GAP + 1);
	}

	static void sendTo(ServerPlayer player) {
		ServerPlayNetworking.send(player, new BlizzardPayload(active));
	}

	private static void broadcast(MinecraftServer server, boolean on) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			sendTo(p);
			if (BodyTemp.isEverestLevel(p.level())) {
				BodyTemp.actionbar(p, on ? "everest.body.blizzard.start" : "everest.body.blizzard.end");
			}
		}
	}
}
