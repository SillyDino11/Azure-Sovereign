package dev.azuresovereign;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

public final class Net {
	/** Client to server: use a move. click is true when it came from right-click. */
	public record UseMove(int slot, boolean click) implements CustomPacketPayload {
		public static final Type<UseMove> TYPE = new Type<>(Identifier.fromNamespaceAndPath(AzureSovereign.ID, "use_move"));
		public static final StreamCodec<RegistryFriendlyByteBuf, UseMove> CODEC = StreamCodec.of(
				(buf, value) -> {
					buf.writeVarInt(value.slot());
					buf.writeBoolean(value.click());
				},
				buf -> new UseMove(buf.readVarInt(), buf.readBoolean()));

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Server to client: everything the HUD draws. Cooldowns are in ticks. */
	public record HudState(boolean enabled, boolean awakened, int meter, int awakenTicks, int[] cooldowns) implements CustomPacketPayload {
		public static final Type<HudState> TYPE = new Type<>(Identifier.fromNamespaceAndPath(AzureSovereign.ID, "hud_state"));
		public static final StreamCodec<RegistryFriendlyByteBuf, HudState> CODEC = StreamCodec.of(
				(buf, value) -> value.write(buf),
				HudState::read);

		private void write(FriendlyByteBuf buf) {
			buf.writeBoolean(enabled);
			buf.writeBoolean(awakened);
			buf.writeVarInt(meter);
			buf.writeVarInt(awakenTicks);
			for (int i = 0; i < 5; i++) {
				buf.writeVarInt(cooldowns[i]);
			}
		}

		private static HudState read(FriendlyByteBuf buf) {
			boolean enabled = buf.readBoolean();
			boolean awakened = buf.readBoolean();
			int meter = buf.readVarInt();
			int awakenTicks = buf.readVarInt();
			int[] cooldowns = new int[5];
			for (int i = 0; i < 5; i++) {
				cooldowns[i] = buf.readVarInt();
			}
			return new HudState(enabled, awakened, meter, awakenTicks, cooldowns);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	static void registerTypes() {
		PayloadTypeRegistry.serverboundPlay().register(UseMove.TYPE, UseMove.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(HudState.TYPE, HudState.CODEC);
	}

	private Net() {
	}
}
