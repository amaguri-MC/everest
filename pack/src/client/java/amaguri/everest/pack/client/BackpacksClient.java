package amaguri.everest.pack.client;

import amaguri.everest.pack.Backpacks;
import amaguri.everest.pack.Restrictions;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;

/** W12 client 側の入口: 背中のリュックの描画・リュック画面・持ち物制限（E キーと手の選択）。 */
public final class BackpacksClient {
	private BackpacksClient() {}

	@SuppressWarnings("unchecked")
	public static void init() {
		ModelLayerRegistry.registerModelLayer(PackModel.LAYER, PackModel::createLayer);
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (type == net.minecraft.world.entity.EntityTypes.PLAYER && renderer instanceof AvatarRenderer<?>) {
				RenderLayerParent<AvatarRenderState, PlayerModel> parent =
					(RenderLayerParent<AvatarRenderState, PlayerModel>) (RenderLayerParent<?, ?>) renderer;
				helper.register(new PackLayer(parent, new PackModel(context.bakeLayer(PackModel.LAYER))));
			}
		});
		MenuScreens.register(Backpacks.MENU, BackpackScreen::new);
		// ホイールはtickの間、数字キーはtickの中で選択を変えるので、前後の両方で右手に戻す
		ClientTickEvents.START_CLIENT_TICK.register(BackpacksClient::lockHand);
		ClientTickEvents.END_CLIENT_TICK.register(BackpacksClient::tick);
	}

	private static boolean restricted(Minecraft mc) {
		if (mc.player == null || mc.level == null || mc.gameMode == null) {
			return false;
		}
		GameType mode = mc.gameMode.getPlayerMode();
		boolean exempt = mode == GameType.CREATIVE || mode == GameType.SPECTATOR;
		return Restrictions.applies(Restrictions.isEverest(mc.level), exempt);
	}

	/** 選択スロットは右手（0）に固定。 */
	private static void lockHand(Minecraft mc) {
		if (restricted(mc) && mc.player.getInventory().getSelectedSlot() != Restrictions.RIGHT_HAND) {
			mc.player.getInventory().setSelectedSlot(Restrictions.RIGHT_HAND);
		}
	}

	/** 制限中は E キー（インベントリ画面）を開かせない。倒れて自分で手当てできるときの E は、自分のリュックを開く。 */
	private static void tick(Minecraft mc) {
		if (!restricted(mc)) {
			return;
		}
		lockHand(mc);
		if (mc.gui.screen() instanceof InventoryScreen) {
			mc.gui.setScreen(null);
			if (Backpacks.canSelfTreat(mc.player)) {
				mc.player.connection.sendCommand("everestpack open");
			}
		}
	}
}
