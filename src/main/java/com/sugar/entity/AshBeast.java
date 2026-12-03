package com.sugar.entity;

import com.sugar.fx.Fx;
import com.sugar.fx.Shockwaves;
import com.sugar.block.MagmaVentBlock;
import com.sugar.boss.SugarBoss;
import com.sugar.registry.ModEntities;
import com.sugar.temple.TempleData;
import com.sugar.temple.TempleService;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Gran Bestia de Ceniza.
 *
 * ACECHO: camina hacia los jugadores y da pisotones si se acercan. Cada pocos segundos elige:
 *  - INHALAR (3 s): abre la boca y aspira. Las Bombas de Ceniza cercanas acaban dentro; si traga
 *    suficientes (más cuantos más jugadores), queda ATURDIDA 8 s y recibe todo el daño.
 *    Si no, escupe FUEGO en abanico.
 *  - RODAR: se hace una bola y rebota por la sala como una bola de pinball: contra las paredes, las cuñas
 *    y los rebotadores de piedra (que la lanzan más rápido). Cada rebote encadenado suena más agudo.
 *  - RUGIR: invoca Crías de Ceniza desde las grietas.
 * Fuera de la aturdida su coraza solo deja pasar el 20% del daño, y rodando es invulnerable.
 * Fase 2 (66%): sus pisotones abren GRIETAS en la piedra que revientan en esquirlas; al chocar rodando
 *   contra una pared caen rocas del techo.
 * Fase 3 (33%): TORMENTA DE CENIZA. Inhalar se vuelve un remolino que arrastra de verdad, sus pisotones
 *   lanzan ondas que hay que saltar, rueda dos veces seguidas y la cueva se derrumba (lluvia de rocas).
 */
public class AshBeast extends SugarBoss implements GeoEntity {
    public static final int STALK = 0, INHALE = 1, FIRE = 2, STUNNED = 3, CURL = 4, ROLLING = 5, UNCURL = 6, ROAR = 7, STOMP = 8, INTRO = 9, RECOVER = 10, FIRE_END = 11, RAGE = 12, FISSURE = 13;
    private static final int RAGE_TIME = 56, FISSURE_TIME = 36, FISSURE_CRACK = 7, FISSURE_BURST = 27;
    private static final int RECOVER_TIME = 38, FIRE_WINDUP = 12, FIRE_END_TIME = 16;
    private static final int INTRO_TIME = 120;
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(AshBeast.class, EntityDataSerializers.INT);

    private static final String P = "animation.ash_beast.";
    private static final RawAnimation A_IDLE = RawAnimation.begin().thenLoop(P + "idle");
    private static final RawAnimation A_WALK = RawAnimation.begin().thenLoop(P + "walk");
    private static final RawAnimation A_INHALE = RawAnimation.begin().thenPlayAndHold(P + "inhale");
    private static final RawAnimation A_FIRE = RawAnimation.begin().thenPlay(P + "pre_fire").thenLoop(P + "breath");
    private static final RawAnimation A_FIRE_END = RawAnimation.begin().thenPlayAndHold(P + "fire_end");
    private static final RawAnimation A_GET_UP = RawAnimation.begin().thenPlayAndHold(P + "get_up");
    private static final RawAnimation A_STUN = RawAnimation.begin().thenPlay(P + "stun_hit").thenLoop(P + "stunned");
    private static final RawAnimation A_CURL = RawAnimation.begin().thenPlay(P + "roll_start").thenLoop(P + "roll");
    private static final RawAnimation A_ROLL = RawAnimation.begin().thenLoop(P + "roll");
    private static final RawAnimation A_UNCURL = RawAnimation.begin().thenPlay(P + "roll_end");
    private static final RawAnimation A_ROAR = RawAnimation.begin().thenPlay(P + "roar");
    private static final RawAnimation A_STOMP = RawAnimation.begin().thenPlay(P + "stomp");
    private static final RawAnimation A_FISSURE = RawAnimation.begin().thenPlay(P + "stomp").thenLoop(P + "idle");
    private static final RawAnimation A_RAGE = RawAnimation.begin().thenPlay(P + "roar").thenLoop(P + "idle");
    private static final RawAnimation A_DEATH = RawAnimation.begin().thenPlayAndHold(P + "death");
    private static final RawAnimation A_INTRO = RawAnimation.begin().thenPlayAndHold(P + "intro");

    // Posición de la boca medida en el modelo (bloques): al inhalar y al escupir fuego
    private static final double MOUTH_UP = 4.35, MOUTH_FWD = 5.85, FIRE_UP = 1.5, FIRE_FWD = 5.25;
    private static final int INHALE_TIME = 60, FIRE_TIME = 36, STUN_TIME = 160, CURL_TIME = 12, ROLL_TIME = 120,
            UNCURL_TIME = 26, ROAR_TIME = 40, STOMP_TIME = 20;
    private static final int MAX_HATCHLINGS = 12;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final Map<UUID, Integer> rollHitCooldown = new HashMap<>();
    private int timer;
    private int stompCooldown;
    private int bombHits;
    private int bounces, lastBounce, rollBoost;
    private Vec3 firstBounce = Vec3.ZERO;
    private int hintCooldown;
    private boolean enraged;
    private Vec3 rollDir = Vec3.ZERO;
    private int rageStage;
    private int extraRolls;
    /** Grietas en marcha: origen y dirección de cada una. */
    private final List<Vec3[]> fissures = new ArrayList<>();

    public AshBeast(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.xpReward = 800;
        setMaxUpStep(1.1F);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createBossAttributes()
                .add(Attributes.MAX_HEALTH, 320.0)
                .add(Attributes.ARMOR, 12.0)
                .add(Attributes.ATTACK_DAMAGE, 10.0)
                .add(Attributes.MOVEMENT_SPEED, 0.24);
    }

    @Override
    protected BossEvent.BossBarColor barColor() {
        return BossEvent.BossBarColor.WHITE;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(PHASE, STALK);
    }

    public int phase() {
        return entityData.get(PHASE);
    }

    private void setPhase(int p) {
        entityData.set(PHASE, p);
        timer = 0;
        if (p == INHALE) bombHits = 0;
        if (p == ROLLING) { bounces = 0; rollHitCooldown.clear(); }
        getNavigation().stop();
    }

    /** Solo para las pruebas automáticas. */
    public void debugSetPhase(int p) {
        setPhase(p);
    }

    /** Solo para las pruebas: rueda en una dirección. */
    public void debugRoll(Vec3 dir) {
        rollDir = dir.normalize();
        setPhase(ROLLING);
    }

    public int bounces() { return bounces; }

    public Vec3 firstBounce() { return firstBounce; }

    // ---------- Geometría ----------

    private Vec3 forward() {
        double r = Math.toRadians(getYRot());
        return new Vec3(-Math.sin(r), 0, Math.cos(r));
    }

    public Vec3 mouthPos() {
        return position().add(0, MOUTH_UP, 0).add(forward().scale(MOUTH_FWD));
    }

    private void turnTo(double dx, double dz, float speed) {
        float target = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90.0F;
        float yaw = Mth.approachDegrees(getYRot(), target, speed);
        setYRot(yaw); yBodyRot = yaw; yHeadRot = yaw;
    }

    private List<ServerPlayer> targets(ServerLevel level) {
        Optional<TempleData> data = templeData();
        if (data.isPresent()) return TempleService.playersInside(level, data.get()).stream().filter(p -> !p.isCreative()).toList();
        return level.getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(40), p -> p.isAlive() && !p.isSpectator() && !p.isCreative());
    }

    @Nullable
    private ServerPlayer nearest(ServerLevel level) {
        ServerPlayer best = null; double bd = Double.MAX_VALUE;
        for (ServerPlayer p : targets(level)) {
            double d = p.distanceToSqr(this);
            if (d < bd) { bd = d; best = p; }
        }
        return best;
    }

    // ---------- Presentación ----------

    /** Dormida en bola, tiembla, se abre soltando ceniza, ruge alzada y da un pisotón que aparta a todos. */
    @Override
    public void beginIntro() {
        setIntro(true);
        setPhase(INTRO);
    }

    private void introTick(ServerLevel level, @Nullable ServerPlayer target) {
        introProgress = timer / (float) INTRO_TIME;
        getNavigation().stop();
        if (timer == 1) {
            announceBoss();
            level.playSound(null, blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 4.0F, 0.5F);
        }
        if (timer < 30) {
            if (timer % 3 == 0) {
                level.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1.5, getZ(), 3, 1.0, 0.6, 1.0, 0.01);
                level.sendParticles(ParticleTypes.LAVA, getX(), getY() + 1.5, getZ(), 1, 0.8, 0.5, 0.8, 0);
            }
            if (timer % 10 == 0) level.playSound(null, blockPosition(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 4.0F, 0.5F);
        }
        if (timer == 30) {                    // se abre de golpe
            level.playSound(null, blockPosition(), SoundEvents.BASALT_BREAK, SoundSource.HOSTILE, 3.0F, 0.5F);
            level.sendParticles(ParticleTypes.WHITE_ASH, getX(), getY() + 1.5, getZ(), 200, 3.0, 1.5, 3.0, 0.05);
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY() + 1.0, getZ(), 30, 2.0, 0.5, 2.0, 0.02);
        }
        if (timer == 54) {                    // ruge alzada
            level.playSound(null, blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 6.0F, 0.45F);
            Vec3 m = mouthPos();
            level.sendParticles(ParticleTypes.FLAME, m.x, m.y + 1, m.z, 40, 0.6, 0.6, 0.6, 0.08);
        }
        if (timer == 80) {                    // pisotón: aparta a todos, sin daño
            level.playSound(null, blockPosition(), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 3.0F, 0.5F);
            for (int i = 0; i < 36; i++) {
                double a = Math.PI * 2 * i / 36;
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BASALT.defaultBlockState()),
                        getX() + Math.cos(a) * 3, getY() + 0.1, getZ() + Math.sin(a) * 3, 4, 0.3, 0.05, 0.3, 0.2);
            }
            for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(10, 2, 10), q -> !q.isSpectator())) {
                Vec3 away = p.position().subtract(position()).multiply(1, 0, 1).normalize();
                p.push(away.x * 1.1, 0.45, away.z * 1.1);
                p.hurtMarked = true;
            }
        }
        if (timer == 91) {                    // resopla
            Vec3 n = position().add(forward().scale(4.2)).add(0, 1.6, 0);
            Vec3 f = forward();
            level.sendParticles(ParticleTypes.LARGE_SMOKE, n.x, n.y, n.z, 0, f.x, 0.2, f.z, 0.25);
            level.sendParticles(ParticleTypes.SMOKE, n.x, n.y, n.z, 12, 0.3, 0.1, 0.3, 0.05);
            level.playSound(null, blockPosition(), SoundEvents.RAVAGER_STEP, SoundSource.HOSTILE, 2.0F, 0.5F);
        }
        if (timer > 80 && target != null) turnTo(target.getX() - getX(), target.getZ() - getZ(), 4);
        if (timer >= INTRO_TIME) {
            setIntro(false);
            setPhase(STALK);
        }
    }

    // ---------- Lógica ----------

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (!(level() instanceof ServerLevel level)) return;
        timer++;
        if (stompCooldown > 0) stompCooldown--;
        if (hintCooldown > 0) hintCooldown--;
        ServerPlayer target = nearest(level);

        switch (phase()) {
            case INTRO -> introTick(level, target);
            case STALK -> stalk(level, target);
            case INHALE -> inhale(level, target);
            case FIRE -> fire(level);
            case STUNNED -> {
                if (timer % 10 == 0) {
                    Vec3 h = position().add(forward().scale(3.0)).add(0, 1.4, 0);
                    level.sendParticles(ParticleTypes.LARGE_SMOKE, h.x, h.y, h.z, 3, 0.3, 0.2, 0.3, 0.02);
                }
                for (int k = 0; k < 3; k++) {
                    double a = timer * 0.35 + k * Math.PI * 2 / 3;
                    Vec3 h = position().add(forward().scale(3.0));
                    level.sendParticles(ParticleTypes.CRIT, h.x + Math.cos(a), h.y + 2.0, h.z + Math.sin(a), 1, 0, 0, 0, 0);
                }
                if (timer >= STUN_TIME) setPhase(RECOVER);
            }
            case RECOVER -> {
                // Se levanta: patas delanteras, traseras y se sacude como un perro (animación "get_up")
                if (timer == 8) level.playSound(null, blockPosition(), SoundEvents.RAVAGER_STUNNED, SoundSource.HOSTILE, 2.0F, 0.8F);
                if (timer == 14 || timer == 21) level.playSound(null, blockPosition(), SoundEvents.RAVAGER_STEP, SoundSource.HOSTILE, 2.5F, 0.6F);
                if (timer >= 22 && timer <= 31 && timer % 2 == 0) {
                    level.sendParticles(ParticleTypes.WHITE_ASH, getX(), getY() + 2.0, getZ(), 40, 1.8, 0.8, 1.8, 0.05);
                    level.sendParticles(ParticleTypes.ASH, getX(), getY() + 2.0, getZ(), 20, 1.5, 0.6, 1.5, 0.03);
                }
                if (timer == 22) level.playSound(null, blockPosition(), SoundEvents.BASALT_STEP, SoundSource.HOSTILE, 2.0F, 0.6F);
                if (timer == 33) {
                    Vec3 n = position().add(forward().scale(4.2)).add(0, 1.6, 0);
                    level.sendParticles(ParticleTypes.LARGE_SMOKE, n.x, n.y, n.z, 0, forward().x, 0.2, forward().z, 0.25);
                }
                if (target != null && timer > 24) turnTo(target.getX() - getX(), target.getZ() - getZ(), 5);
                if (timer >= RECOVER_TIME) setPhase(STALK);
            }
            case FIRE_END -> {
                // Cierra la boca, sacude la cabeza y echa humo (animación "fire_end")
                if (timer == 6) {
                    Vec3 n = position().add(forward().scale(4.2)).add(0, 1.4, 0);
                    level.sendParticles(ParticleTypes.LARGE_SMOKE, n.x, n.y, n.z, 8, 0.3, 0.2, 0.3, 0.03);
                }
                if (timer >= FIRE_END_TIME) setPhase(STALK);
            }
            case CURL -> {
                if (timer == 1 && stage() >= 3 && extraRolls == 0 && random.nextInt(2) == 0) extraRolls = 1;
                if (target != null) turnTo(target.getX() - getX(), target.getZ() - getZ(), 12);
                if (timer == 1) level.playSound(null, blockPosition(), SoundEvents.IRON_GOLEM_REPAIR, SoundSource.HOSTILE, 2.0F, 0.5F);
                // Aviso: una línea de polvo en el suelo marca hacia dónde va a salir rodando
                if (timer % 2 == 0) pathLine(level, target != null ? new Vec3(target.getX() - getX(), 0, target.getZ() - getZ()).normalize() : forward(), 22);
                if (timer >= CURL_TIME) {
                    rollDir = target != null ? new Vec3(target.getX() - getX(), 0, target.getZ() - getZ()).normalize() : forward();
                    setPhase(ROLLING);
                }
            }
            case ROLLING -> roll(level);
            case UNCURL -> {
                if (timer >= UNCURL_TIME) {
                    if (extraRolls > 0) { extraRolls--; setPhase(CURL); }
                    else setPhase(STALK);
                }
            }
            case ROAR -> {
                if (timer == 2) level.playSound(null, blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 4.0F, 0.5F);
                if (timer == 21) { shockwave(level, 4.0, 3.0F, 0.4); summonHatchlings(level); }
                if (timer >= ROAR_TIME) setPhase(STALK);
            }
            case RAGE -> rageTick(level, target);
            case FISSURE -> fissureTick(level, target);
            case STOMP -> {
                if (timer == 7) {
                    shockwave(level, 5.0, 6.0F, 0.7);
                    if (stage() >= 3) Shockwaves.spawn(level, position(), 0.45, 13.0, scaledDamage(5.0F), 0.5, Shockwaves.ASH, this);
                    shake(1.6F, 10);
                }
                if (timer >= STOMP_TIME) setPhase(STALK);
            }
            default -> setPhase(STALK);
        }
        if (stage() >= 3 && !inIntro() && tickCount % 5 == 0) ashStorm(level);
    }

    private void stalk(ServerLevel level, @Nullable ServerPlayer target) {
        if (target == null) return;
        double dist = distanceTo(target);
        getLookControl().setLookAt(target, 20, 20);
        if (dist > 5.5) {
            if (timer % 10 == 1) getNavigation().moveTo(target, 1.0);
        } else {
            getNavigation().stop();
            turnTo(target.getX() - getX(), target.getZ() - getZ(), 8);
            if (stompCooldown <= 0) { stompCooldown = 60; setPhase(stage() >= 2 && random.nextBoolean() ? FISSURE : STOMP); return; }
        }
        int decide = enraged ? 80 : 120;
        if (timer >= decide) {
            double r = random.nextDouble();
            double pRoll = enraged ? 0.5 : 0.32;
            int alive = hatchlingCount(level);
            if (stage() >= 2 && r > 0.8) setPhase(FISSURE);
            else if (r < pRoll) setPhase(CURL);
            else if (r < pRoll + 0.18 && alive < MAX_HATCHLINGS) setPhase(ROAR);
            else setPhase(INHALE);
        }
    }

    private void inhale(ServerLevel level, @Nullable ServerPlayer target) {
        if (target != null && timer < 20) turnTo(target.getX() - getX(), target.getZ() - getZ(), 6);
        if (timer == 1) {
            level.playSound(null, blockPosition(), SoundEvents.GHAST_WARN, SoundSource.HOSTILE, 3.0F, 0.4F);
            templeData().ifPresent(d -> TempleService.actionbar(level, d,
                    Component.literal("¡Está inhalando! ¡Lanzadle bombas a la boca!").withStyle(ChatFormatting.YELLOW)));
        }
        Vec3 mouth = mouthPos();
        Vec3 fwd = forward();
        if (timer > 8) {
            // Aspira: arrastra bombas y empuja un poco a los jugadores hacia la boca
            for (AshBomb bomb : level.getEntitiesOfClass(AshBomb.class, getBoundingBox().inflate(13), b -> !b.isSwallowed())) {
                Vec3 to = bomb.position().subtract(mouth);
                double d = to.length();
                if (d < 2.6) { bomb.swallow(this); continue; }
                if (d < 13 && to.normalize().dot(fwd) > 0.35) bomb.pull(mouth, 0.16);
            }
            for (ServerPlayer p : targets(level)) {
                Vec3 to = p.position().subtract(mouth);
                double d = to.length();
                boolean vortex = stage() >= 3;
                if (d > 1.5 && d < (vortex ? 14 : 10) && to.normalize().dot(fwd) > (vortex ? 0.15 : 0.5)) {
                    Vec3 pull = to.normalize().scale(vortex ? -0.11 : -0.045);
                    p.push(pull.x, 0, pull.z);
                    p.hurtMarked = true;
                }
            }
            // Tormenta (fase 3): remolino de ceniza que gira hacia la boca
            if (stage() >= 3) {
                Vec3 side = new Vec3(-fwd.z, 0, fwd.x);
                for (int i = 0; i < 6; i++) {
                    double a = timer * 0.4 + i * Math.PI / 3;
                    double rr = 3 + (i % 3) * 3.5;
                    Vec3 from = mouth.add(fwd.scale(rr + 1)).add(side.scale(Math.cos(a) * rr * 0.6)).add(0, Math.sin(a) * 1.5 - 0.5, 0);
                    Vec3 v = mouth.subtract(from).scale(0.1).add(side.scale(-Math.sin(a) * 0.2));
                    Fx.spray(level, ParticleTypes.WHITE_ASH, from, v, 1.0);
                    Fx.spray(level, ParticleTypes.LARGE_SMOKE, from, v, 0.6);
                }
            }
            // Partículas de ceniza entrando en la boca
            for (int i = 0; i < 4; i++) {
                double a = (random.nextDouble() - 0.5) * 1.6;
                Vec3 side = new Vec3(-fwd.z, 0, fwd.x);
                Vec3 from = mouth.add(fwd.scale(4 + random.nextDouble() * 5)).add(side.scale(a * 4)).add(0, random.nextDouble() * 2 - 1.5, 0);
                Vec3 v = mouth.subtract(from).scale(0.12);
                level.sendParticles(ParticleTypes.WHITE_ASH, from.x, from.y, from.z, 0, v.x, v.y, v.z, 1.0);
                level.sendParticles(ParticleTypes.SMOKE, from.x, from.y, from.z, 0, v.x, v.y, v.z, 1.0);
            }
            if (timer % 12 == 0) level.playSound(null, blockPosition(), SoundEvents.BLAZE_AMBIENT, SoundSource.HOSTILE, 2.0F, 0.4F);
        }
        if (timer >= INHALE_TIME) setPhase(FIRE);
    }

    /** Lo llama la bomba cuando explota dentro de la boca. */
    public void onBombSwallowed(AshBomb bomb) {
        if (!(level() instanceof ServerLevel level) || phase() != INHALE && phase() != FIRE) return;
        bombHits++;
        int needed = 1 + scaledPlayers() / 12;
        if (bombHits >= needed) {
            setPhase(STUNNED);
            level.playSound(null, blockPosition(), SoundEvents.RAVAGER_STUNNED, SoundSource.HOSTILE, 4.0F, 0.6F);
            templeData().ifPresent(d -> TempleService.actionbar(level, d,
                    Component.literal("¡La Bestia está aturdida! ¡Atacad!").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)));
        } else {
            templeData().ifPresent(d -> TempleService.actionbar(level, d,
                    Component.literal("Bombas tragadas: " + bombHits + "/" + needed).withStyle(ChatFormatting.GOLD)));
        }
    }

    private void fire(ServerLevel level) {
        if (timer == 1) level.playSound(null, blockPosition(), SoundEvents.BLAZE_AMBIENT, SoundSource.HOSTILE, 2.5F, 0.4F);
        if (timer < FIRE_WINDUP) return;            // coge aire y lanza la cabeza (animación "pre_fire")
        Vec3 fwd = forward();
        double sway = Math.toRadians(12) * Math.sin(Math.PI * 2 * timer / 32.0);   // la cabeza oscila al escupir
        Vec3 dir = new Vec3(fwd.x * Math.cos(sway) - fwd.z * Math.sin(sway), -0.08, fwd.x * Math.sin(sway) + fwd.z * Math.cos(sway)).normalize();
        Vec3 m = position().add(0, FIRE_UP, 0).add(fwd.scale(FIRE_FWD));
        for (int i = 0; i < 7; i++) {
            Vec3 v = dir.add((random.nextDouble() - 0.5) * 0.35, random.nextDouble() * 0.12, (random.nextDouble() - 0.5) * 0.35);
            level.sendParticles(ParticleTypes.FLAME, m.x, m.y, m.z, 0, v.x, v.y, v.z, 0.6 + random.nextDouble() * 0.3);
        }
        if (timer % 2 == 0) level.sendParticles(ParticleTypes.LARGE_SMOKE, m.x, m.y, m.z, 0, dir.x, 0.15, dir.z, 0.35);
        if (timer % 8 == 0) level.playSound(null, blockPosition(), SoundEvents.FIRE_AMBIENT, SoundSource.HOSTILE, 3.0F, 0.5F);
        if (timer == FIRE_WINDUP) level.playSound(null, blockPosition(), SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 3.0F, 0.4F);
        if (timer % 4 == 0) {
            for (ServerPlayer p : targets(level)) {
                Vec3 to = p.position().add(0, 0.8, 0).subtract(m);
                double d = to.length();
                if (d > (enraged ? 12 : 10) || d < 0.01) continue;
                if (Math.acos(Math.max(-1, Math.min(1, to.normalize().dot(fwd)))) > Math.toRadians(32)) continue;
                HitResult hit = level.clip(new ClipContext(m, p.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
                if (hit.getType() != HitResult.Type.MISS) continue;
                p.hurt(damageSources().mobAttack(this), scaledDamage(2.5F));
                p.setSecondsOnFire(4);
            }
        }
        if (timer >= FIRE_WINDUP + (enraged ? FIRE_TIME + 16 : FIRE_TIME)) setPhase(FIRE_END);
    }

    private void roll(ServerLevel level) {
        double speed = (enraged ? 0.85 : 0.7) * (rollBoost > 0 ? 1.45 : 1.0);
        if (rollBoost > 0) rollBoost--;
        Vec3 v = getDeltaMovement();
        setDeltaMovement(rollDir.x * speed, v.y, rollDir.z * speed);
        turnTo(rollDir.x, rollDir.z, 30);

        if (timer % 2 == 0) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BASALT.defaultBlockState()),
                    getX(), getY() + 0.2, getZ(), 6, 1.0, 0.1, 1.0, 0.1);
        }
        if (timer % 6 == 0) level.playSound(null, blockPosition(), SoundEvents.BASALT_STEP, SoundSource.HOSTILE, 2.0F, 0.5F);

        // Arrolla a los jugadores
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(0.6), q -> !q.isSpectator() && !q.isCreative())) {
            Integer last = rollHitCooldown.get(p.getUUID());
            if (last != null && tickCount - last < 15) continue;
            rollHitCooldown.put(p.getUUID(), tickCount);
            p.hurt(damageSources().mobAttack(this), scaledDamage(10.0F));
            Vec3 away = p.position().subtract(position()).multiply(1, 0, 1).normalize();
            p.push(away.x * 1.6 + rollDir.x * 0.6, 0.55, away.z * 1.6 + rollDir.z * 0.6);
            p.hurtMarked = true;
        }
        // Rebota como una bola: contra las paredes, las cuñas y los rebotadores de piedra
        if (horizontalCollision && timer > 3 && tickCount - lastBounce > 3) bounce(level);
        if (bounces > (enraged ? 9 : 7) || timer >= ROLL_TIME) {
            setDeltaMovement(getDeltaMovement().multiply(0.2, 1, 0.2));
            setPhase(UNCURL);
        }
    }

    /**
     * Rebote: busca alrededor qué la ha parado (prueba 16 direcciones a la altura de su cuerpo) y refleja la
     * dirección sobre esa pared. Si es un rebotador de piedra, sale despedida más rápido. A veces se tuerce
     * un poco hacia un jugador para seguir siendo peligrosa.
     */
    private void bounce(ServerLevel level) {
        lastBounce = tickCount;
        bounces++;
        double reach = getBbWidth() / 2 + 0.8;
        Vec3 normal = Vec3.ZERO;
        BlockPos bumper = null;
        for (int i = 0; i < 16; i++) {
            double a = Math.PI * 2 * i / 16;
            Vec3 dir = new Vec3(Math.cos(a), 0, Math.sin(a));
            for (double h : new double[]{0.5, 1.5, 2.5}) {
                BlockPos bp = BlockPos.containing(getX() + dir.x * reach, getY() + h, getZ() + dir.z * reach);
                var st = level.getBlockState(bp);
                if (st.isAir() || st.getCollisionShape(level, bp).isEmpty()) continue;
                normal = normal.subtract(dir);
                if (st.getBlock() instanceof com.sugar.block.StoneBumperBlock) bumper = bp;
                break;
            }
        }
        if (normal.lengthSqr() < 1.0E-4) normal = rollDir.scale(-1);
        normal = normal.normalize();
        Vec3 d = rollDir.subtract(normal.scale(2 * rollDir.dot(normal)));
        if (d.dot(normal) < 0.25) d = d.add(normal.scale(0.25 - d.dot(normal)));
        ServerPlayer next = random.nextFloat() < 0.35 ? randomTarget(level) : null;
        if (next != null) {
            Vec3 toward = new Vec3(next.getX() - getX(), 0, next.getZ() - getZ()).normalize();
            if (toward.dot(normal) > 0) d = d.normalize().add(toward.scale(0.6));
        }
        double jitter = (random.nextDouble() - 0.5) * 0.25;
        d = new Vec3(d.x, 0, d.z).normalize();
        rollDir = new Vec3(d.x * Math.cos(jitter) - d.z * Math.sin(jitter), 0, d.x * Math.sin(jitter) + d.z * Math.cos(jitter)).normalize();
        if (bounces == 1) firstBounce = rollDir;
        pathLine(level, rollDir, 14);   // tras cada rebote se ve un instante la nueva dirección
        setPos(getX() + normal.x * 0.3, getY(), getZ() + normal.z * 0.3);

        if (bumper != null) {
            com.sugar.block.StoneBumperBlock.bump(level, bumper, bounces);
            rollBoost = 20;
            setDeltaMovement(rollDir.scale(1.1).add(0, 0.2, 0));
            shake(0.8F, 8);
        } else {
            level.playSound(null, blockPosition(), SoundEvents.STONE_BREAK, SoundSource.HOSTILE, 2.5F, 0.5F);
            level.playSound(null, blockPosition(), SoundEvents.NOTE_BLOCK_BASEDRUM.value(), SoundSource.HOSTILE, 3.0F, 0.6F + bounces * 0.08F);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE.defaultBlockState()),
                    getX() - normal.x * reach, getY() + 1.5, getZ() - normal.z * reach, 30, 0.6, 0.8, 0.6, 0.15);
            shake(stage() >= 2 ? 1.8F : 1.0F, 10);
            if (stage() >= 2 && bounces % 2 == 0) {
                // Los golpes fuertes contra la pared sueltan rocas del techo
                int n = 2 + scaledPlayers() / 12;
                for (int i = 0; i < n; i++) {
                    double a = random.nextDouble() * Math.PI * 2, dd = 1.5 + random.nextDouble() * 5;
                    rockFromCeiling(level, getX() + Math.cos(a) * dd + normal.x * 3, getZ() + Math.sin(a) * dd + normal.z * 3, scaledDamage(7.0F));
                }
            }
            setDeltaMovement(rollDir.scale(0.4).add(0, 0.2, 0));
        }
    }

    /** Línea de aviso a ras de suelo desde la Bestia en una dirección; se corta al llegar a una pared. */
    private void pathLine(ServerLevel level, Vec3 dir, int length) {
        for (double d = getBbWidth() / 2; d < length; d += 0.75) {
            double x = getX() + dir.x * d, z = getZ() + dir.z * d;
            BlockPos bp = BlockPos.containing(x, getY() + 0.5, z);
            if (!level.getBlockState(bp).getCollisionShape(level, bp).isEmpty()) break;
            level.sendParticles(ParticleTypes.CLOUD, x, getY() + 0.15, z, 1, 0.05, 0, 0.05, 0);
            if (((int) (d * 4)) % 6 == 0) level.sendParticles(ParticleTypes.CRIT, x, getY() + 0.3, z, 1, 0.1, 0, 0.1, 0);
        }
    }

    @Nullable
    private ServerPlayer randomTarget(ServerLevel level) {
        List<ServerPlayer> list = targets(level);
        return list.isEmpty() ? null : list.get(random.nextInt(list.size()));
    }

    private void shockwave(ServerLevel level, double radius, float damage, double lift) {
        level.playSound(null, blockPosition(), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 2.0F, 0.5F);
        for (int i = 0; i < 24; i++) {
            double a = Math.PI * 2 * i / 24;
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BASALT.defaultBlockState()),
                    getX() + Math.cos(a) * radius * 0.7, getY() + 0.1, getZ() + Math.sin(a) * radius * 0.7, 4, 0.3, 0.05, 0.3, 0.15);
        }
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(radius, 1, radius), q -> !q.isSpectator() && !q.isCreative())) {
            if (!p.onGround()) continue;           // saltar lo esquiva
            p.hurt(damageSources().mobAttack(this), scaledDamage(damage));
            Vec3 away = p.position().subtract(position()).multiply(1, 0, 1).normalize();
            p.push(away.x * 0.8, lift, away.z * 0.8);
            p.hurtMarked = true;
        }
    }

    private int hatchlingCount(ServerLevel level) {
        return level.getEntitiesOfClass(AshHatchling.class, getBoundingBox().inflate(48)).size();
    }

    private void summonHatchlings(ServerLevel level) {
        int count = Math.min(MAX_HATCHLINGS - hatchlingCount(level), 2 + scaledPlayers() / 8);
        if (count <= 0) return;
        List<BlockPos> spots = new ArrayList<>();
        {
            for (int i = 0; i < 6; i++) {
                double a = Math.PI * 2 * i / 6;
                spots.add(BlockPos.containing(getX() + Math.cos(a) * 6, getY() - 1, getZ() + Math.sin(a) * 6));
            }
        }
        Collections.shuffle(spots);
        for (int i = 0; i < count; i++) {
            BlockPos s = spots.get(i % spots.size()).above();
            AshHatchling h = ModEntities.ASH_HATCHLING.get().create(level);
            if (h == null) continue;
            h.moveTo(s.getX() + 0.5, s.getY(), s.getZ() + 0.5, random.nextFloat() * 360, 0);
            h.finalizeSpawn(level, level.getCurrentDifficultyAt(s), MobSpawnType.MOB_SUMMONED, null, null);
            level.addFreshEntity(h);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE.defaultBlockState()), s.getX() + 0.5, s.getY() + 0.2, s.getZ() + 0.5, 12, 0.3, 0.2, 0.3, 0.1);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, s.getX() + 0.5, s.getY() + 0.5, s.getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0.02);
        }
    }

    private void enrage(ServerLevel level) {
        enraged = true;
        level.playSound(null, blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 5.0F, 0.4F);
        for (int i = 0; i < 6 + scaledPlayers() / 6; i++) {
            double a = random.nextDouble() * Math.PI * 2, d = 4 + random.nextDouble() * 12;
            rockFromCeiling(level, getX() + Math.cos(a) * d, getZ() + Math.sin(a) * d, scaledDamage(6.0F));
        }
        templeData().ifPresent(d -> TempleService.actionbar(level, d,
                Component.literal("¡La cueva se derrumba!").withStyle(ChatFormatting.RED, ChatFormatting.BOLD)));
    }

    // ---------- Cambios de fase ----------

    /**
     * Fase 2: se alza rugiendo, onda de ceniza y desde ahora sus pisotones abren grietas de lava.
     * Fase 3: tormenta de ceniza; su inhalación se vuelve un remolino y sus pisotones lanzan ondas.
     */
    @Override
    protected void onStageChange(ServerLevel level, int newStage) {
        rageStage = newStage;
        stageLock = RAGE_TIME + 10;
        getNavigation().stop();
        setDeltaMovement(Vec3.ZERO);
        extraRolls = 0;
        setPhase(RAGE);
    }

    private void rageTick(ServerLevel level, @Nullable ServerPlayer target) {
        if (target != null && timer < 14) turnTo(target.getX() - getX(), target.getZ() - getZ(), 8);
        if (timer == 2) level.playSound(null, blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 6.0F, 0.4F);
        if (timer == 21) {
            shake(rageStage >= 3 ? 3.8F : 3.0F, 36);
            Shockwaves.spawn(level, position(), 0.5, 18.0, scaledDamage(4.0F), 0.6, Shockwaves.ASH, this);
            Fx.particles(level, ParticleTypes.WHITE_ASH, getX(), getY() + 2, getZ(), 200, 4, 2, 4, 0.1);
            Fx.particles(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BASALT.defaultBlockState()), getX(), getY() + 0.2, getZ(), 80, 3, 0.1, 3, 0.2);
            level.playSound(null, blockPosition(), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 4.0F, 0.5F);
            if (rageStage >= 3) {
                announceStage(Component.literal("¡Tormenta de ceniza! Su aliento os arrastra").withStyle(ChatFormatting.GRAY));
                enrage(level);
            } else {
                announceStage(Component.literal("¡Cada pisotón agrieta la piedra!").withStyle(ChatFormatting.GOLD));
            }
        }
        if (timer > 21 && timer < 45 && timer % 4 == 0) {
            for (int i = 0; i < 3; i++) {
                double a = random.nextDouble() * Math.PI * 2, d = 3 + random.nextDouble() * 10;
                Fx.particles(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE.defaultBlockState()), getX() + Math.cos(a) * d, getY() + 0.2, getZ() + Math.sin(a) * d, 6, 0.3, 0.1, 0.3, 0.1);
            }
        }
        if (timer >= RAGE_TIME) setPhase(STALK);
    }

    /** Grietas: pisa fuerte, la piedra se resquebraja en líneas y al poco revientan en esquirlas. */
    private void fissureTick(ServerLevel level, @Nullable ServerPlayer target) {
        if (target != null && timer < FISSURE_CRACK) turnTo(target.getX() - getX(), target.getZ() - getZ(), 10);
        double len = stage() >= 3 ? 16 : 13;
        if (timer == FISSURE_CRACK) {
            fissures.clear();
            shockwave(level, 4.0, 5.0F, 0.6);
            shake(1.8F, 12);
            level.playSound(null, blockPosition(), SoundEvents.DEEPSLATE_BREAK, SoundSource.HOSTILE, 3.0F, 0.5F);
            List<ServerPlayer> players = new ArrayList<>(targets(level));
            Collections.shuffle(players);
            int n = 3 + stage();
            for (int i = 0; i < n; i++) {
                Vec3 dir;
                if (i < players.size()) dir = new Vec3(players.get(i).getX() - getX(), 0, players.get(i).getZ() - getZ());
                else { double a = random.nextDouble() * Math.PI * 2; dir = new Vec3(Math.cos(a), 0, Math.sin(a)); }
                if (dir.lengthSqr() < 0.01) dir = forward();
                fissures.add(new Vec3[]{position().add(0, 0.1, 0), dir.normalize()});
            }
        }
        // Las grietas avanzan desde las patas (aviso) y luego revientan a la vez
        if (timer > FISSURE_CRACK && timer < FISSURE_BURST && timer % 2 == 0) {
            double reach = len * Math.min(1.0, (timer - FISSURE_CRACK) / 12.0);
            for (Vec3[] f : fissures) {
                Fx.line(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BASALT.defaultBlockState()), f[0].add(f[1].scale(2)), f[0].add(f[1].scale(reach)), 1.0, 0.1);
                if (timer > FISSURE_BURST - 10) Fx.line(level, ParticleTypes.SMOKE, f[0].add(f[1].scale(2)), f[0].add(f[1].scale(reach)), 1.5, 0.1);
            }
            if (timer % 6 == 0) level.playSound(null, blockPosition(), SoundEvents.BASALT_BREAK, SoundSource.HOSTILE, 2.0F, 0.6F);
        }
        if (timer == FISSURE_BURST) {
            level.playSound(null, blockPosition(), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 3.0F, 0.6F);
            shake(2.0F, 14);
            for (Vec3[] f : fissures) {
                for (double t = 2; t <= len; t += 1.0) {
                    Vec3 p = f[0].add(f[1].scale(t));
                    Fx.particles(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE.defaultBlockState()), p.x, p.y + 0.3, p.z, 8, 0.2, 0.6, 0.2, 0.3);
                    Fx.particles(level, ParticleTypes.CLOUD, p.x, p.y + 0.4, p.z, 1, 0.1, 0.3, 0.1, 0.02);
                }
            }
            for (ServerPlayer p : targets(level)) {
                for (Vec3[] f : fissures) {
                    Vec3 rel = p.position().subtract(f[0]);
                    double along = rel.x * f[1].x + rel.z * f[1].z;
                    if (along < 1.5 || along > len + 0.5 || Math.abs(rel.y) > 1.5) continue;
                    double across = Math.abs(rel.x * f[1].z - rel.z * f[1].x);
                    if (across > 1.1) continue;
                    p.hurt(damageSources().mobAttack(this), scaledDamage(8.0F));
                    p.push(0, 0.9, 0);
                    p.hurtMarked = true;
                    break;
                }
            }
        }
        if (timer >= FISSURE_TIME) setPhase(STALK);
    }

    /** Fase 3: la ceniza cae por toda la cueva. */
    private void ashStorm(ServerLevel level) {
        for (ServerPlayer p : targets(level)) {
            Fx.particles(level, ParticleTypes.WHITE_ASH, p.getX(), p.getY() + 3, p.getZ(), 12, 6, 3, 6, 0.02);
            if (random.nextInt(3) == 0) Fx.particles(level, ParticleTypes.ASH, p.getX(), p.getY() + 3, p.getZ(), 8, 6, 3, 6, 0.01);
        }
    }

    private void rockFromCeiling(ServerLevel level, double x, double z, float damage) {
        BlockPos base = BlockPos.containing(x, getY(), z);
        int y = base.getY() + 2;
        for (int i = 2; i <= 16; i++) {
            if (!level.getBlockState(base.above(i)).isAir()) break;
            y = base.getY() + i;
        }
        FallingRock.spawn(level, x, y, z, damage);
    }

    // ---------- Daño ----------

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide) return false;
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurt(source, amount);
        if (inIntro()) return false;
        int p = phase();
        if (p == ROLLING || p == CURL) {
            if (source.getEntity() instanceof ServerPlayer) level().playSound(null, blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 0.8F, 1.4F);
            return false;
        }
        if (p == STUNNED || p == RECOVER) return super.hurt(source, amount);
        if (source.getEntity() instanceof ServerPlayer player && hintCooldown == 0 && !source.is(DamageTypeTags.IS_EXPLOSION)) {
            hintCooldown = 60;
            player.displayClientMessage(Component.literal("Su coraza es muy dura... ¡Métele una bomba en la boca cuando inhale!")
                    .withStyle(ChatFormatting.RED), true);
        }
        return super.hurt(source, amount * 0.2F);
    }

    @Override
    public void die(DamageSource source) {
        if (level() instanceof ServerLevel level) {
            templeData().ifPresent(d -> {
                for (BlockPos c : TempleService.positionsOf(level, d, MagmaVentBlock.class)) MagmaVentBlock.setErupting(level, c, false);   // por si quedaba alguno
            });
            for (AshHatchling h : level.getEntitiesOfClass(AshHatchling.class, new AABB(blockPosition()).inflate(64))) h.crumble();
        }
        super.die(source);
    }

    @Override
    protected void tickDeath() {
        deathTime++;
        if (!(level() instanceof ServerLevel sl)) return;
        BlockPos here = blockPosition();
        if (deathTime == 1) sl.playSound(null, here, SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 5.0F, 0.35F);
        if (deathTime <= 32 && deathTime % 4 == 0) {
            Vec3 p = position().add((random.nextDouble() - 0.5) * 3, 1 + random.nextDouble() * 2, (random.nextDouble() - 0.5) * 3);
            sl.sendParticles(ParticleTypes.LAVA, p.x, p.y, p.z, 5, 0.4, 0.4, 0.4, 0.0);
            sl.sendParticles(ParticleTypes.WHITE_ASH, p.x, p.y, p.z, 30, 0.6, 0.6, 0.6, 0.02);
        }
        if (deathTime == 55) {
            sl.playSound(null, here, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 3.0F, 0.5F);
            sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BLACKSTONE.defaultBlockState()), getX(), getY() + 0.5, getZ(), 80, 2.0, 0.4, 2.0, 0.15);
        }
        if (deathTime >= 60 && deathTime % 2 == 0) {
            for (int i = 0; i < 3; i++) {
                Vec3 p = position().add((random.nextDouble() - 0.5) * 4, random.nextDouble() * 2, (random.nextDouble() - 0.5) * 4);
                sl.sendParticles(ParticleTypes.ASH, p.x, p.y, p.z, 20, 0.5, 0.5, 0.5, 0.02);
                sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BASALT.defaultBlockState()), p.x, p.y, p.z, 6, 0.4, 0.3, 0.4, 0.05);
            }
        }
        if (deathTime >= 80) {
            sl.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1, getZ(), 60, 2.0, 1.0, 2.0, 0.05);
            sl.playSound(null, here, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 4.0F, 0.7F);
            sl.broadcastEntityEvent(this, (byte) 60);
            remove(RemovalReason.KILLED);
        }
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.RAVAGER_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.RAVAGER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.RAVAGER_DEATH;
    }

    @Override
    protected float getSoundVolume() {
        return 3.0F;
    }

    @Override
    public float getVoicePitch() {
        return 0.5F;
    }

    // ---------- Guardado ----------

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Enraged", enraged);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        enraged = tag.getBoolean("Enraged");
        setPhase(STALK);
    }

    // ---------- Animaciones ----------

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 6, state -> {
            if (isDeadOrDying()) return state.setAndContinue(A_DEATH);
            return switch (phase()) {
                case INTRO -> state.setAndContinue(A_INTRO);
                case INHALE -> state.setAndContinue(A_INHALE);
                case FIRE -> state.setAndContinue(A_FIRE);
                case FIRE_END -> state.setAndContinue(A_FIRE_END);
                case RECOVER -> state.setAndContinue(A_GET_UP);
                case STUNNED -> state.setAndContinue(A_STUN);
                case CURL -> state.setAndContinue(A_CURL);
                case ROLLING -> state.setAndContinue(A_ROLL);
                case UNCURL -> state.setAndContinue(A_UNCURL);
                case ROAR -> state.setAndContinue(A_ROAR);
                case STOMP -> state.setAndContinue(A_STOMP);
                case FISSURE -> state.setAndContinue(A_FISSURE);
                case RAGE -> state.setAndContinue(A_RAGE);
                default -> state.setAndContinue(state.isMoving() ? A_WALK : A_IDLE);
            };
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
