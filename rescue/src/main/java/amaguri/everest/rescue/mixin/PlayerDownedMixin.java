package amaguri.everest.rescue.mixin;

import amaguri.everest.rescue.Rescue;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 倒れている間は這う姿勢で、移動もジャンプもできない（サーバー・クライアント共通）。 */
@Mixin(Player.class)
public abstract class PlayerDownedMixin {
	@Inject(method = "updatePlayerPose", at = @At("HEAD"), cancellable = true)
	private void everest$downedPose(CallbackInfo ci) {
		Player self = (Player) (Object) this;
		if (Rescue.isDowned(self)) {
			self.setPose(Pose.SWIMMING);
			ci.cancel();
		}
	}

	@Inject(method = "isImmobile", at = @At("HEAD"), cancellable = true)
	private void everest$downedImmobile(CallbackInfoReturnable<Boolean> cir) {
		if (Rescue.isDowned((Player) (Object) this)) {
			cir.setReturnValue(true);
		}
	}
}
