package vanita.client.impl.util.render;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEgg;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownExperienceBottle;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.ExperienceBottleItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.function.Predicate;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Steps a projectile tick by tick the way the game does (move, collide, drag, gravity), for Trajectories. Ported from
 * Mio's ProjectileTrajectorySimulator.
 */
public final class TrajectorySimulator {
    /** Which projectiles are traced. */
    public record Targets(boolean bow, boolean crossbow, boolean trident, boolean pearls, boolean exp, boolean others) {
        public boolean item(Item item) {
            if (item instanceof BowItem) return bow;
            if (item instanceof CrossbowItem) return crossbow;
            if (item instanceof TridentItem) return trident;
            if (item instanceof EnderpearlItem) return pearls;
            if (item instanceof ExperienceBottleItem) return exp;
            return (item instanceof FishingRodItem || item instanceof ThrowablePotionItem || item instanceof SnowballItem
                    || item instanceof EggItem) && others;
        }
    }

    private static final HitResult LIMIT = new HitResult(Vec3.ZERO) {
        @Override
        public Type getType() {
            return Type.MISS;
        }
    };

    private final BlockPos.MutableBlockPos fluidPosition = new BlockPos.MutableBlockPos();
    private Vec3 segmentStart = Vec3.ZERO;
    private Vec3 segmentEnd = Vec3.ZERO;
    private Entity source;
    private Entity ignored;
    public final Vector3d position = new Vector3d();
    private final Vector3d velocity = new Vector3d();
    private double gravity;
    private double airDrag;
    private double waterDrag;

    /** A projectile already flying: its position, motion and the drag and gravity of its kind. */
    public boolean fromProjectile(Entity entity, float partialTick) {
        if (!(entity instanceof Projectile projectile)) return false;
        Vec3 motion = entity.getDeltaMovement();
        if (motion.lengthSqr() < 1.0e-10 || !finite(motion)) return false;
        ClientLevel level = MC.level;
        if (level == null || !level.noCollision(entity, entity.getBoundingBox().deflate(1.0e-4))) return false;
        Vec3 start = entity.getPosition(partialTick);
        position.set(start.x, start.y, start.z);
        velocity.set(motion.x, motion.y, motion.z);
        source = entity;
        ignored = projectile.getOwner();
        airDrag = 0.99;
        if (entity instanceof ThrownTrident) {
            gravity = 0.05;
            waterDrag = 0.99;
        } else if (entity instanceof AbstractArrow) {
            gravity = 0.05;
            waterDrag = 0.6;
        } else if (entity instanceof ThrownExperienceBottle) {
            gravity = 0.07;
            waterDrag = 0.8;
        } else if (entity instanceof ThrownEnderpearl || entity instanceof Snowball || entity instanceof ThrownEgg) {
            gravity = 0.03;
            waterDrag = 0.8;
        } else if (entity instanceof FireworkRocketEntity) {
            gravity = 0;
            airDrag = 1.0;
            waterDrag = 1.0;
        } else if (entity instanceof FishingHook) {
            gravity = 0.03;
            airDrag = 0.92;
            waterDrag = 0;
        } else if (entity instanceof ThrowableProjectile) {
            gravity = 0.05;
            waterDrag = 0.8;
        } else if (entity instanceof AbstractHurtingProjectile) {
            gravity = 0;
            airDrag = 0.95;
            waterDrag = 0.8;
        } else {
            return false;
        }
        if (entity.isNoGravity()) gravity = 0;
        return true;
    }

    /**
     * The shot {@code stack} would make from {@code entity} now. {@code bowPower} is the pull of a bow, {@code shooterMotion}
     * what the shooter adds to it (null for none), {@code releasePower} the pull to show for a bow that is not drawn.
     */
    public boolean fromItem(Entity entity, ItemStack stack, Targets targets, double bowPower, Vec3 shooterMotion,
                            double releasePower, float partialTick) {
        Item item = stack.getItem();
        if (!targets.item(item)) return false;
        if (item instanceof TridentItem && stack.getEnchantments().keySet().stream().anyMatch(e -> e.is(Enchantments.RIPTIDE))) {
            return false;
        }
        if (item instanceof BowItem) {
            if (!(entity instanceof LivingEntity)) return false;
            double power = bowPower > 0 ? bowPower : releasePower;
            launch(entity, 0, power * 3.0, 0.05, 0.6, shooterMotion, partialTick);
            return true;
        }
        if (item instanceof CrossbowItem) {
            if (!CrossbowItem.isCharged(stack)) return false;
            ChargedProjectiles charged = stack.get(DataComponents.CHARGED_PROJECTILES);
            if (charged == null) return false;
            // CrossbowItem.getShootingPower is private: a rocket flies at 1.6, an arrow at 3.15.
            boolean rocket = charged.contains(Items.FIREWORK_ROCKET);
            launch(entity, 0, rocket ? 1.6 : 3.15, rocket ? 0.0 : 0.05, 0.6, shooterMotion, partialTick);
            return true;
        }
        if (item instanceof FishingRodItem) {
            fishingRod(entity, partialTick);
            return true;
        }
        if (item instanceof TridentItem) {
            launch(entity, 0, 2.5, 0.05, 0.99, shooterMotion, partialTick);
            return true;
        }
        if (item instanceof SnowballItem || item instanceof EggItem || item instanceof EnderpearlItem) {
            launch(entity, 0, 1.5, 0.03, 0.8, shooterMotion, partialTick);
            return true;
        }
        if (item instanceof ExperienceBottleItem) {
            launch(entity, -20.0, 0.7, 0.07, 0.8, shooterMotion, partialTick);
            return true;
        }
        if (item instanceof ThrowablePotionItem) {
            launch(entity, -20.0, 0.5, 0.05, 0.8, shooterMotion, partialTick);
            return true;
        }
        return false;
    }

    private void launch(Entity entity, double pitchOffset, double speed, double gravityPerTick, double dragInWater,
                        Vec3 shooterMotion, float partialTick) {
        source = entity;
        ignored = entity;
        position.set(Mth.lerp(partialTick, entity.xo, entity.getX()),
                Mth.lerp(partialTick, entity.yo, entity.getY()) + entity.getEyeHeight(entity.getPose()),
                Mth.lerp(partialTick, entity.zo, entity.getZ()));
        double yaw = Math.toRadians(entity.getViewYRot(partialTick));
        double pitch = entity.getViewXRot(partialTick);
        double pitchRadians = Math.toRadians(pitch);
        velocity.set(-Math.sin(yaw) * Math.cos(pitchRadians), -Math.sin(Math.toRadians(pitch + pitchOffset)),
                Math.cos(yaw) * Math.cos(pitchRadians)).normalize().mul(speed);
        if (shooterMotion != null) {
            velocity.add(shooterMotion.x, entity.onGround() ? 0.0 : shooterMotion.y, shooterMotion.z);
        }
        gravity = gravityPerTick;
        airDrag = 0.99;
        waterDrag = dragInWater;
    }

    private void fishingRod(Entity entity, float partialTick) {
        source = entity;
        ignored = entity;
        double yaw = Mth.lerp(partialTick, entity.yRotO, entity.getYRot());
        double pitch = Mth.lerp(partialTick, entity.xRotO, entity.getXRot());
        double yawRadians = -yaw * Math.PI / 180.0 - Math.PI;
        double yawCosine = Math.cos(yawRadians);
        double yawSine = Math.sin(yawRadians);
        double pitchRadians = -pitch * Math.PI / 180.0;
        double pitchCosine = -Math.cos(pitchRadians);
        double pitchSine = Math.sin(pitchRadians);
        position.set(Mth.lerp(partialTick, entity.xo, entity.getX()),
                Mth.lerp(partialTick, entity.yo, entity.getY()) + entity.getEyeHeight(entity.getPose()),
                Mth.lerp(partialTick, entity.zo, entity.getZ()));
        position.sub(yawSine * 0.3, 0.0, yawCosine * 0.3);
        velocity.set(-yawSine, Mth.clamp(-(pitchSine / pitchCosine), -5.0, 5.0), -yawCosine);
        velocity.mul(0.6 / velocity.length() + 0.5);
        gravity = 0.03;
        airDrag = 0.92;
        waterDrag = 0.0;
    }

    /** One tick on: the hit it ends in, or null when it flies on. The world's edge ends it with a miss. */
    public HitResult step() {
        segmentStart = new Vec3(position.x, position.y, position.z);
        position.add(velocity);
        if (!Double.isFinite(position.x) || !Double.isFinite(position.y) || !Double.isFinite(position.z)) return LIMIT;
        ClientLevel level = MC.level;
        if (level == null || position.y < level.getMinY()) return LIMIT;
        if (!level.getChunkSource().hasChunk(Mth.floor(position.x) >> 4, Mth.floor(position.z) >> 4)) return LIMIT;
        segmentEnd = new Vec3(position.x, position.y, position.z);
        HitResult hit = collision(level);
        velocity.mul(inWater(level) ? waterDrag : airDrag);
        velocity.y -= gravity;
        return hit.getType() == HitResult.Type.MISS ? null : hit;
    }

    private HitResult collision(ClientLevel level) {
        BlockHitResult block = level.clip(new ClipContext(segmentStart, segmentEnd, ClipContext.Block.COLLIDER,
                waterDrag == 0.0 ? ClipContext.Fluid.ANY : ClipContext.Fluid.NONE, source));
        Vec3 end = block.getType() == HitResult.Type.MISS ? segmentEnd : block.getLocation();
        AABB search = new AABB(segmentStart, end).inflate(1.0);
        Predicate<Entity> targets = entity -> entity != source && entity != ignored && !entity.isSpectator()
                && entity.isAlive() && entity.isPickable();
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(level, source, segmentStart, end, search, targets, 0.3F);
        return entityHit == null ? block : entityHit;
    }

    private boolean inWater(ClientLevel level) {
        fluidPosition.set(position.x, position.y, position.z);
        FluidState fluid = level.getFluidState(fluidPosition);
        if (!fluid.is(FluidTags.WATER)) return false;
        return position.y - Math.floor(position.y) <= fluid.getHeight(level, fluidPosition);
    }

    private static boolean finite(Vec3 v) {
        return Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }
}
