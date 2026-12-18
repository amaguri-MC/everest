package amaguri.everest.feat;

import net.minecraft.util.StringRepresentable;

/** 固定ロープの 1 方向ぶんの状態。UP は、その方向の隣が 1 段高いので縦の短い部品を出す。 */
public enum RopeConn implements StringRepresentable {
	NONE("none"),
	FLAT("flat"),
	UP("up");

	private final String name;

	RopeConn(String name) {
		this.name = name;
	}

	@Override
	public String getSerializedName() {
		return name;
	}
}
