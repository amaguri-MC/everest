package amaguri.greatwall.wall;

import amaguri.greatwall.gen.GwChunkGenerator;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** 塔の番号の看板に文字を書く。読み込み中のチャンクに触ると固まるので、次の tick 以降、読み込み済みになってから書く。 */
public final class WallSigns {
	private WallSigns() {}

	private static final Map<ServerLevel, Set<Long>> PENDING = new ConcurrentHashMap<>();

	/** MOD の初期化で1度だけ呼ぶ。 */
	public static void init() {
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, isNew) -> {
			if (!(level.getChunkSource().getGenerator() instanceof GwChunkGenerator)) return;
			ChunkPos p = chunk.getPos();
			if (WallPlan.get().signsIn(p.getMinBlockX() >> 4, p.getMinBlockZ() >> 4).isEmpty()) return;
			PENDING.computeIfAbsent(level, k -> ConcurrentHashMap.newKeySet()).add(p.pack());
		});
		ServerChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
			Set<Long> set = PENDING.get(level);
			if (set != null) set.remove(chunk.getPos().pack());
		});
		ServerLevelEvents.UNLOAD.register((server, level) -> PENDING.remove(level));
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			Set<Long> set = PENDING.get(level);
			if (set == null || set.isEmpty()) return;
			Iterator<Long> it = set.iterator();
			while (it.hasNext()) {
				long key = it.next();
				LevelChunk c = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
				if (c == null) continue; // まだ取れない時は次の tick に。外れたら CHUNK_UNLOAD で消す
				it.remove();
				write(level, c);
			}
		});
	}

	private static void write(ServerLevel level, LevelChunk chunk) {
		ChunkPos p = chunk.getPos();
		for (WallPlan.Sign s : WallPlan.get().signsIn(p.getMinBlockX() >> 4, p.getMinBlockZ() >> 4)) {
			BlockPos pos = new BlockPos(s.x(), s.y(), s.z());
			BlockState st = chunk.getBlockState(pos);
			if (!(st.getBlock() instanceof SignBlock)) continue;
			// waxed を「書いた」印にする
			if (!(chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.IMMEDIATE) instanceof SignBlockEntity sign) || sign.isWaxed()) continue;
			Component[] lines = {Component.literal(""), Component.literal(s.text()), Component.literal(""), Component.literal("")};
			SignText text = new SignText(lines, lines, DyeColor.WHITE, false);
			sign.setText(text, true);
			sign.setText(text, false);
			sign.setWaxed(true);
			sign.setChanged();
			level.sendBlockUpdated(pos, st, st, 3);
		}
	}
}
