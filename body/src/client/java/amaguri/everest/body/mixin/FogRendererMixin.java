package amaguri.everest.body.mixin;

import amaguri.everest.body.client.BlizzardClient;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 吹雪中は霧を濃くして視界を 24 ブロック前後にする（@Inject のみ）。 */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
	@Inject(method = "setupFog", at = @At("RETURN"))
	private void everest$blizzardFog(Camera camera, int renderDistance, DeltaTracker deltaTracker, float partial,
		ClientLevel level, CallbackInfoReturnable<FogData> cir) {
		FogData d = cir.getReturnValue();
		float s = BlizzardClient.smoothIntensity(partial);
		if (d == null || s <= 0.001f) {
			return;
		}
		d.environmentalStart = BlizzardClient.applyFogStart(d.environmentalStart, s);
		d.environmentalEnd = BlizzardClient.applyFogEnd(d.environmentalEnd, s);
		d.renderDistanceEnd = BlizzardClient.applyFogEnd(d.renderDistanceEnd, s);
		d.skyEnd = BlizzardClient.applyFogEnd(d.skyEnd, s * 0.8f);
		d.cloudEnd = BlizzardClient.applyFogEnd(d.cloudEnd, s * 0.8f);
		d.color.set(
			d.color.x + (0.80f - d.color.x) * s,
			d.color.y + (0.85f - d.color.y) * s,
			d.color.z + (0.91f - d.color.z) * s,
			d.color.w);
	}
}
