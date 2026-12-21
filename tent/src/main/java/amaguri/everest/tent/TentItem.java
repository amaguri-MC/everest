package amaguri.everest.tent;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

/** アイテム everest:tent。地面（上向きの面）を右クリックで一瞬で設営する。 */
public class TentItem extends Item {
	public TentItem(Item.Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		if (!(context.getLevel() instanceof ServerLevel level) || !(context.getPlayer() instanceof ServerPlayer player)) {
			return InteractionResult.SUCCESS;
		}
		if (context.getClickedFace() != Direction.UP) {
			player.sendOverlayMessage(Tents.message(Tents.PitchResult.BAD_FACE));
			return InteractionResult.FAIL;
		}
		// 入口は、設営する人がいる側に向ける
		Direction door = player.getDirection().getOpposite();
		Tents.PitchResult r = Tents.pitch(level, player.getUUID(), context.getClickedPos(), door);
		if (r != Tents.PitchResult.OK) {
			player.sendOverlayMessage(Tents.message(r));
			return InteractionResult.FAIL;
		}
		if (!player.isCreative()) {
			context.getItemInHand().shrink(1);
		}
		return InteractionResult.SUCCESS_SERVER;
	}
}
