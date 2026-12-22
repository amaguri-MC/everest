package amaguri.greatwall.gen;

import amaguri.greatwall.GreatWall;
import amaguri.greatwall.core.GwData;
import amaguri.greatwall.core.GwRoute;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/** W1 の入口: 生成器とバイオーム源の登録・新規ワールドのスポーン・/gw。 */
public final class GwGen {
	private GwGen() {}

	public static final Identifier GENERATOR_ID = Identifier.fromNamespaceAndPath(GreatWall.MOD_ID, "great_wall");
	public static final Identifier BIOME_SOURCE_ID = Identifier.fromNamespaceAndPath(GreatWall.MOD_ID, "regions");
	/** スポーンする歩いた距離。 */
	static final int SPAWN_S = 6;

	public static void init() {
		Registry.register(BuiltInRegistries.CHUNK_GENERATOR, GENERATOR_ID, GwChunkGenerator.CODEC);
		Registry.register(BuiltInRegistries.BIOME_SOURCE, BIOME_SOURCE_ID, RegionBiomeSource.CODEC);
		ServerLifecycleEvents.SERVER_STARTED.register(GwGen::onServerStarted);
		CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> {
			GwRoute route = GwData.route();
			LiteralArgumentBuilder<CommandSourceStack> tp = Commands.literal("tp");
			for (GwRoute.Segment g : route.segments) {
				tp.then(Commands.literal(g.id()).executes(c -> teleport(c.getSource(), Math.max(SPAWN_S, g.s0()))));
			}
			tp.then(Commands.argument("distance", IntegerArgumentType.integer(0, route.total()))
					.executes(c -> teleport(c.getSource(), IntegerArgumentType.getInteger(c, "distance"))));
			// OP 要求は tp だけ（/gw where は誰でも）
			dispatcher.register(Commands.literal("gw")
					.then(tp.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)))
					.then(Commands.literal("where").executes(c -> where(c.getSource()))));
		});
	}

	/** 進む向きの yaw（南=0, 西=90）。 */
	static float yaw(GwRoute r, int s) {
		int a = r.clamp(s - 2), b = r.clamp(s + 4);
		return (float) Math.toDegrees(Math.atan2(-(r.x[b] - r.x[a]), r.z[b] - r.z[a]));
	}

	private static boolean isGreatWall(ServerLevel level) {
		return level.getChunkSource().getGenerator() instanceof GwChunkGenerator;
	}

	private static void onServerStarted(MinecraftServer server) {
		ServerLevel level = server.overworld();
		// 新規ワールドの初回起動（ゲーム時間がほぼ 0）だけ
		if (!isGreatWall(level) || level.getGameTime() > 200) return;
		GwRoute r = GwData.route();
		BlockPos pos = BlockPos.containing(r.x[SPAWN_S], Math.ceil(amaguri.greatwall.wall.WallPlan.get().deck(SPAWN_S)), r.z[SPAWN_S]);
		level.setRespawnData(LevelData.RespawnData.of(Level.OVERWORLD, pos, yaw(r, SPAWN_S), 0.0f));
		// 周りにばらけると壁の下に出るので、ぴったりの位置に
		level.getGameRules().set(GameRules.RESPAWN_RADIUS, 0, server);
	}

	private static int teleport(CommandSourceStack src, int s) {
		ServerLevel level = src.getServer().overworld();
		ServerPlayer player = src.getPlayer();
		if (!isGreatWall(level) || player == null) {
			src.sendFailure(Component.literal(player == null ? "プレイヤーだけが使えます" : "万里の長城のワールドではありません"));
			return 0;
		}
		GwRoute r = GwData.route();
		int i = r.clamp(s);
		player.teleportTo(level, r.x[i], Math.ceil(amaguri.greatwall.wall.WallPlan.get().deck(i)), r.z[i], Set.of(), yaw(r, i), 0.0f, true);
		src.sendSuccess(() -> Component.literal("移動しました: " + r.segmentAt(i).label() + "（" + i + " / " + r.total() + "）"), true);
		return 1;
	}

	private static int where(CommandSourceStack src) {
		if (!isGreatWall(src.getLevel())) {
			src.sendFailure(Component.literal("万里の長城のワールドではありません"));
			return 0;
		}
		GwRoute r = GwData.route();
		Vec3 p = src.getPosition();
		GwRoute.Hit h = r.nearest(p.x, p.z, 200);
		if (h == null) h = r.nearest(p.x, p.z, 4000);
		if (h == null) {
			src.sendFailure(Component.literal("道から遠く離れています"));
			return 0;
		}
		int s = (int) Math.round(h.s());
		String label = r.segmentAt(h.s()).label();
		src.sendSuccess(() -> Component.literal(label + "　歩いた距離 " + s + " / " + r.total()), false);
		return 1;
	}
}
