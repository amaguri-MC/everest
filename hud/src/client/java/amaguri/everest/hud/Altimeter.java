package amaguri.everest.hud;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import com.mojang.brigadier.context.CommandContext;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.DeltaTracker;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** 高度計（client）。エベレスト次元でだけ、左上に標高を小さく出す。道案内は出さない。 */
public final class Altimeter {
	private static final Identifier ELEMENT_ID = Identifier.fromNamespaceAndPath("everest", "altimeter");
	private static final ResourceKey<net.minecraft.world.level.dimension.DimensionType> EVEREST_TYPE =
			ResourceKey.create(Registries.DIMENSION_TYPE, Identifier.fromNamespaceAndPath("everest", "everest"));
	private static final int Y_OFFSET = 6820;
	private static final int X = 6;
	private static final int Y = 6;
	private static final int TEXT_COLOR = 0xFFE6E6E6;
	private static final int RULE_COLOR = 0x66FFFFFF;
	private static final Path CONFIG = Path.of("config", "everest.json");

	private static volatile boolean enabled = true;

	private Altimeter() {}

	public static void init() {
		enabled = readEnabled();
		HudElementRegistry.addLast(ELEMENT_ID, new Element());
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
				dispatcher.register(ClientCommands.literal("altimeter")
						.then(ClientCommands.literal("on").executes(ctx -> set(ctx, true)))
						.then(ClientCommands.literal("off").executes(ctx -> set(ctx, false)))));
	}

	private static int set(CommandContext<FabricClientCommandSource> ctx, boolean on) {
		enabled = on;
		writeEnabled(on);
		ctx.getSource().sendFeedback(Component.translatable(on
				? "everest.command.altimeter.on"
				: "everest.command.altimeter.off"));
		return 1;
	}

	private static boolean readEnabled() {
		try {
			if (!Files.exists(CONFIG)) return true;
			String s = Files.readString(CONFIG);
			return !s.replaceAll("\\s", "").contains("\"altimeter\":false");
		} catch (Exception e) {
			return true;
		}
	}

	private static void writeEnabled(boolean on) {
		try {
			Files.createDirectories(CONFIG.getParent());
			Files.writeString(CONFIG, "{\n  \"altimeter\": " + on + "\n}\n");
		} catch (Exception ignored) {
			// 保存できなくても表示の切り替えは効く
		}
	}

	private static final class Element implements HudElement {
		@Override
		public void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker delta) {
			if (!enabled) return;
			Minecraft mc = Minecraft.getInstance();
			if (mc.level == null || mc.player == null || mc.font == null) return;
			if (!mc.level.dimensionTypeRegistration().is(EVEREST_TYPE)) return; // プリセットでは地上界がエベレスト型になる

			int elevation = (int) Math.floor(mc.player.getY()) + Y_OFFSET;
			String text = String.format(Locale.ROOT, "%,d", elevation);
			Component line = Component.translatable("everest.hud.altimeter", text);
			int width = mc.font.width(line.getString());
			graphics.text(mc.font, line, X, Y, TEXT_COLOR);
			graphics.fill(X, Y + mc.font.lineHeight, X + width, Y + mc.font.lineHeight + 1, RULE_COLOR);
		}
	}
}
