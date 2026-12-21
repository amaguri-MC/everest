package amaguri.everest.pack;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;

/** リュックまわりのイベントのつなぎ（右クリック・参加・tick・破壊禁止）。ロジック本体は Backpacks / Restrictions。 */
final class PackEvents {
	private PackEvents() {}

	static void init() {
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			ServerPlayer p = handler.getPlayer();
			if (!p.hasAttached(Backpacks.CONTENTS)) {
				Backpacks.giveStarterKit(p);
			}
		});
		ServerTickEvents.START_SERVER_TICK.register(server -> {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				Restrictions.tick(p);
			}
		});
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, be) ->
			!(state.getBlock() instanceof BackpackBlock));
		UseBlockCallback.EVENT.register(PackEvents::onUseBlock);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !(entity instanceof Player target)
					|| !Backpacks.canOpenWorn(player, target)) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer viewer && target instanceof ServerPlayer tp) {
				Backpacks.openWorn(viewer, tp);
			}
			return InteractionResult.SUCCESS;
		});
	}

	private static InteractionResult onUseBlock(Player player, net.minecraft.world.level.Level level,
			InteractionHand hand, net.minecraft.world.phys.BlockHitResult hit) {
		if (hand != InteractionHand.MAIN_HAND || player.isSpectator()) {
			return InteractionResult.PASS;
		}
		BlockPos pos = hit.getBlockPos();
		// 下ろしてあるリュック: 右クリックで開く（誰でも）、しゃがみ右クリックで背負い直す（下ろした本人のみ）
		if (level.getBlockState(pos).getBlock() instanceof BackpackBlock) {
			if (!(player instanceof ServerPlayer sp)) {
				return InteractionResult.SUCCESS;
			}
			if (player.isShiftKeyDown()) {
				if (Backpacks.isWorn(sp)) {
					sp.sendOverlayMessage(Component.translatable("everest.pack.msg.already_worn"));
				} else if (!Backpacks.isOwner(sp, pos)) {
					sp.sendOverlayMessage(Component.translatable("everest.pack.msg.not_yours"));
				} else {
					Backpacks.pickUp(sp, pos);
					sp.sendOverlayMessage(Component.translatable("everest.pack.msg.picked_up"));
				}
			} else {
				Backpacks.openPlaced(sp, pos);
			}
			return InteractionResult.SUCCESS;
		}
		// しゃがみ＋空き手で（ブロックに）右クリック: 自分のリュックを足元に下ろす
		if (player.isShiftKeyDown() && player.getMainHandItem().isEmpty() && Backpacks.isWorn(player)) {
			if (player instanceof ServerPlayer sp) {
				BlockPos place = Backpacks.choosePlacePos(sp);
				if (place != null && Backpacks.putDown(sp, place, sp.getDirection().getOpposite())) {
					sp.sendOverlayMessage(Component.translatable("everest.pack.msg.put_down"));
				} else {
					sp.sendOverlayMessage(Component.translatable("everest.pack.msg.no_space"));
				}
			}
			return InteractionResult.SUCCESS;
		}
		return InteractionResult.PASS;
	}
}
