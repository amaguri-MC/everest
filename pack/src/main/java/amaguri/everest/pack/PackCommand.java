package amaguri.everest.pack;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;

/**
 * /everest pack color [色名]（本人用・OP 不要）と /everest pack open（倒れた本人用）。色名の補完は英語 ID、表示は日本語。
 * 注意: /everest のルートに OP 要求が付いていると、ほかの人は使えない。要求は tp などの子ノードに付けること。
 * 念のため同じ内容を /everestpack color としても登録する。
 */
final class PackCommand {
	private PackCommand() {}

	static void init() {
		CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> {
			dispatcher.register(Commands.literal("everest").then(Commands.literal("pack").then(colorNode()).then(openNode())));
			dispatcher.register(Commands.literal("everestpack").then(colorNode()).then(openNode()));
		});
	}

	/** 倒れた本人が自分のリュックを開く（クライアントが E キーで送る）。条件はサーバーで確かめる。 */
	private static LiteralArgumentBuilder<CommandSourceStack> openNode() {
		return Commands.literal("open")
			.executes(c -> Backpacks.openOwn(c.getSource().getPlayerOrException()) ? 1 : 0);
	}

	private static LiteralArgumentBuilder<CommandSourceStack> colorNode() {
		return Commands.literal("color")
			.executes(PackCommand::show)
			.then(Commands.argument("color", StringArgumentType.word())
				.suggests((c, b) -> SharedSuggestionProvider.suggest(PackColors.names(), b))
				.executes(PackCommand::set));
	}

	private static int show(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer p = c.getSource().getPlayerOrException();
		DyeColor now = Backpacks.colorOf(p);
		c.getSource().sendSuccess(() -> Component.translatable("everest.pack.color.current",
			Component.translatable(PackColors.langKey(now))), false);
		return 1;
	}

	private static int set(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer p = c.getSource().getPlayerOrException();
		String name = StringArgumentType.getString(c, "color");
		DyeColor color = DyeColor.byName(name, null);
		if (color == null) {
			c.getSource().sendFailure(Component.translatable("everest.pack.color.unknown", name));
			return 0;
		}
		p.setAttached(Backpacks.COLOR, color);
		c.getSource().sendSuccess(() -> Component.translatable("everest.pack.color.set",
			Component.translatable(PackColors.langKey(color))), false);
		return 1;
	}
}
