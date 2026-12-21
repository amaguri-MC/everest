package amaguri.everest.rescue;

/** W16 の入口（Everest.onInitialize から）。 */
public final class RescueInit {
	private RescueInit() {}

	public static void init() {
		ModRescue.init();
		Rescue.init();
		RescueEvents.init();
	}
}
