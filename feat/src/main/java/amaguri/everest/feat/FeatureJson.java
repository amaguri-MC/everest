package amaguri.everest.feat;

import amaguri.everest.feat.plan.FeatureData;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;

/** features.json（Gson の JsonObject）を {@link FeatureData} に読み替える。 */
public final class FeatureJson {
	private FeatureJson() {}

	public static FeatureData parse(JsonObject root) {
		FeatureData d = new FeatureData();
		readPoints(root, "rope", d.rope);
		readPoints(root, "trail", d.trail);
		if (root.has("ladders")) {
			for (JsonElement e : root.getAsJsonArray("ladders")) {
				JsonObject o = e.getAsJsonObject();
				d.ladders.add(new FeatureData.Ladder(
					o.get("x").getAsNumber().intValue(),
					o.get("z").getAsNumber().intValue(),
					o.get("y0").getAsNumber().intValue(),
					o.get("y1").getAsNumber().intValue(),
					o.get("facing").getAsString()));
			}
		}
		if (root.has("camps")) {
			for (JsonElement e : root.getAsJsonArray("camps")) {
				JsonObject o = e.getAsJsonObject();
				d.camps.add(new FeatureData.Camp(
					o.get("id").getAsString(),
					o.has("label") ? o.get("label").getAsString() : "",
					o.get("x").getAsNumber().intValue(),
					o.get("y").getAsNumber().intValue(),
					o.get("z").getAsNumber().intValue(),
					o.has("elev") ? o.get("elev").getAsNumber().intValue() : 0));
			}
		}
		if (root.has("signs")) {
			for (JsonElement e : root.getAsJsonArray("signs")) {
				JsonObject o = e.getAsJsonObject();
				List<String> lines = new ArrayList<>();
				for (JsonElement l : o.getAsJsonArray("lines")) {
					lines.add(l.getAsString());
				}
				d.signs.add(new FeatureData.Sign(
					o.get("x").getAsNumber().intValue(),
					o.get("y").getAsNumber().intValue(),
					o.get("z").getAsNumber().intValue(),
					lines));
			}
		}
		if (root.has("summit")) {
			JsonObject o = root.getAsJsonObject("summit");
			d.summit = new int[] {o.get("x").getAsNumber().intValue(), o.get("y").getAsNumber().intValue(), o.get("z").getAsNumber().intValue()};
		}
		return d;
	}

	private static void readPoints(JsonObject root, String key, List<int[]> out) {
		if (!root.has(key)) {
			return;
		}
		JsonArray arr = root.getAsJsonArray(key);
		for (JsonElement e : arr) {
			JsonArray p = e.getAsJsonArray();
			out.add(new int[] {p.get(0).getAsNumber().intValue(), p.get(1).getAsNumber().intValue(), p.get(2).getAsNumber().intValue()});
		}
	}
}
