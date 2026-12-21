package amaguri.everest.pack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;

/** リュックの 16 色（マイクラの染料と同じ）。初回参加時の自動割り当てと名前の一覧。 */
public final class PackColors {
	private PackColors() {}

	/** コマンド補完に出す英語 ID（DyeColor の名前）。 */
	public static List<String> names() {
		List<String> r = new ArrayList<>();
		for (DyeColor c : DyeColor.values()) {
			r.add(c.getSerializedName());
		}
		return r;
	}

	/** lang キー（日本語名）。 */
	public static String langKey(DyeColor c) {
		return "everest.pack.color." + c.getSerializedName();
	}

	/**
	 * 使われている色（used）と被らない色を選ぶ。全部使われていたら、使われている数がいちばん少ない色。
	 * 同じ条件なら、プレイヤーの UUID から決めた位置から順に探す（人によって違う色になる）。
	 */
	public static DyeColor pick(Collection<DyeColor> used, UUID who) {
		Map<DyeColor, Integer> count = new EnumMap<>(DyeColor.class);
		for (DyeColor c : DyeColor.values()) {
			count.put(c, 0);
		}
		for (DyeColor c : used) {
			count.merge(c, 1, Integer::sum);
		}
		DyeColor[] all = DyeColor.values();
		int start = Math.floorMod(who.hashCode(), all.length);
		DyeColor best = null;
		int bestCount = Integer.MAX_VALUE;
		for (int i = 0; i < all.length; i++) {
			DyeColor c = all[(start + i) % all.length];
			int n = count.get(c);
			if (n < bestCount) {
				best = c;
				bestCount = n;
			}
		}
		return best;
	}

	/** いまサーバーにいる他の人の色と被らない色を選ぶ。 */
	public static DyeColor assignFor(ServerPlayer player) {
		List<DyeColor> used = new ArrayList<>();
		for (ServerPlayer other : player.level().getServer().getPlayerList().getPlayers()) {
			if (other != player && other.hasAttached(Backpacks.COLOR)) {
				used.add(other.getAttachedOrElse(Backpacks.COLOR, DyeColor.RED));
			}
		}
		return pick(used, player.getUUID());
	}
}
