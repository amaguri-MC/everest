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

/**
 * 高度計（client）。エベレスト型の次元でだけ、左上に標高を白文字 1 行（バニラのフォント・影付き、背景帯なし）で出す。道案内は出さない。
 * W13: この企画用の HUD（手 2 マス・体温・吹雪、バニラ HUD の出し分け）は amaguri.everest.ui.EverestHud。入口はここから呼ぶ。
 */
public final class Altimeter {
	private static final Identifier ELEMENT_ID = Identifier.fromNamespaceAndPath("everest", "altimeter");
	private static final ResourceKey<net.minecraft.world.level.dimension.DimensionType> EVEREST_TYPE =
			ResourceKey.create(Registries.DIMENSION_TYPE, Identifier.fromNamespaceAndPath("everest", "everest"));
	private static final int Y_OFFSET = 6820;
	private static final int X = 6;
	private static final int Y = 6;
	private static final int TEXT_COLOR = 0xFFFFFFFF; // バニラの白
	private static final Path CONFIG = Path.of("config", "everest.json");

	private static volatile boolean enabled = true;

	private Altimeter() {}

	public static void init() {
		enabled = readEnabled();
		HudElementRegistry.addLast(ELEMENT_ID, new Element());
		amaguri.everest.ui.EverestHud.init();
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
			// 他のキー（fx など）を消さないよう、読み込んで altimeter だけ書き換える
			com.google.gson.JsonObject o = new com.google.gson.JsonObject();
			if (Files.exists(CONFIG)) {
				try { o = com.google.gson.JsonParser.parseString(Files.readString(CONFIG)).getAsJsonObject(); } catch (Exception ignored) {}
			}
			o.addProperty("altimeter", on);
			Files.writeString(CONFIG, new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(o));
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
			if (amaguri.everest.ui.EverestHud.hidden(mc)) return; // F1
			if (!mc.level.dimensionTypeRegistration().is(EVEREST_TYPE)) return; // プリセットでは地上界がエベレスト型になる

			int elevation = (int) Math.floor(mc.player.getY()) + Y_OFFSET;
			String text = String.format(Locale.ROOT, "%,d", elevation);
			Component line = Component.translatable("everest.hud.altimeter", text);
			graphics.text(mc.font, line, X, Y, TEXT_COLOR, true);
		}
	}
}
