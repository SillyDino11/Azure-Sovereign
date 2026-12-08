package dev.azuresovereign;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Shared targeting, damage, movement, stun and effect helpers. */
final class Combat {
	/** Raise or lower to rebalance every move at once. */
	static final float DAMAGE_SCALE = 1.0F;

	private record Stun(LivingEntity target, ServerLevel level, Vec3 anchor, int[] ticks) {
	}

	private static final Map<UUID, Stun> STUNS = new HashMap<>();

	static boolean canTarget(ServerPlayer caster, LivingEntity target) {
		if (target == caster || !target.isAlive() || target instanceof ArmorStand || target.isAlliedTo(caster)) {
			return false;
		}
		if (target instanceof Player player) {
			return !player.isSpectator() && !player.isCreative() && caster.canHarmPlayer(player);
		}
		return true;
	}

	static List<LivingEntity> around(ServerPlayer caster, Vec3 center, double radius) {
		AABB box = new AABB(center.x - radius, center.y - radius, center.z - radius,
				center.x + radius, center.y + radius, center.z + radius);
		List<LivingEntity> found = new ArrayList<>(caster.level().getEntitiesOfClass(LivingEntity.class, box));
		found.removeIf(e -> !canTarget(caster, e) || middle(e).distanceTo(center) > radius + e.getBbWidth() / 2);
		return found;
	}

	/** The visible enemy closest to the crosshair, or null. */
	static LivingEntity aimed(ServerPlayer caster, double range) {
		Vec3 eye = caster.getEyePosition();
		Vec3 look = caster.getLookAngle();
		return around(caster, eye, range).stream()
				.filter(e -> middle(e).subtract(eye).normalize().dot(look) > 0.9 && caster.hasLineOfSight(e))
				.max(Comparator.comparingDouble(e -> middle(e).subtract(eye).normalize().dot(look)))
				.orElse(null);
	}

	static Vec3 middle(LivingEntity e) {
		return e.position().add(0, e.getBbHeight() / 2, 0);
	}

	/** Look direction flattened to the ground. */
	static Vec3 forward(ServerPlayer p) {
		double yaw = Math.toRadians(p.getYRot());
		return new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
	}

	/** Physical hit: armour and shields apply. */
	static void strike(ServerPlayer caster, LivingEntity target, float amount) {
		if (!canTarget(caster, target)) {
			return;
		}
		target.invulnerableTime = 0; // lets multi-hit moves land every hit
		target.hurtServer(caster.level(), caster.level().damageSources().playerAttack(caster), amount * DAMAGE_SCALE);
	}

	/** Cursed-energy hit: ignores armour and shields. */
	static void blast(ServerPlayer caster, LivingEntity target, float amount) {
		if (!canTarget(caster, target)) {
			return;
		}
		target.invulnerableTime = 0;
		target.hurtServer(caster.level(), caster.level().damageSources().indirectMagic(caster, caster), amount * DAMAGE_SCALE);
	}

	static void setVelocity(LivingEntity e, Vec3 velocity) {
		e.setDeltaMovement(velocity);
		e.needsSync = true;
		if (e instanceof ServerPlayer player) {
			player.connection.send(new ClientboundSetEntityMotionPacket(player));
		}
	}

	/** Teleports only if the destination has room, so nobody ends up inside a wall. */
	static boolean moveTo(LivingEntity e, Vec3 pos) {
		AABB moved = e.getBoundingBox().move(pos.subtract(e.position()));
		if (!e.level().noCollision(e, moved)) {
			return false;
		}
		e.teleportTo(pos.x, pos.y, pos.z);
		e.resetFallDistance();
		return true;
	}

	static void stun(LivingEntity target, int ticks) {
		STUNS.put(target.getUUID(), new Stun(target, (ServerLevel) target.level(), target.position(), new int[] {ticks}));
		target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 6));
		setVelocity(target, Vec3.ZERO);
	}

	static void release(LivingEntity target) {
		STUNS.remove(target.getUUID());
		target.removeEffect(MobEffects.SLOWNESS);
	}

	static boolean isStunned(UUID id) {
		return STUNS.containsKey(id);
	}

	static void tickStuns() {
		for (Iterator<Stun> it = STUNS.values().iterator(); it.hasNext();) {
			Stun s = it.next();
			if (--s.ticks()[0] <= 0 || !s.target().isAlive() || s.target().level() != s.level()) {
				it.remove();
				continue;
			}
			s.target().teleportTo(s.anchor().x, s.anchor().y, s.anchor().z);
			s.target().setDeltaMovement(Vec3.ZERO);
			s.target().resetFallDistance();
		}
	}

	static void clearStuns() {
		STUNS.clear();
	}

	static void particles(ServerLevel level, ParticleOptions type, Vec3 pos, int count, double spread, double speed) {
		level.sendParticles(type, pos.x, pos.y, pos.z, count, spread, spread, spread, speed);
	}

	/** A ball-shaped shell of particles. */
	static void sphere(ServerLevel level, ParticleOptions type, Vec3 center, double radius, int points) {
		for (int i = 0; i < points; i++) {
			double y = 1 - 2 * (i + 0.5) / points;
			double r = Math.sqrt(1 - y * y);
			double a = i * 2.399963; // golden angle
			particles(level, type, center.add(Math.cos(a) * r * radius, y * radius, Math.sin(a) * r * radius), 1, 0, 0);
		}
	}

	static void sound(ServerLevel level, Vec3 pos, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, volume, pitch);
	}

	private Combat() {
	}
}
