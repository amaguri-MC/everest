package amaguri.everest.feat;

import net.minecraft.util.StringRepresentable;

/** 祈祷旗の 5 色。 */
public enum FlagColor implements StringRepresentable {
	BLUE("blue"),
	WHITE("white"),
	RED("red"),
	GREEN("green"),
	YELLOW("yellow");

	private final String name;

	FlagColor(String name) {
		this.name = name;
	}

	@Override
	public String getSerializedName() {
		return name;
	}
}
