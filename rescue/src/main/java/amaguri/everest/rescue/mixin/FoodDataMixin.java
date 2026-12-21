package amaguri.everest.rescue.mixin;

import amaguri.everest.rescue.Rescue;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** エベレストでは満腹度の処理（自然回復・空腹ダメージ・減り）を止める。 */
@Mixin(FoodData.class)
public abstract class FoodDataMixin {
	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void everest$noHunger(ServerPlayer player, CallbackInfo ci) {
		if (Rescue.isEverestPlayer(player)) {
			ci.cancel();
		}
	}
}
