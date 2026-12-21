package amaguri.everest.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelData;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;

import java.util.Set;

/** W2 の入口: ChunkGenerator の登録・新規ワールドのスポーン・/everest tp。 */
public final class EverestGen {
	private EverestGen() {}

	public static final String MOD_ID = "everest";
	public static final Identifier ID = Identifier.fromNamespaceAndPath(MOD_ID, "everest");
	public static final ResourceKey<Level> DIMENSION = ResourceKey.create(Registries.DIMENSION, ID);
	public static final String[] DESTINATIONS = {"bc", "c1", "c2", "c3", "southcol", "summit", "ladder"};

	public static void init() {
		Registry.register(BuiltInRegistries.CHUNK_GENERATOR, ID, EverestChunkGenerator.CODEC);
		ServerLifecycleEvents.SERVER_STARTED.register(EverestGen::onServerStarted);
		CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> {
			LiteralArgumentBuilder<CommandSourceStack> tp = Commands.literal("tp");
			for (String id : DESTINATIONS) {
				tp.then(Commands.literal(id).executes(c -> teleport(c.getSource(), id)));
			}
			// OP 要求は子ノードに付ける（/everest pack は誰でも使えるように）
			dispatcher.register(Commands.literal("everest")
				.then(tp.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))));
		});
	}

	/** エベレストの地形を持つレベル（プリセットの overworld、無ければ everest:everest 次元）。 */
	public static ServerLevel everestLevel(MinecraftServer server) {
		ServerLevel o = server.overworld();
		if (o.getChunkSource().getGenerator() instanceof EverestChunkGenerator) return o;
		ServerLevel e = server.getLevel(DIMENSION);
		if (e != null && e.getChunkSource().getGenerator() instanceof EverestChunkGenerator) return e;
		return null;
	}

	private static void onServerStarted(MinecraftServer server) {
		ServerLevel level = server.overworld();
		if (!(level.getChunkSource().getGenerator() instanceof EverestChunkGenerator)) return;
		// 新規ワールドの初回起動（ゲーム時間がほぼ 0）だけ、ワールドスポーンを BC に置く
		if (level.getGameTime() > 200) return;
		int[] bc = destination(EverestData.get().features(), "bc");
		if (bc == null) return;
		level.setRespawnData(LevelData.RespawnData.of(Level.OVERWORLD, new BlockPos(bc[0], bc[1] + 1, bc[2]), 0.0f, 0.0f));
	}

	/** features.json から行き先の地表座標 {x,y,z} を返す（y は地表）。無ければ null。 */
	public static int[] destination(JsonObject features, String id) {
		if (features == null) return null;
		if (id.equals("summit")) {
			if (!features.has("summit")) return null;
			JsonObject s = features.getAsJsonObject("summit");
			int x = s.get("x").getAsInt();
			int z = s.get("z").getAsInt();
			int y = s.has("y") ? s.get("y").getAsInt() : EverestData.NO_Y;
			int sy = EverestData.get().surfaceY(x, z);
			return new int[] {x, sy != EverestData.NO_Y ? sy : y, z};
		}
		if (id.equals("ladder")) { // 確認用: 一番長い縦ロープの下
			if (!features.has("ladders")) return null;
			int[] best = null; int bh = -1;
			for (JsonElement e : features.getAsJsonArray("ladders")) {
				JsonObject l = e.getAsJsonObject();
				int h = l.get("y1").getAsInt() - l.get("y0").getAsInt();
				if (h > bh) { bh = h; best = new int[] {l.get("x").getAsInt(), l.get("y0").getAsInt() - 1, l.get("z").getAsInt()}; }
			}
			return best;
		}
		if (!features.has("camps")) return null;
		JsonArray camps = features.getAsJsonArray("camps");
		for (JsonElement e : camps) {
			JsonObject c = e.getAsJsonObject();
			if (c.get("id").getAsString().equals(id)) {
				return new int[] {c.get("x").getAsInt(), c.get("y").getAsInt(), c.get("z").getAsInt()};
			}
		}
		return null;
	}

	private static int teleport(CommandSourceStack src, String id) {
		ServerLevel level = everestLevel(src.getServer());
		if (level == null) {
			src.sendFailure(Component.literal("エベレストのワールドではありません"));
			return 0;
		}
		int[] p = destination(EverestData.get().features(), id);
		if (p == null) {
			src.sendFailure(Component.literal("行き先が見つかりません: " + id));
			return 0;
		}
		ServerPlayer player = src.getPlayer();
		if (player == null) {
			src.sendFailure(Component.literal("プレイヤーだけが使えます"));
			return 0;
		}
		player.teleportTo(level, p[0] + 0.5, p[1] + 1.0, p[2] + 0.5, Set.of(), player.getYRot(), player.getXRot(), true);
		src.sendSuccess(() -> Component.literal("移動しました: " + id), true);
		return 1;
	}
}
