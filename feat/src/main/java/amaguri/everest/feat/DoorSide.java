package amaguri.everest.feat;

import net.minecraft.util.StringRepresentable;

/** テントの入口がある端面の向き。 */
public enum DoorSide implements StringRepresentable {
	NONE("none"),
	NORTH("north"),
	EAST("east"),
	SOUTH("south"),
	WEST("west");

	private final String name;

	DoorSide(String name) {
		this.name = name;
	}

	@Override
	public String getSerializedName() {
		return name;
	}
}
