package amaguri.greatwall.far.mixin;

import amaguri.greatwall.far.FarTerrain;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 長城の世界で遠景を描いている間は、描画距離の端の霧を消す（近くの地形と遠景の間が空色に抜けるため）。水中などの霧はそのまま。 */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
	@Inject(method = "setupFog", at = @At("RETURN"))
	private void greatwall$noEdgeFog(Camera camera, int renderDistance, DeltaTracker deltaTracker, float partial,
			ClientLevel level, CallbackInfoReturnable<FogData> cir) {
		FogData d = cir.getReturnValue();
		if (d == null || !FarTerrain.active(level)) return;
		d.renderDistanceStart = 1.0e6f;
		d.renderDistanceEnd = 1.1e6f;
	}
}
