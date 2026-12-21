package amaguri.everest.body;

import amaguri.everest.tent.Tents;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.dimension.DimensionType;

/**
 * 体温（W10）。0〜100 の小数。ふつうの値は data attachment {@link #TEMP}（永続・自分のクライアントへ同期）。
 * クライアントからは {@code BodyTemp.get(player)}（Player 型で受けるので LocalPlayer でもよい）で読める。
 * 死なない・ダメージなし。0 でも移動が遅くなるだけ。
 */
public final class BodyTemp {
	public static final Identifier ID = Identifier.fromNamespaceAndPath("everest", "body_temp");
	public static final Identifier WARM_ID = Identifier.fromNamespaceAndPath("everest", "body_warm");
	private static final Identifier SLOW_MOD = Identifier.fromNamespaceAndPath("everest", "body_temp_slow");
	private static final Identifier JUMP_MOD = Identifier.fromNamespaceAndPath("everest", "body_temp_jump");

	private static final ResourceKey<DimensionType> EVEREST_TYPE =
		ResourceKey.create(Registries.DIMENSION_TYPE, Identifier.fromNamespaceAndPath("everest", "everest"));

	/** 体温 0〜100。初回 100。 */
	public static final AttachmentType<Double> TEMP = AttachmentRegistry.create(ID, b -> b
		.initializer(() -> BodyModel.MAX)
		.persistent(Codec.DOUBLE)
		.copyOnDeath()
		.syncWith(ByteBufCodecs.DOUBLE, AttachmentSyncPredicate.targetOnly()));

	/** スープのあとの「ぽかぽか」の残り tick（この間は冷えない）。 */
	public static final AttachmentType<Integer> WARM = AttachmentRegistry.create(WARM_ID, b -> b
		.initializer(() -> 0)
		.persistent(Codec.INT)
		.copyOnDeath()
		.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	/** 体温を 10 tick ごとにまとめて進める（同期の回数を減らす）。 */
	private static final int STEP = 10;

	private BodyTemp() {}

	public static void init() {
		ModBody.init();
		PayloadTypeRegistry.clientboundPlay().register(BlizzardPayload.TYPE, BlizzardPayload.CODEC);
		Soup.init();

		ServerTickEvents.END_SERVER_TICK.register(server -> {
			Blizzard.tick(server);
			boolean step = server.getTickCount() % STEP == 0;
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				Soup.tick(p);
				if (step) {
					tickPlayer(p, STEP);
				}
			}
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> Blizzard.sendTo(handler.getPlayer()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> Soup.cancel(handler.getPlayer(), false));
		ServerLifecycleEvents.SERVER_STARTING.register(server -> {
			Blizzard.reset();
			Soup.reset();
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			Blizzard.reset();
			Soup.reset();
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) ->
			dispatcher.register(Commands.literal("everest")
				.then(Commands.literal("temp").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
					.then(Commands.argument("value", DoubleArgumentType.doubleArg(0.0, 100.0))
						.executes(c -> {
							ServerPlayer p = c.getSource().getPlayerOrException();
							double v = DoubleArgumentType.getDouble(c, "value");
							set(p, v);
							c.getSource().sendSuccess(() -> Component.translatable("everest.command.temp.set", String.format("%.1f", v)), true);
							return 1;
						})))
				.then(Commands.literal("blizzard").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
					.then(Commands.literal("start")
						.executes(c -> {
							Blizzard.start(c.getSource().getServer(), 0);
							c.getSource().sendSuccess(() -> Component.translatable("everest.command.blizzard.start"), true);
							return 1;
						})
						.then(Commands.argument("seconds", IntegerArgumentType.integer(1, 3600))
							.executes(c -> {
								Blizzard.start(c.getSource().getServer(), IntegerArgumentType.getInteger(c, "seconds"));
								c.getSource().sendSuccess(() -> Component.translatable("everest.command.blizzard.start"), true);
								return 1;
							})))
					.then(Commands.literal("stop")
						.executes(c -> {
							Blizzard.stop(c.getSource().getServer());
							c.getSource().sendSuccess(() -> Component.translatable("everest.command.blizzard.stop"), true);
							return 1;
						})))));
	}

	// ---- 公開 API ----

	/** 体温 0〜100。クライアント（LocalPlayer）からも同じ呼び方で読める。 */
	public static double get(Player player) {
		return player.getAttachedOrElse(TEMP, BodyModel.MAX);
	}

	public static void set(ServerPlayer player, double value) {
		double v = BodyModel.clamp(value);
		if (get(player) != v) {
			player.setAttached(TEMP, v);
		}
		applyModifiers(player);
	}

	/** いま吹雪の中か（エベレスト型の次元だけ）。 */
	public static boolean isBlizzard(ServerLevel level) {
		return Blizzard.active() && isEverestLevel(level);
	}

	// ---- 内部 ----

	public static boolean isEverestLevel(ServerLevel level) {
		return level.dimensionTypeRegistration().is(EVEREST_TYPE);
	}

	/** 冷える対象か（エベレスト型の次元・サバイバル/アドベンチャー・生きている）。 */
	public static boolean isActive(ServerPlayer p) {
		return p.isAlive() && !p.isCreative() && !p.isSpectator() && isEverestLevel(p.level());
	}

	public static int warmTicks(Player p) {
		return p.getAttachedOrElse(WARM, 0);
	}

	/** アクションバーに文字を出す（接続のないテスト用プレイヤーには出さない）。 */
	static void actionbar(ServerPlayer p, String key) {
		if (p.connection != null) {
			p.sendSystemMessage(Component.translatable(key), true);
		}
	}

	/** 実際の tick 処理: いまの標高・吹雪・テントの中かを調べて進める。 */
	public static void tickPlayer(ServerPlayer p, int ticks) {
		if (!isActive(p)) {
			clearModifiers(p);
			return;
		}
		step(p, ticks, BodyModel.elevationOfY(p.getY()), isBlizzard(p.level()), Tents.isSheltered(p));
	}

	/** 条件を指定して時間を進める（gametest からも使う）。 */
	public static void step(ServerPlayer p, int ticks, int elevation, boolean blizzard, boolean sheltered) {
		BodyModel.Result r = BodyModel.step(get(p), warmTicks(p), ticks, elevation, blizzard, sheltered);
		if (get(p) != r.temp()) {
			p.setAttached(TEMP, r.temp());
		}
		if (warmTicks(p) != r.warmTicks()) {
			p.setAttached(WARM, r.warmTicks());
		}
		applyModifiers(p);
	}

	/** スープを飲んだ: 屋外は体温 +30・体力 +6、テントの中はどちらも満タン。60 秒は冷えない。 */
	public static void drinkSoup(ServerPlayer p) {
		drinkSoup(p, Tents.isSheltered(p));
	}

	public static void drinkSoup(ServerPlayer p, boolean sheltered) {
		p.setHealth(BodyModel.soupHealth(p.getHealth(), p.getMaxHealth(), sheltered));
		BodyModel.Result r = BodyModel.drink(get(p), sheltered);
		p.setAttached(TEMP, r.temp());
		p.setAttached(WARM, r.warmTicks());
		applyModifiers(p);
	}

	/** 体温に応じた移動速度・ジャンプの減り（属性 modifier。効果アイコンは出ない）。 */
	public static void applyModifiers(ServerPlayer p) {
		double t = get(p);
		setModifier(p.getAttribute(Attributes.MOVEMENT_SPEED), SLOW_MOD, BodyModel.slowFraction(t));
		setModifier(p.getAttribute(Attributes.JUMP_STRENGTH), JUMP_MOD, BodyModel.jumpSlowFraction(t));
	}

	static void clearModifiers(ServerPlayer p) {
		setModifier(p.getAttribute(Attributes.MOVEMENT_SPEED), SLOW_MOD, 0.0);
		setModifier(p.getAttribute(Attributes.JUMP_STRENGTH), JUMP_MOD, 0.0);
	}

	private static void setModifier(AttributeInstance inst, Identifier id, double slow) {
		if (inst == null) {
			return;
		}
		AttributeModifier cur = inst.getModifier(id);
		if (slow <= 0.0) {
			if (cur != null) {
				inst.removeModifier(id);
			}
			return;
		}
		if (cur != null && Math.abs(cur.amount() + slow) < 1e-9) {
			return;
		}
		inst.addOrUpdateTransientModifier(new AttributeModifier(id, -slow, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
	}
}
