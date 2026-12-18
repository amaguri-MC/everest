package amaguri.everest.feat.plan;

/**
 * 置くブロックの記述。id は "namespace:path"、props は "name=value,name=value"（名前順・空なら ""）。
 * MC の型に依存しないので、配置計画だけを単体で検査できる。
 */
public record BlockSpec(String id, String props) {
	public static BlockSpec of(String id, String... kv) {
		if (kv.length == 0) {
			return new BlockSpec(id, "");
		}
		if (kv.length % 2 != 0) {
			throw new IllegalArgumentException("kv は名前と値の組");
		}
		String[] items = new String[kv.length / 2];
		for (int i = 0; i < items.length; i++) {
			items[i] = kv[2 * i] + "=" + kv[2 * i + 1];
		}
		java.util.Arrays.sort(items);
		return new BlockSpec(id, String.join(",", items));
	}

	public boolean is(String blockId) {
		return id.equals(blockId);
	}

	@Override
	public String toString() {
		return props.isEmpty() ? id : id + "[" + props + "]";
	}
}
