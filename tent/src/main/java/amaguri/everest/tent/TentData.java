package amaguri.everest.tent;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** 張られているテントの持ち主と位置（ディメンションごとに 1 つ保存）。 */
public final class TentData extends SavedData {
	/** pos は中心の柱の「床の高さ」（中の空間の 1 段目）。facing は入口の向き。 */
	public record Entry(UUID owner, BlockPos pos, Direction facing) {
		public static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("owner").forGetter(Entry::owner),
			BlockPos.CODEC.fieldOf("pos").forGetter(Entry::pos),
			Direction.CODEC.fieldOf("facing").forGetter(Entry::facing)
		).apply(i, Entry::new));
	}

	public static final Codec<TentData> CODEC = RecordCodecBuilder.create(i -> i.group(
		Entry.CODEC.listOf().fieldOf("tents").forGetter(d -> List.copyOf(d.tents))
	).apply(i, TentData::new));

	private static final Map<Identifier, SavedDataType<TentData>> TYPES = new ConcurrentHashMap<>();

	private final List<Entry> tents = new ArrayList<>();

	public TentData() {}

	public TentData(List<Entry> entries) {
		tents.addAll(entries);
	}

	/** ディメンション名を id に入れた保存の種類（同じ名前なら同じ物を返す）。 */
	public static SavedDataType<TentData> typeFor(Identifier dimension) {
		return TYPES.computeIfAbsent(dimension, d -> new SavedDataType<>(
			Identifier.fromNamespaceAndPath("everest", "tents_" + d.getNamespace() + "_" + d.getPath().replace('/', '_')),
			TentData::new, CODEC, DataFixTypes.LEVEL));
	}

	public static TentData get(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(typeFor(level.dimension().identifier()));
	}

	public List<Entry> all() {
		return List.copyOf(tents);
	}

	public Entry byOwner(UUID owner) {
		for (Entry e : tents) {
			if (e.owner().equals(owner)) {
				return e;
			}
		}
		return null;
	}

	public void add(Entry e) {
		tents.add(e);
		setDirty();
	}

	public void remove(Entry e) {
		if (tents.remove(e)) {
			setDirty();
		}
	}
}
