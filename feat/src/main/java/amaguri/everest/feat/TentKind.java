package amaguri.everest.feat;

import net.minecraft.util.StringRepresentable;

/** テントの部品。SLOPE=屋根の片側（facing 側が高い）、RIDGE=3 張り幅の真ん中。 */
public enum TentKind implements StringRepresentable {
	SLOPE("slope"),
	RIDGE("ridge");

	private final String name;

	TentKind(String name) {
		this.name = name;
	}

	@Override
	public String getSerializedName() {
		return name;
	}
}
