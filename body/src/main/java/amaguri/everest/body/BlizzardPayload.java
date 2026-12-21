package amaguri.everest.body;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** サーバー → クライアント: 吹雪が起きているか。 */
public record BlizzardPayload(boolean active) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<BlizzardPayload> TYPE =
		new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("everest", "blizzard"));

	public static final StreamCodec<FriendlyByteBuf, BlizzardPayload> CODEC =
		CustomPacketPayload.codec(BlizzardPayload::write, buf -> new BlizzardPayload(buf.readBoolean()));

	private void write(FriendlyByteBuf buf) {
		buf.writeBoolean(active);
	}

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
