package dev.azuresovereign.client;

import com.mojang.blaze3d.platform.InputConstants;

import dev.azuresovereign.AzureSovereign;
import dev.azuresovereign.Net;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;

public class AzureSovereignClient implements ClientModInitializer {
	private static final String[] BASE = {"Cobalt Undertow", "Crimson Verdict", "Thousandfold Tempest", "Twin Crescent", "Vanishing Step"};
	private static final String[] AWAKENED = {"Abyssal Maelstrom", "Scarlet Supernova", "Violet Annihilation", "Boundless Cosmos", "Vanishing Step"};
	private static final String[] BASE_SHORT = {"Undertow", "Verdict", "Tempest", "Crescent", "Step"};
	private static final String[] AWAKENED_SHORT = {"Maelstrom", "Supernova", "Violet", "Cosmos", "Step"};

	private static final int SPECIAL = 4;
	private static final int AWAKEN = 5;
	private static final int SLOT_WIDTH = 56;
	private static final int SLOT_HEIGHT = 22;
	/** Distance from the screen bottom to the bottom of the move bar: clears hotbar, XP, hearts, hunger and armour. */
	private static final int BAR_OFFSET = 64;

	/** Z, X, C, V pick moves 1-4; R uses the special; H awakens. */
	private final KeyMapping[] keys = new KeyMapping[6];
	private Net.HudState state;
	/** 0-3 moves, 4 special, 5 awaken (only while the meter is full). */
	private int selected;

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(AzureSovereign.ID, "moves"));
		String[] ids = {"move1", "move2", "move3", "move4", "special", "awaken"};
		int[] defaults = {InputConstants.KEY_Z, InputConstants.KEY_X, InputConstants.KEY_C, InputConstants.KEY_V, InputConstants.KEY_R, InputConstants.KEY_H};
		for (int i = 0; i < keys.length; i++) {
			keys[i] = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.azuresovereign." + ids[i], InputConstants.Type.KEYBOARD, defaults[i], category));
		}

		// START of the tick, so we see right-clicks before the game consumes them.
		ClientTickEvents.START_CLIENT_TICK.register(this::tick);
		ClientPlayNetworking.registerGlobalReceiver(Net.HudState.TYPE, (payload, context) -> state = payload);
		ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> {
			state = null;
			selected = 0;
		});
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(AzureSovereign.ID, "hud"), (graphics, deltaTracker) -> draw(graphics));
	}

	private boolean awakenReady() {
		return state != null && !state.awakened() && state.meter() >= 100;
	}

	private void tick(Minecraft client) {
		boolean active = client.player != null && state != null && state.enabled();
		if (selected == AWAKEN && !awakenReady()) {
			selected = 0;
		}

		for (int i = 0; i < keys.length; i++) {
			while (keys[i].consumeClick()) {
				if (!active) {
					continue;
				}
				if (i < SPECIAL) {
					selected = i;
				} else {
					ClientPlayNetworking.send(new Net.UseMove(i, false));
				}
			}
		}

		// Right-click only acts with an empty main hand, so food, blocks and bows still work.
		if (!active || !client.player.getMainHandItem().isEmpty() || lookingAtContainer(client)) {
			return;
		}
		while (client.options.keyUse.consumeClick()) {
			if (client.player.isShiftKeyDown()) {
				// Sneak + right-click cycles moves (works on touchscreens with no extra buttons).
				selected = (selected + 1) % (awakenReady() ? 6 : 5);
			} else {
				ClientPlayNetworking.send(new Net.UseMove(selected, true));
				if (selected == AWAKEN) {
					selected = 0;
				}
			}
		}
	}

	/** Chests, furnaces and the like should still open normally. */
	private static boolean lookingAtContainer(Minecraft client) {
		return client.level != null && client.hitResult instanceof BlockHitResult hit
				&& hit.getType() == HitResult.Type.BLOCK
				&& client.level.getBlockEntity(hit.getBlockPos()) != null;
	}

	private void draw(GuiGraphicsExtractor graphics) {
		Net.HudState hud = state;
		if (hud == null || !hud.enabled()) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		String[] names = hud.awakened() ? AWAKENED : BASE;
		String[] shortNames = hud.awakened() ? AWAKENED_SHORT : BASE_SHORT;
		int accent = hud.awakened() ? 0xFFC77DFF : 0xFF5AA9FF;
		int total = SLOT_WIDTH * 5;
		int left = (graphics.guiWidth() - total) / 2;
		int top = graphics.guiHeight() - BAR_OFFSET - SLOT_HEIGHT;

		for (int i = 0; i < 5; i++) {
			int x = left + i * SLOT_WIDTH;
			int cooldown = hud.cooldowns()[i];
			graphics.fill(x + 1, top, x + SLOT_WIDTH - 1, top + SLOT_HEIGHT, i == selected ? accent : 0x80000000);
			graphics.fill(x + 2, top + 1, x + SLOT_WIDTH - 2, top + SLOT_HEIGHT - 1, 0xC0101018);
			String key = keys[i].getTranslatedKeyMessage().getString();
			String info = cooldown > 0 ? (cooldown + 19) / 20 + "s" : key;
			graphics.centeredText(client.font, info, x + SLOT_WIDTH / 2, top + 3, cooldown > 0 ? 0xFFFF7777 : 0xFFAAAAAA);
			graphics.centeredText(client.font, shortNames[i], x + SLOT_WIDTH / 2, top + 12, cooldown > 0 ? 0xFF777777 : 0xFFFFFFFF);
		}

		int barY = top - 6;
		float fraction = hud.awakened() ? hud.awakenTicks() / 1200.0F : hud.meter() / 100.0F;
		graphics.fill(left + 1, barY, left + total - 1, barY + 4, 0xA0000000);
		graphics.fill(left + 1, barY, left + 1 + (int) ((total - 2) * Math.min(1.0F, fraction)), barY + 4, accent);

		String label;
		if (selected == AWAKEN) {
			label = "> AWAKEN: right-click <";
		} else {
			label = names[selected];
			if (awakenReady()) {
				label += "  |  Awakening ready!";
			} else if (!hud.awakened()) {
				label += "  |  " + hud.meter() + "%";
			}
		}
		graphics.centeredText(client.font, label, graphics.guiWidth() / 2, barY - 11, selected == AWAKEN ? accent : 0xFFFFFFFF);
	}
}
