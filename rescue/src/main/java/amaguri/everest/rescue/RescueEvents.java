package amaguri.everest.rescue;

import amaguri.everest.body.GasBurnerBlock;
import amaguri.everest.pack.BackpackBlock;
import amaguri.everest.tent.TentPartBlock;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;

/**
 * 右クリック・攻撃の扱い。ほかの担当（スープ・テント・リュック）より先に見るため、専用の phase に登録する。
 */
final class RescueEvents {
	private RescueEvents() {}

	private static final Identifier FIRST = Identifier.fromNamespaceAndPath("everest", "rescue_first");

	private static <T> void first(Event<T> event, T listener) {
		event.addPhaseOrdering(FIRST, Event.DEFAULT_PHASE);
		event.register(FIRST, listener);
	}

	static void init() {
		first(UseItemCallback.EVENT, (player, level, hand) -> {
			if (!Rescue.isDowned(player)) {
				return InteractionResult.PASS;
			}
			return Rescue.holdsKit(player) ? selfTreat(player) : InteractionResult.FAIL;
		});
		first(UseBlockCallback.EVENT, (player, level, hand, hit) -> {
			if (!Rescue.isDowned(player)) {
				return InteractionResult.PASS;
			}
			if (Rescue.holdsKit(player)) {
				return selfTreat(player);
			}
			// ソロ・全滅のときは自分のザックを開く操作だけ通す（下ろしたリュック、または しゃがみ＋空き手）
			Block block = level.getBlockState(hit.getBlockPos()).getBlock();
			boolean packGesture = block instanceof BackpackBlock
				|| (player.isShiftKeyDown() && player.getMainHandItem().isEmpty()
					&& !(block instanceof GasBurnerBlock) && !(block instanceof TentPartBlock));
			if (packGesture && (!(player instanceof ServerPlayer sp) || Rescue.canOpenOwnPack(sp))) {
				return InteractionResult.PASS;
			}
			return InteractionResult.FAIL;
		});
		first(UseEntityCallback.EVENT, (player, level, hand, entity, hit) -> {
			if (Rescue.isDowned(player)) {
				return Rescue.holdsKit(player) ? selfTreat(player) : InteractionResult.FAIL;
			}
			if (player.isSpectator() || !(entity instanceof Player target) || !Rescue.isDowned(target)
					|| !Rescue.holdsKit(player)) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer rescuer && target instanceof ServerPlayer tp) {
				Rescue.startTreatment(rescuer, tp, Rescue.census(rescuer.level().getServer()));
			}
			return InteractionResult.SUCCESS;
		});
		first(AttackBlockCallback.EVENT, (player, level, hand, pos, direction) ->
			Rescue.isDowned(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		first(AttackEntityCallback.EVENT, (player, level, hand, entity, hit) ->
			Rescue.isDowned(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, be) -> !Rescue.isDowned(player));
	}

	/** クライアントはサーバーへ送るだけ。可否はサーバーが決める。 */
	private static InteractionResult selfTreat(Player player) {
		if (player instanceof ServerPlayer sp
				&& !Rescue.startTreatment(sp, sp, Rescue.census(sp.level().getServer()))) {
			Rescue.actionbar(sp, Component.translatable("everest.rescue.wait"));
		}
		return InteractionResult.SUCCESS;
	}
}
