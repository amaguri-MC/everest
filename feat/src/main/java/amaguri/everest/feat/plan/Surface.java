package amaguri.everest.feat.plan;

/** 地表の問い合わせ（実体は地形データ。テストでは合成）。 */
public interface Surface {
	int NONE = Integer.MIN_VALUE;

	/** その列の地表ブロックの y。データなしは {@link #NONE}。 */
	int surfaceY(int x, int z);

	/** 分類（0=岩 1=雪 2=氷河氷 3=モレーン 4=イエローバンド 255=なし）。 */
	int cls(int x, int z);

	default boolean inData(int x, int z) {
		return surfaceY(x, z) != NONE;
	}
}
