package dev.azuresovereign;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The moveset. Each method returns true if the move started (and so should go on cooldown).
 * 20 ticks = 1 second.
 */
final class Moves {
	private static final DustParticleOptions BLUE = new DustParticleOptions(0x2A6BFF, 1.8F);
	private static final DustParticleOptions RED = new DustParticleOptions(0xFF2A3C, 1.8F);
	private static final DustParticleOptions VIOLET = new DustParticleOptions(0xA23CFF, 3.0F);

	// ------------------------------------------------------------------ base moves

	/** Cobalt Undertow: drag the aimed enemy in, then kick it up. Special: Skyfall Heel. */
	static boolean cobaltUndertow(ServerPlayer p, Sorcerer s) {
		LivingEntity target = Combat.aimed(p, 12);
		if (target == null) {
			return false;
		}
		ServerLevel level = p.level();
		Combat.sound(level, p.position(), SoundEvents.ENDERMAN_TELEPORT, 1, 0.5F);
		s.busy = 18;
		s.iframes = 18;
		s.running.add(new Sorcerer.Running(age -> {
			if (!target.isAlive()) {
				return true;
			}
			Vec3 front = p.position().add(Combat.forward(p).scale(1.8)).add(0, 0.3, 0);
			if (age == 0) {
				Combat.particles(level, BLUE, Combat.middle(target), 40, 0.5, 0);
				Combat.blast(p, target, 1.0F);
				Combat.moveTo(target, front);
				Combat.stun(target, 8);
			}
			if (age == 8) {
				Combat.release(target);
				Combat.strike(p, target, 1.5F);
				Combat.setVelocity(target, Combat.forward(p).scale(0.4).add(0, 0.8, 0));
				Combat.particles(level, ParticleTypes.CRIT, Combat.middle(target), 20, 0.3, 0.3);
				Combat.sound(level, target.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 1, 0.8F);
				s.offerFollowUp(20, () -> skyfallHeel(p, s, target));
				return true;
			}
			return false;
		}));
		return true;
	}

	/** Blink above an airborne enemy and drive it into the ground. */
	private static void skyfallHeel(ServerPlayer p, Sorcerer s, LivingEntity target) {
		if (!target.isAlive() || target.distanceTo(p) > 16 || !Combat.moveTo(p, target.position().add(0, 1.8, 0))) {
			return;
		}
		s.iframes = 20;
		Combat.strike(p, target, 2.0F);
		Combat.setVelocity(target, new Vec3(0, -1.8, 0));
		Combat.setVelocity(p, new Vec3(0, 0.3, 0));
		p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 40, 0));
		Combat.particles(p.level(), ParticleTypes.EXPLOSION, target.position(), 2, 0.4, 0);
		Combat.sound(p.level(), target.position(), SoundEvents.PLAYER_ATTACK_CRIT, 1, 0.6F);
	}

	/** Crimson Verdict: a red orb that bursts on contact. Special: warp behind the victim first. */
	static boolean crimsonVerdict(ServerPlayer p, Sorcerer s) {
		ServerLevel level = p.level();
		s.busy = 14;
		Vec3[] orb = new Vec3[2]; // position, direction
		Combat.sound(level, p.position(), SoundEvents.BEACON_ACTIVATE, 1, 1.8F);
		s.running.add(new Sorcerer.Running(age -> {
			if (age < 10) {
				Combat.particles(level, RED, p.getEyePosition().add(p.getLookAngle().scale(1.2)), 8, 0.1, 0);
				return false;
			}
			if (age == 10) {
				orb[0] = p.getEyePosition();
				orb[1] = p.getLookAngle();
				LivingEntity marked = Combat.aimed(p, 14);
				if (marked != null) {
					s.offerFollowUp(10, () -> {
						Vec3 behind = marked.position().add(orb[1].multiply(1, 0, 1).normalize().scale(1.8));
						if (marked.isAlive() && Combat.moveTo(p, behind)) {
							orb[0] = p.position().add(0, 1, 0);
							orb[1] = Combat.middle(marked).subtract(orb[0]).normalize();
						}
					});
				}
			}
			for (int step = 0; step < 2; step++) {
				Vec3 next = orb[0].add(orb[1].scale(0.7));
				boolean blocked = !level.getBlockState(BlockPos.containing(next)).getCollisionShape(level, BlockPos.containing(next)).isEmpty();
				orb[0] = blocked ? orb[0] : next;
				Combat.particles(level, RED, orb[0], 10, 0.15, 0);
				if (blocked || !Combat.around(p, orb[0], 1.0).isEmpty() || age >= 20) {
					redBurst(p, orb[0]);
					return true;
				}
			}
			return false;
		}));
		return true;
	}

	private static void redBurst(ServerPlayer p, Vec3 at) {
		Combat.particles(p.level(), ParticleTypes.EXPLOSION, at, 8, 1.5, 0);
		Combat.particles(p.level(), RED, at, 120, 2.0, 0);
		Combat.sound(p.level(), at, SoundEvents.FIRE_EXTINGUISH, 2, 0.5F);
		for (LivingEntity e : Combat.around(p, at, 5)) {
			Combat.blast(p, e, 2.5F);
			Combat.setVelocity(e, Combat.middle(e).subtract(at).normalize().scale(0.9).add(0, 0.35, 0));
		}
	}

	/** Thousandfold Tempest: spin kick, punch barrage, launching finisher. */
	static boolean thousandfoldTempest(ServerPlayer p, Sorcerer s) {
		LivingEntity target = Combat.aimed(p, 4.5);
		if (target == null) {
			return false;
		}
		ServerLevel level = p.level();
		s.busy = 36;
		s.iframes = 36;
		Combat.strike(p, target, 0.5F);
		Combat.stun(target, 34);
		s.running.add(new Sorcerer.Running(age -> {
			if (!target.isAlive() || target.distanceTo(p) > 6) {
				Combat.release(target);
				return true;
			}
			if (age >= 4 && age < 28 && age % 3 == 0) {
				Combat.blast(p, target, 0.3F); // unblockable barrage
				Combat.particles(level, ParticleTypes.CRIT, Combat.middle(target), 8, 0.4, 0.2);
				Combat.sound(level, target.position(), SoundEvents.PLAYER_ATTACK_STRONG, 0.8F, 1.2F + (age % 6) * 0.05F);
			}
			if (age == 32) {
				Combat.release(target);
				Combat.strike(p, target, 0.6F);
				Combat.setVelocity(target, Combat.forward(p).scale(1.6).add(0, 0.5, 0));
				Combat.particles(level, ParticleTypes.EXPLOSION, Combat.middle(target), 1, 0, 0);
				return true;
			}
			return false;
		}));
		return true;
	}

	/** Twin Crescent: a rising kick, then a second that bounces the enemy higher. */
	static boolean twinCrescent(ServerPlayer p, Sorcerer s) {
		LivingEntity target = Combat.aimed(p, 4.5);
		if (target == null) {
			return false;
		}
		s.busy = 16;
		s.iframes = 16;
		Combat.strike(p, target, 1.2F);
		Combat.setVelocity(target, new Vec3(0, 0.65, 0));
		Combat.particles(p.level(), ParticleTypes.SWEEP_ATTACK, Combat.middle(target), 1, 0, 0);
		s.running.add(new Sorcerer.Running(age -> {
			if (age < 8) {
				return false;
			}
			if (target.isAlive() && target.distanceTo(p) < 7) {
				Combat.blast(p, target, 0.8F);
				Combat.setVelocity(target, new Vec3(0, 1.0, 0));
				Combat.particles(p.level(), ParticleTypes.SWEEP_ATTACK, Combat.middle(target), 2, 0.3, 0);
				Combat.sound(p.level(), target.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 1, 1.3F);
				s.offerFollowUp(20, () -> skyfallHeel(p, s, target));
			}
			return true;
		}));
		return true;
	}

	// ------------------------------------------------------------------ special

	/** Vanishing Step: appear in front of the aimed enemy, or blink forward if there is none. */
	static boolean vanishingStep(ServerPlayer p) {
		LivingEntity target = Combat.aimed(p, 24);
		Vec3 from = p.position();
		boolean moved = false;
		if (target != null) {
			Vec3 away = from.subtract(target.position()).multiply(1, 0, 1).normalize();
			moved = Combat.moveTo(p, target.position().add(away.scale(1.8)));
		} else {
			HitResult hit = p.pick(10, 1.0F, false);
			double reach = Math.max(0, hit.getLocation().distanceTo(p.getEyePosition()) - 1);
			for (double d = reach; d >= 2 && !moved; d -= 1) {
				moved = Combat.moveTo(p, from.add(p.getLookAngle().scale(d)));
			}
		}
		if (moved) {
			Combat.particles(p.level(), ParticleTypes.REVERSE_PORTAL, from.add(0, 1, 0), 40, 0.4, 0.1);
			Combat.sound(p.level(), p.position(), SoundEvents.GLASS_BREAK, 1, 1.6F);
		}
		return moved;
	}

	// ------------------------------------------------------------------ awakened moves

	/** Abyssal Maelstrom: a vortex you steer with your aim, 20 pulses. */
	static boolean abyssalMaelstrom(ServerPlayer p, Sorcerer s) {
		ServerLevel level = p.level();
		boolean airborne = !p.onGround();
		s.busy = 60;
		if (airborne) {
			p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 70, 0));
		}
		s.running.add(new Sorcerer.Running(age -> {
			Vec3 eye = p.getEyePosition();
			HitResult hit = p.pick(12, 1.0F, false);
			Vec3 center = eye.add(p.getLookAngle().scale(Math.max(2, hit.getLocation().distanceTo(eye) - 0.5)));
			Combat.sphere(level, BLUE, center, 1.5 + (age % 5) * 0.2, 30);
			if (airborne) {
				Combat.setVelocity(p, Vec3.ZERO);
				p.resetFallDistance();
			}
			List<LivingEntity> caught = Combat.around(p, center, 7);
			for (LivingEntity e : caught) {
				Vec3 pull = center.subtract(Combat.middle(e));
				Combat.setVelocity(e, pull.scale(0.25));
				if (age % 3 == 0 && pull.length() < 4) {
					Combat.blast(p, e, 0.45F);
				}
			}
			if (age % 10 == 0) {
				Combat.sound(level, center, SoundEvents.BEACON_AMBIENT, 2, 0.5F);
			}
			return age >= 59;
		}));
		return true;
	}

	/** Scarlet Supernova: charge, then a piercing orb whose damage fades with distance. */
	static boolean scarletSupernova(ServerPlayer p, Sorcerer s) {
		ServerLevel level = p.level();
		boolean airborne = !p.onGround();
		s.busy = 34;
		Set<UUID> hit = new HashSet<>();
		Vec3[] orb = new Vec3[2];
		double[] travelled = new double[1];
		Combat.sound(level, p.position(), SoundEvents.BEACON_ACTIVATE, 2, 1.4F);
		s.running.add(new Sorcerer.Running(age -> {
			if (age < 22) {
				Combat.particles(level, RED, p.getEyePosition().add(p.getLookAngle().scale(1.5)), 15, 0.2, 0);
				if (airborne) {
					Combat.setVelocity(p, Vec3.ZERO);
					p.resetFallDistance();
				}
				return false;
			}
			if (age == 22) {
				orb[0] = p.getEyePosition();
				orb[1] = p.getLookAngle();
				Combat.sound(level, orb[0], SoundEvents.FIRE_EXTINGUISH, 2, 0.4F);
			}
			for (int step = 0; step < 4; step++) {
				orb[0] = orb[0].add(orb[1]);
				travelled[0] += 1;
				Combat.sphere(level, RED, orb[0], 1.2, 14);
				for (LivingEntity e : Combat.around(p, orb[0], 2.2)) {
					if (hit.add(e.getUUID())) {
						float damage = (float) Math.max(1.4, 6.0 - travelled[0] * 0.16);
						Combat.blast(p, e, damage);
						Combat.setVelocity(e, orb[1].scale(1.8).add(0, 0.4, 0));
					}
				}
			}
			return travelled[0] >= 28;
		}));
		return true;
	}

	/** Violet Annihilation: a huge advancing mass that erupts at the end. Cannot be interrupted. */
	static boolean violetAnnihilation(ServerPlayer p, Sorcerer s) {
		ServerLevel level = p.level();
		boolean airborne = !p.onGround();
		s.busy = 70;
		s.iframes = 40;
		Set<UUID> hit = new HashSet<>();
		Vec3[] orb = new Vec3[2];
		Combat.sound(level, p.position(), SoundEvents.END_PORTAL_SPAWN, 1.5F, 1.5F);
		s.running.add(new Sorcerer.Running(age -> {
			if (airborne && age < 40) {
				Combat.setVelocity(p, Vec3.ZERO);
				p.resetFallDistance();
			}
			if (age < 36) {
				// blue and red drift together
				Vec3 front = p.getEyePosition().add(p.getLookAngle().scale(2));
				Vec3 side = Combat.forward(p).yRot((float) (Math.PI / 2)).scale(1.5 * (36 - age) / 36.0);
				Combat.particles(level, BLUE, front.add(side), 12, 0.15, 0);
				Combat.particles(level, RED, front.subtract(side), 12, 0.15, 0);
				return false;
			}
			if (age == 36) {
				orb[1] = p.getLookAngle();
				orb[0] = p.getEyePosition().add(orb[1].scale(3));
			}
			orb[0] = orb[0].add(orb[1].scale(1.3));
			Combat.sphere(level, VIOLET, orb[0], 3, 80);
			for (LivingEntity e : Combat.around(p, orb[0], 3.5)) {
				if (hit.add(e.getUUID())) {
					Combat.blast(p, e, 14.0F);
					Combat.setVelocity(e, orb[1].scale(1.5).add(0, 0.5, 0));
				}
			}
			if (age >= 66) {
				Combat.particles(level, ParticleTypes.EXPLOSION_EMITTER, orb[0], 3, 2, 0);
				Combat.sound(level, orb[0], SoundEvents.LIGHTNING_BOLT_THUNDER, 3, 0.7F);
				return true;
			}
			return false;
		}));
		return true;
	}

	/** Boundless Cosmos: a domain that freezes everyone caught inside for 14 seconds. */
	static boolean boundlessCosmos(ServerPlayer p, Sorcerer s) {
		ServerLevel level = p.level();
		Vec3 center = p.position().add(0, 1, 0);
		double radius = 12;
		s.busy = 30;
		s.iframes = 30;
		Combat.sound(level, center, SoundEvents.END_PORTAL_SPAWN, 2, 0.6F);
		s.running.add(new Sorcerer.Running(age -> {
			if (age == 20) {
				for (LivingEntity e : Combat.around(p, center, radius)) {
					Combat.stun(e, 280);
					e.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 280, 0));
					e.addEffect(new MobEffectInstance(MobEffects.GLOWING, 280, 0));
				}
			}
			if (age % 5 == 0) {
				double shown = radius * Math.min(1.0, (age + 1) / 20.0);
				Combat.sphere(level, ParticleTypes.END_ROD, center, shown, 220);
				Combat.particles(level, ParticleTypes.REVERSE_PORTAL, center, 150, radius / 2, 0.05);
			}
			return age >= 300;
		}));
		return true;
	}

	/** Heartbeat Cosmos: a 0.2 second domain, a three-phase rush, then burnout. */
	static void heartbeatCosmos(ServerPlayer p, Sorcerer s) {
		ServerLevel level = p.level();
		Vec3 center = p.position().add(0, 1, 0);
		List<LivingEntity> caught = Combat.around(p, center, 16);
		s.running.clear();
		s.busy = 140;
		s.iframes = 0;
		Combat.sphere(level, ParticleTypes.END_ROD, center, 16, 500);
		Combat.sound(level, center, SoundEvents.GLASS_BREAK, 3, 0.5F);
		for (LivingEntity e : caught) {
			Combat.stun(e, 140);
		}
		s.running.add(new Sorcerer.Running(age -> {
			// phase 1: six light hits, phase 2: six heavy hits, phase 3: one finisher
			boolean first = age >= 10 && age < 40 && age % 5 == 0;
			boolean second = age >= 50 && age < 80 && age % 5 == 0;
			boolean last = age == 100;
			s.iframes = (age >= 10 && age < 40) || (age >= 50 && age < 80) || (age >= 90 && age <= 100) ? 2 : 0;
			if (first || second || last) {
				int index = age / 5;
				caught.removeIf(e -> !e.isAlive() || e.level() != level);
				if (!caught.isEmpty()) {
					LivingEntity focus = caught.get(index % caught.size());
					Combat.moveTo(p, focus.position().add(Combat.forward(p).scale(-1.2)));
				}
				for (LivingEntity e : caught) {
					Combat.blast(p, e, first ? 1.17F : second ? 4.0F : 13.0F);
					Combat.particles(level, ParticleTypes.CRIT, Combat.middle(e), 15, 0.4, 0.3);
				}
				Combat.sound(level, p.position(), SoundEvents.PLAYER_ATTACK_CRIT, 1.5F, last ? 0.5F : 1.2F);
			}
			if (age >= 105) {
				caught.forEach(Combat::release);
				burnout(p, s);
				return true;
			}
			return false;
		}));
	}

	private static void burnout(ServerPlayer p, Sorcerer s) {
		s.awakened = false;
		s.awakenTicks = 0;
		s.meter = 0;
		s.busy = 0;
		for (int i = 0; i < 4; i++) {
			s.cooldowns[i] = 400;
		}
	}

	private Moves() {
	}
}
