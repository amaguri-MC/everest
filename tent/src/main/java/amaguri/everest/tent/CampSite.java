package amaguri.everest.tent;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** テントを張れるキャンプ地（中心と半径）。 */
public record CampSite(String id, int x, int z, int radius) {
	/** キャンプごとの半径（m）。 */
	private static final Map<String, Integer> RADIUS = Map.of(
		"bc", 120, "c1", 80, "c2", 100, "c3", 40, "southcol", 80);

	public static int radiusOf(String id) {
		return RADIUS.getOrDefault(id, 0);
	}

	/** x, z がキャンプの範囲内か（水平距離）。 */
	public boolean contains(int px, int pz) {
		long dx = (long) px - x;
		long dz = (long) pz - z;
		return dx * dx + dz * dz <= (long) radius * radius;
	}

	/** features.json の "camps" から読む。半径の無い id は含めない。 */
	public static List<CampSite> fromFeatures(JsonObject features) {
		List<CampSite> out = new ArrayList<>();
		if (features == null || !features.has("camps")) {
			return out;
		}
		for (JsonElement e : features.getAsJsonArray("camps")) {
			JsonObject o = e.getAsJsonObject();
			String id = o.get("id").getAsString();
			int r = radiusOf(id);
			if (r > 0) {
				out.add(new CampSite(id, o.get("x").getAsNumber().intValue(), o.get("z").getAsNumber().intValue(), r));
			}
		}
		return out;
	}
}
