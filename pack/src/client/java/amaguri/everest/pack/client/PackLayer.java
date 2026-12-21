package amaguri.everest.pack.client;

import amaguri.everest.pack.Backpacks;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.player.Player;

/** プレイヤーの背中にリュックを描く描画レイヤー。背負っているか・色は attachment（全員に同期）から読む。 */
public final class PackLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	private final PackModel model;

	public PackLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent, PackModel model) {
		super(parent);
		this.model = model;
	}

	@Override
	public void submit(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		if (state.isInvisible || state.isSpectator) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || !(mc.level.getEntity(state.id) instanceof Player player) || !Backpacks.isWorn(player)) {
			return;
		}
		pose.pushPose();
		getParentModel().body.translateAndRotate(pose);
		collector.submitModel(model, state, pose, PackModel.texture(Backpacks.colorOf(player)),
			light, OverlayTexture.NO_OVERLAY, state.outlineColor, null);
		pose.popPose();
	}
}
