package amaguri.everest.feat;

import amaguri.everest.feat.plan.FeatureData;
import amaguri.everest.feat.plan.FeaturePlan;
import amaguri.everest.feat.plan.Placed;
import amaguri.everest.feat.plan.BlockSpec;
import amaguri.everest.feat.plan.SignPlan;
import amaguri.everest.feat.plan.Surface;
import amaguri.everest.gen.EverestData;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * 固定ロープ・アンカー・テント・祈祷旗・踏み跡・ケルン・看板の入口。
 * 配置は {@link FeaturePlan}（地形データと features だけで決まる）に従い、チャンクごとに自分の範囲だけ置く。
 */
public final class EverestFeatures {
	private static final Identifier EVEREST_DIMENSION = Identifier.fromNamespaceAndPath("everest", "everest");
	private static final Map<BlockSpec, BlockState> STATES = new ConcurrentHashMap<>();
	private static final Object PLAN_LOCK = new Object();
	private static volatile FeaturePlan defaultPlan;

	private EverestFeatures() {}

	public static void init() {
		ModBlocks.init();
		// 読み込み中のチャンクに書くとレベルからチャンクを待って止まるので、次の tick 以降、読み込み済みになってから書く
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, newlyGenerated) -> PENDING_SIGNS
				.computeIfAbsent(level, k -> java.util.concurrent.ConcurrentHashMap.newKeySet()).add(chunk.getPos().pack()));
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_LEVEL_TICK.register(level -> {
			java.util.Set<Long> set = PENDING_SIGNS.get(level);
			if (set == null || set.isEmpty()) return;
			java.util.Iterator<Long> it = set.iterator();
			int budget = 16;
			while (it.hasNext() && budget-- > 0) {
				long key = it.next();
				it.remove();
				LevelChunk c = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
				if (c != null) finishSigns(level, c);
			}
		});
	}

	/** ChunkGenerator が地形を埋めたあとに呼ぶ。このチャンクの範囲だけに書く。 */
	public static void placeInChunk(ChunkAccess chunk) {
		placeInChunk(chunk, defaultPlan());
	}

	/** 計画を指定して置く（テスト用）。同じ計画なら何度呼んでも結果は同じ。 */
	public static void placeInChunk(ChunkAccess chunk, FeaturePlan plan) {
		ChunkPos cp = chunk.getPos();
		int cx = cp.getMinBlockX() >> 4;
		int cz = cp.getMinBlockZ() >> 4;
		int minY = chunk.getMinY();
		int maxY = minY + chunk.getHeight() - 1;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (Placed p : plan.blocksIn(cx, cz)) {
			if (p.y() < minY || p.y() > maxY || (p.x() >> 4) != cx || (p.z() >> 4) != cz) {
				continue;
			}
			chunk.setBlockState(pos.set(p.x(), p.y(), p.z()), toState(p.spec()), Block.UPDATE_NONE);
		}
	}

	/** 実データ（W2 の EverestData）から作った計画。最初に使うときに 1 度だけ作る。 */
	public static FeaturePlan defaultPlan() {
		FeaturePlan plan = defaultPlan;
		if (plan == null) {
			synchronized (PLAN_LOCK) {
				plan = defaultPlan;
				if (plan == null) {
					EverestData data = EverestData.get();
					plan = planFrom(FeatureJson.parse(data.features()), new Surface() {
						@Override
						public int surfaceY(int x, int z) {
							return data.surfaceY(x, z);
						}

						@Override
						public int cls(int x, int z) {
							return data.cls(x, z);
						}
					});
					defaultPlan = plan;
				}
			}
		}
		return plan;
	}

	public static FeaturePlan planFrom(FeatureData data, Surface surface) {
		return FeaturePlan.build(data, surface);
	}

	/** BlockSpec（"id" と "name=value,..."）を BlockState にする。 */
	public static BlockState toState(BlockSpec spec) {
		return STATES.computeIfAbsent(spec, EverestFeatures::buildState);
	}

	private static BlockState buildState(BlockSpec spec) {
		Block block = BuiltInRegistries.BLOCK.getValue(Identifier.parse(spec.id()));
		BlockState state = block.defaultBlockState();
		if (!spec.props().isEmpty()) {
			for (String kv : spec.props().split(",")) {
				int eq = kv.indexOf('=');
				Property<?> prop = block.getStateDefinition().getProperty(kv.substring(0, eq));
				if (prop == null) {
					throw new IllegalStateException("プロパティが無い: " + spec);
				}
				state = withValue(state, prop, kv.substring(eq + 1), spec);
			}
		}
		return state;
	}

	private static <T extends Comparable<T>> BlockState withValue(BlockState state, Property<T> prop, String value, BlockSpec spec) {
		T v = prop.getValue(value).orElseThrow(() -> new IllegalStateException("値が不正: " + spec));
		return state.setValue(prop, v);
	}

	/**
	 * チャンク読み込み時に看板へ文字を書く。看板は置いた時点ではブロックだけで、文字（ブロックエンティティ）は
	 * ここで入れる。書き終えたら waxed にして、それを「済み」の記録にする（二重に書かない・手で消されない）。
	 */
	private static final Map<ServerLevel, java.util.Set<Long>> PENDING_SIGNS = new ConcurrentHashMap<>();

	private static void finishSigns(ServerLevel level, LevelChunk chunk) {
		if (!(level.getChunkSource().getGenerator() instanceof amaguri.everest.gen.EverestChunkGenerator)) {
			return;
		}
		ChunkPos cp = chunk.getPos();
		List<SignPlan> signs = defaultPlan().signsIn(cp.getMinBlockX() >> 4, cp.getMinBlockZ() >> 4);
		for (SignPlan sp : signs) {
			BlockPos pos = new BlockPos(sp.x(), sp.y(), sp.z());
			if (!(chunk.getBlockState(pos).getBlock() instanceof SignBlock)) {
				continue;
			}
			BlockEntity be = chunk.getBlockEntity(pos, net.minecraft.world.level.chunk.LevelChunk.EntityCreationType.IMMEDIATE);
			if (be instanceof SignBlockEntity sign && !sign.isWaxed()) {
				Component[] lines = new Component[4];
				for (int i = 0; i < 4; i++) {
					lines[i] = Component.literal(i < sp.lines().size() ? sp.lines().get(i) : "");
				}
				SignText text = new SignText(lines, lines, DyeColor.BLACK, false);
				sign.setText(text, true);
				sign.setText(text, false);
				sign.setWaxed(true);
				sign.setChanged();
				BlockState st = chunk.getBlockState(pos);
				level.sendBlockUpdated(pos, st, st, 3);
			}
		}
	}
}
