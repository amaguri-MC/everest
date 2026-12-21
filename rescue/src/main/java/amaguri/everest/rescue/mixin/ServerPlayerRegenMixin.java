package amaguri.everest.rescue.mixin;

import amaguri.everest.rescue.Rescue;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** ピースフルの自然回復も止める。 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerRegenMixin {
	@Inject(method = "tickRegeneration", at = @At("HEAD"), cancellable = true)
	private void everest$noPeacefulRegen(CallbackInfo ci) {
		if (Rescue.isEverestPlayer((ServerPlayer) (Object) this)) {
			ci.cancel();
		}
	}
}
