package amaguri.everest.feat.plan;

import java.util.ArrayList;
import java.util.List;

/** features.json の中身（JSON ライブラリに依存しない形）。 */
public final class FeatureData {
	public record Camp(String id, String label, int x, int y, int z, int elev) {}

	public record Sign(int x, int y, int z, List<String> lines) {}

	/** 固定ロープを張る地表の点列 {x, y(地表), z}。 */
	/** (x,z) の列の y0..y1 に置くはしご。facing は ladder の FACING（壁から離れる向き）。 */
	public record Ladder(int x, int z, int y0, int y1, String facing) {}

	public final List<Ladder> ladders = new ArrayList<>();
	public final List<int[]> rope = new ArrayList<>();
	/** BC からロープ始点までの踏み跡 {x, y(地表), z}。 */
	public final List<int[]> trail = new ArrayList<>();
	public final List<Camp> camps = new ArrayList<>();
	public final List<Sign> signs = new ArrayList<>();
	public int[] summit;
}
