package dev.azuresovereign;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageTypes;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

public class AzureSovereign implements ModInitializer {
	public static final String ID = "azuresovereign";

	private static final int AWAKEN_DURATION = 60 * 20;
	/** Meter gained per point of damage dealt (100 fills it). */
	private static final float METER_PER_DAMAGE = 2.5F;

	// Cooldowns in seconds: moves 1-4, then special.
	private static final int[] BASE_COOLDOWNS = {13, 20, 15, 18, 15};
	private static final int[] AWAKENED_COOLDOWNS = {17, 10, 40, 120, 15};

	private static final Map<UUID, Sorcerer> SORCERERS = new HashMap<>();
	private static final Map<UUID, ServerLevel> LEVELS = new HashMap<>();

	@Override
	public void onInitialize() {
		Net.registerTypes();
				ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			ServerPlayer player = handler.getPlayer();
			Sorcerer s = get(player);
			s.enabled = true;
			LEVELS.put(player.getUUID(), player.level());
			sync(player, s);
		});
		
		ServerPlayNetworking.registerGlobalReceiver(Net.UseMove.TYPE, (payload, context) -> use(context.player(), payload.slot(), payload.click()));
		ServerTickEvents.END_SERVER_TICK.register(AzureSovereign::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.getPlayer().getUUID();
			SORCERERS.remove(id);
			LEVELS.remove(id);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SORCERERS.clear();
			LEVELS.clear();
			Combat.clearStuns();
		});

		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			// Frozen creatures cannot hit back.
			if (source.getEntity() != null && Combat.isStunned(source.getEntity().getUUID())) {
				return false;
			}
			// i-frames block melee only.
			Sorcerer s = SORCERERS.get(entity.getUUID());
			return s == null || s.iframes <= 0
					|| !(source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK));
		});

		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damage, blocked) -> {
			if (source.getEntity() instanceof ServerPlayer player && player != entity) {
				Sorcerer s = SORCERERS.get(player.getUUID());
				if (s != null && s.enabled && !s.awakened) {
					s.meter = Math.min(Sorcerer.METER_MAX, s.meter + damage * METER_PER_DAMAGE);
				}
			}
		});

		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
				Commands.literal("sovereign")
						.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
						.then(Commands.literal("on").executes(c -> setEnabled(c, true)))
						.then(Commands.literal("off").executes(c -> setEnabled(c, false)))
						.then(Commands.literal("fill").executes(AzureSovereign::fill))
						.then(Commands.literal("refresh").executes(AzureSovereign::refresh))));
	}

	private static Sorcerer get(ServerPlayer player) {
		return SORCERERS.computeIfAbsent(player.getUUID(), id -> new Sorcerer());
	}

	private static int setEnabled(CommandContext<CommandSourceStack> context, boolean enabled) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		Sorcerer s = get(player);
		s.reset();
		s.enabled = enabled;
		LEVELS.put(player.getUUID(), player.level());
		sync(player, s);
		context.getSource().sendSuccess(() -> Component.literal("Sovereign moveset " + (enabled ? "enabled" : "disabled")), false);
		return 1;
	}

	private static int fill(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		get(player).meter = Sorcerer.METER_MAX;
		return 1;
	}

	private static int refresh(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		java.util.Arrays.fill(get(player).cooldowns, 0);
		return 1;
	}

	/** Handles a key press. Everything is validated here, never trusted from the client. */
	private static void use(ServerPlayer player, int slot, boolean click) {
		Sorcerer s = SORCERERS.get(player.getUUID());
		if (s == null || !s.enabled || !player.isAlive() || player.isSpectator()
				|| Combat.isStunned(player.getUUID()) || slot < 0 || slot > Sorcerer.AWAKEN) {
			return;
		}

		// Right-click during a follow-up window performs the follow-up, whatever is selected.
		if (click && s.followUp != null && s.instantDomainWindow == 0) {
			Runnable action = s.followUp;
			s.followUp = null;
			action.run();
			return;
		}

		if (slot == Sorcerer.AWAKEN) {
			awaken(player, s);
			return;
		}

		if (slot == Sorcerer.SPECIAL) {
			if (s.instantDomainWindow > 0) {
				s.instantDomainWindow = 0;
				Moves.heartbeatCosmos(player, s);
				return;
			}
			if (s.followUp != null) {
				Runnable action = s.followUp;
				s.followUp = null;
				action.run();
				return;
			}
		}

		if (s.busy > 0) {
			return;
		}
		if (s.cooldowns[slot] > 0) {
			return;
		}

		boolean used = switch (slot) {
			case 0 -> s.awakened ? Moves.abyssalMaelstrom(player, s) : Moves.cobaltUndertow(player, s);
			case 1 -> s.awakened ? Moves.scarletSupernova(player, s) : Moves.crimsonVerdict(player, s);
			case 2 -> s.awakened ? Moves.violetAnnihilation(player, s) : Moves.thousandfoldTempest(player, s);
			case 3 -> s.awakened ? Moves.boundlessCosmos(player, s) : Moves.twinCrescent(player, s);
			default -> Moves.vanishingStep(player);
		};

		if (used) {
			s.cooldowns[slot] = (s.awakened ? AWAKENED_COOLDOWNS : BASE_COOLDOWNS)[slot] * 20;
		}
	}

	private static void awaken(ServerPlayer player, Sorcerer s) {
		if (s.awakened || s.meter < Sorcerer.METER_MAX || s.busy > 0) {
			return;
		}
		s.awakened = true;
		s.awakenTicks = AWAKEN_DURATION;
		s.meter = 0;
		s.iframes = 40;
		s.busy = 40;
		s.instantDomainWindow = 60;
		s.followUp = null;
		java.util.Arrays.fill(s.cooldowns, 0);
		player.heal(5.0F);
		Combat.particles(player.level(), ParticleTypes.END_ROD, Combat.middle(player), 120, 0.6, 0.25);
		Combat.sound(player.level(), player.position(), SoundEvents.BEACON_ACTIVATE, 2, 0.7F);
	}

	private static void tick(MinecraftServer server) {
		Combat.tickStuns();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Sorcerer s = SORCERERS.get(player.getUUID());
			if (s == null || !s.enabled) {
				continue;
			}
			// Death or a dimension change cancels whatever was in progress.
			ServerLevel previous = LEVELS.put(player.getUUID(), player.level());
			if (!player.isAlive()) {
				s.reset();
				s.meter = 0;
			} else if (previous != null && previous != player.level()) {
				s.running.clear();
				s.followUp = null;
				s.busy = 0;
			}

			for (int i = 0; i < s.cooldowns.length; i++) {
				if (s.cooldowns[i] > 0) {
					s.cooldowns[i]--;
				}
			}
			if (s.busy > 0) {
				s.busy--;
			}
			if (s.iframes > 0) {
				s.iframes--;
			}
			if (s.instantDomainWindow > 0) {
				s.instantDomainWindow--;
			}
			if (s.followUpTicks > 0 && --s.followUpTicks == 0) {
				s.followUp = null;
			}

			// Copy first: a move may add or clear tasks while it runs.
			for (Sorcerer.Running r : s.running.toArray(new Sorcerer.Running[0])) {
				if (r.task.tick(r.age++)) {
					s.running.remove(r);
				}
			}

			if (s.awakened && --s.awakenTicks <= 0 && s.running.isEmpty()) {
				s.awakened = false;
				java.util.Arrays.fill(s.cooldowns, 0);
			}

			if (server.getTickCount() % 4 == 0) {
				sync(player, s);
			}
		}
	}

	private static void sync(ServerPlayer player, Sorcerer s) {
		if (ServerPlayNetworking.canSend(player, Net.HudState.TYPE)) {
			ServerPlayNetworking.send(player, new Net.HudState(s.enabled, s.awakened, (int) s.meter,
					Math.max(0, s.awakenTicks), s.cooldowns.clone()));
		}
	}
}
