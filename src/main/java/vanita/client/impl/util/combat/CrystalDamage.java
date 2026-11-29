package vanita.client.impl.util.combat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Set;

/**
 * A crystal's explosion damage on a living entity: getSeenPercent's rays through a block view, then the difficulty
 * (players), armor, Resistance and Protection, in LivingEntity's order. Absorption is not subtracted; callers compare
 * against health + absorption. Client thread.
 */
public final class CrystalDamage {
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private CrystalDamage() {}

    /**
     * The level as the explosion sees it: the {@code ignored} positions are air, and with {@code terrain} so is every
     * block a crystal blows up.
     */
    public static final class View implements BlockGetter {
        private final Level level;
        private final Set<BlockPos> ignored;
        private final boolean terrain;
        private final float below;

        public View(Level level, Set<BlockPos> ignored, boolean terrain) {
            this(level, ignored, terrain, CrystalSpots.EXPLOSION_BREAKS);
        }

        /** With {@code terrain}, every block of less explosion resistance than {@code below} is air. */
        public View(Level level, Set<BlockPos> ignored, boolean terrain, float below) {
            this.level = level;
            this.ignored = ignored;
            this.terrain = terrain;
            this.below = below;
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            if (ignored.contains(pos)) return Blocks.AIR.defaultBlockState();
            BlockState state = level.getBlockState(pos);
            if (terrain && !state.isAir() && state.getBlock().getExplosionResistance() < below) return Blocks.AIR.defaultBlockState();
            return state;
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return ignored.contains(pos) ? Fluids.EMPTY.defaultFluidState() : level.getFluidState(pos);
        }

        @Override
        public BlockEntity getBlockEntity(BlockPos pos) {
            return level.getBlockEntity(pos);
        }

        @Override
        public int getHeight() {
            return level.getHeight();
        }

        @Override
        public int getMinY() {
            return level.getMinY();
        }
    }

    /** getSeenPercent over any box: the share of its sample points with a clear collider line to {@code center}. */
    public static float exposure(Vec3 center, AABB box, Entity entity, BlockGetter world) {
        List<Vec3> points = CrystalMath.samplePoints(box);
        if (points.isEmpty()) return 0f;
        int seen = 0;
        for (Vec3 point : points) {
            ClipContext ray = new ClipContext(point, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity);
            if (world.clip(ray).getType() == HitResult.Type.MISS) seen++;
        }
        return seen / (float) points.size();
    }

    /** The damage a crystal exploding at {@code center} deals {@code entity} standing in {@code box}. */
    public static float damage(LivingEntity entity, AABB box, Vec3 center, BlockGetter world) {
        double distance = feet(box).distanceTo(center);
        if (distance > CrystalMath.DIAMETER) return 0f;
        return reduce(entity, CrystalMath.explosionDamage(distance, exposure(center, box, entity, world)));
    }

    /** The damage any explosion of {@code power} (a crystal's is 6) at {@code center} deals {@code entity}. */
    public static float explosion(LivingEntity entity, Vec3 center, float power, BlockGetter world) {
        AABB box = entity.getBoundingBox();
        double diameter = power * 2.0;
        double share = feet(box).distanceTo(center) / diameter;
        if (share > 1.0) return 0f;
        double impact = (1.0 - share) * exposure(center, box, entity, world);
        return reduce(entity, (float) ((impact * impact + impact) / 2.0 * 7.0 * diameter + 1.0));
    }

    /** The damage with nothing in the way: no ray is cast, and {@link #damage} is never higher. */
    public static float maxDamage(LivingEntity entity, AABB box, Vec3 center) {
        double distance = feet(box).distanceTo(center);
        if (distance > CrystalMath.DIAMETER) return 0f;
        return reduce(entity, CrystalMath.explosionDamage(distance, 1.0));
    }

    /** Where the explosion measures the distance from: the bottom centre of the box, like Entity.position(). */
    private static Vec3 feet(AABB box) {
        return new Vec3(Mth.lerp(0.5, box.minX, box.maxX), box.minY, Mth.lerp(0.5, box.minZ, box.maxZ));
    }

    private static float reduce(LivingEntity entity, float damage) {
        if (entity instanceof Player) damage = CrystalMath.scaleForDifficulty(damage, entity.level().getDifficulty());
        damage = CrystalMath.afterArmor(damage, entity.getArmorValue(), (float) entity.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
        MobEffectInstance resistance = entity.getEffect(MobEffects.RESISTANCE);
        if (resistance != null) damage = CrystalMath.afterResistance(damage, resistance.getAmplifier() + 1);
        return CrystalMath.afterProtection(damage, protection(entity));
    }

    /** The EPF against an explosion: Protection 1 and Blast Protection 2 per level, over the four armor pieces. */
    private static int protection(LivingEntity entity) {
        int epf = 0;
        for (EquipmentSlot slot : ARMOR) {
            ItemEnchantments enchantments = entity.getItemBySlot(slot).getEnchantments();
            for (Holder<Enchantment> holder : enchantments.keySet()) {
                if (holder.is(Enchantments.PROTECTION)) epf += enchantments.getLevel(holder);
                else if (holder.is(Enchantments.BLAST_PROTECTION)) epf += enchantments.getLevel(holder) * 2;
            }
        }
        return epf;
    }
}
