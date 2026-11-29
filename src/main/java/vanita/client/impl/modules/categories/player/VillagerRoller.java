package vanita.client.impl.modules.categories.player;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundMerchantOffersPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.event.events.UpdateEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.StringSetting;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.RotationMath;
import vanita.client.impl.util.player.Swings;
import vanita.client.impl.util.world.BlockPlacer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Rerolls a librarian: breaks its lectern until it forgets the job, puts the lectern back, opens its trades and
 * reads the books, over and over until one matches the Enchants list. Look at the lectern (or stand next to it)
 * with the villager beside it and turn it on; hold the tool to break the lectern and keep a lectern in the hotbar.
 */
@AutoService(Module.class)
public class VillagerRoller extends Module {
    /** Ticks to wait for the trades before clicking the villager again. */
    static final int TRADES_RETRY = 40;

    public final StringSetting enchants = str("Enchants",
            "Wanted books, comma separated: name and an optional level (no level means the max), e.g. mending, protection 4",
            "mending");
    public final NumberSetting maxPrice = num("MaxPrice", "Most emeralds a wanted book may cost (0: any price)", 0, 64, 0, 1);
    public final BooleanSetting log = bool("Log", "Writes every rolled book in chat", true);
    public final BooleanSetting rotate = bool("Rotate", "Looks at the lectern and the villager", true);
    public final BooleanSetting sound = bool("Sound", "Plays a sound when a wanted book shows up", true);

    enum Stage { BREAK, CLEARING, PLACE, HIRING, TRADES }

    /** A wanted book: {@code level} 0 means the enchantment's max level. */
    record Want(String id, int level) {}

    private Stage stage;
    private BlockPos lectern;
    private Villager villager;
    private int waited;
    private int rolls;

    public VillagerRoller() {
        super("VillagerRoller", "Rerolls a librarian until it sells the books you want", Category.PLAYER);
        listen(PacketEvent.Receive.class, this::onReceive);
    }

    @Override
    public boolean isFarm() {
        return true;
    }

    @Override
    public void onEnable() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null) {
            disable();
            return;
        }
        lectern = findLectern(player);
        if (lectern == null) {
            ChatUtil.sendError("VillagerRoller: look at a lectern or stand next to one");
            disable();
            return;
        }
        villager = findVillager(player, lectern);
        if (villager == null) {
            ChatUtil.sendError("VillagerRoller: no villager next to the lectern");
            disable();
            return;
        }
        if (wants(enchants.get()).isEmpty()) {
            ChatUtil.sendError("VillagerRoller: Enchants is empty");
            disable();
            return;
        }
        rolls = 0;
        waited = 0;
        // A librarian already at the lectern shows its books first: they may be the wanted ones.
        stage = jobless(villager) ? Stage.HIRING : Stage.TRADES;
        if (stage == Stage.TRADES) openTrades(player);
    }

    @Override
    public void onDisable() {
        stage = null;
        villager = null;
        lectern = null;
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null || stage == null) return;
        if (villager == null || villager.isRemoved()) {
            ChatUtil.sendError("VillagerRoller: lost the villager");
            disable();
            return;
        }
        if (villager.getVillagerXp() > 0) {
            ChatUtil.sendError("VillagerRoller: this villager has traded already, its job can no longer change");
            disable();
            return;
        }
        // Some other screen (chat, inventory) pauses the roll; the trades screen is closed as it arrives.
        if (MC.gui.screen() != null) return;
        boolean placed = MC.level.getBlockState(lectern).is(Blocks.LECTERN);
        switch (stage) {
            case BREAK -> {
                if (!placed) {
                    stage = Stage.CLEARING;
                    return;
                }
                aim(Vec3.atCenterOf(lectern));
                MC.gameMode.continueDestroyBlock(lectern, face(player));
                Swings.attack(player);
            }
            case CLEARING -> {
                if (placed) stage = Stage.BREAK;
                else if (jobless(villager)) stage = Stage.PLACE;
            }
            case PLACE -> {
                if (placed) {
                    stage = Stage.HIRING;
                    waited = 0;
                    return;
                }
                int slot = BlockPlacer.findItem(player, stack -> stack.is(Items.LECTERN));
                if (slot == BlockPlacer.NONE) {
                    ChatUtil.sendError("VillagerRoller: no lectern in the hotbar");
                    disable();
                    return;
                }
                BlockPlacer.Placement placement = BlockPlacer.plan(player, lectern, BlockPlacer.stackAt(player, slot));
                if (placement == null) return;
                aim(placement.hit());
                if (BlockPlacer.place(player, placement, slot)) {
                    stage = Stage.HIRING;
                    waited = 0;
                }
            }
            case HIRING -> {
                if (!placed) {
                    stage = Stage.PLACE;
                    return;
                }
                if (!jobless(villager)) {
                    stage = Stage.TRADES;
                    openTrades(player);
                }
            }
            case TRADES -> {
                if (++waited >= TRADES_RETRY) openTrades(player);
            }
        }
    }

    private void onReceive(PacketEvent.Receive event) {
        if (stage != Stage.TRADES || !(event.packet() instanceof ClientboundMerchantOffersPacket packet)) return;
        MerchantOffers offers = packet.getOffers();
        MC.execute(() -> read(offers));
    }

    /** Reads the rolled books, then stops on a wanted one or breaks the lectern again. */
    private void read(MerchantOffers offers) {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || stage != Stage.TRADES) return;
        player.closeContainer();
        rolls++;
        List<Want> wanted = wants(enchants.get());
        var registry = MC.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        for (MerchantOffer offer : offers) {
            ItemStack book = offer.getResult();
            if (!book.is(Items.ENCHANTED_BOOK) || book.get(DataComponents.STORED_ENCHANTMENTS) == null) continue;
            int price = offer.getBaseCostA().getCount();
            for (var entry : EnchantmentHelper.getEnchantmentsForCrafting(book).entrySet()) {
                Holder<Enchantment> enchantment = entry.getKey();
                int level = entry.getIntValue();
                var key = registry.getKey(enchantment.value());
                String id = key == null ? "" : key.toString();
                String name = Enchantment.getFullname(enchantment, level).getString();
                if (matches(wanted, id, level, enchantment.value().getMaxLevel(), price, maxPrice.getInt())) {
                    ChatUtil.sendInfo("VillagerRoller: found " + name + " for " + price + " emeralds after " + rolls + " rolls");
                    if (sound.get()) MC.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.0f));
                    disable();
                    return;
                }
                if (log.get()) ChatUtil.sendInfo("VillagerRoller: roll " + rolls + ": " + name + " for " + price + " emeralds");
            }
        }
        stage = Stage.BREAK;
    }

    private void openTrades(LocalPlayer player) {
        waited = 0;
        Vec3 at = villager.getBoundingBox().getCenter();
        aim(at);
        MC.gameMode.interact(player, villager, new EntityHitResult(villager, at), InteractionHand.MAIN_HAND);
        Swings.use(player, InteractionHand.MAIN_HAND);
    }

    private void aim(Vec3 at) {
        if (!rotate.get() || MC.player == null) return;
        Vec3 eye = MC.player.getEyePosition();
        float[] rotation = RotationMath.rotation(eye.x, eye.y, eye.z, at.x, at.y, at.z);
        AimArbiter.sendNow(rotation[0], rotation[1]);
    }

    private Direction face(LocalPlayer player) {
        Vec3 d = player.getEyePosition().subtract(Vec3.atCenterOf(lectern));
        return Direction.getApproximateNearest(d.x, d.y, d.z);
    }

    private static boolean jobless(Villager villager) {
        return villager.getVillagerData().profession().is(VillagerProfession.NONE);
    }

    /** The lectern under the crosshair, else the nearest one in reach. */
    private static BlockPos findLectern(LocalPlayer player) {
        if (MC.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && MC.level.getBlockState(hit.getBlockPos()).is(Blocks.LECTERN)) return hit.getBlockPos().immutable();
        double reach = player.blockInteractionRange();
        int r = (int) Math.ceil(reach);
        Vec3 eye = player.getEyePosition();
        BlockPos best = null;
        for (BlockPos pos : BlockPos.betweenClosed(player.blockPosition().offset(-r, -r, -r), player.blockPosition().offset(r, r, r))) {
            if (!MC.level.getBlockState(pos).is(Blocks.LECTERN)) continue;
            if (Vec3.atCenterOf(pos).distanceTo(eye) > reach) continue;
            if (best == null || Vec3.atCenterOf(pos).distanceToSqr(eye) < Vec3.atCenterOf(best).distanceToSqr(eye)) best = pos.immutable();
        }
        return best;
    }

    /** The villager in reach closest to the lectern. */
    private static Villager findVillager(LocalPlayer player, BlockPos lectern) {
        double reach = player.entityInteractionRange();
        Vec3 center = Vec3.atCenterOf(lectern);
        return MC.level.getEntitiesOfClass(Villager.class, new AABB(lectern).inflate(8),
                        v -> v.isAlive() && !v.isBaby() && v.distanceTo(player) <= reach + 1)
                .stream().min(Comparator.comparingDouble(v -> v.distanceToSqr(center))).orElse(null);
    }

    /** Parses the Enchants list: "mending, protection 4, fire protection". */
    static List<Want> wants(String list) {
        List<Want> out = new ArrayList<>();
        if (list == null) return out;
        for (String part : list.split(",")) {
            String entry = part.trim().toLowerCase(Locale.ROOT);
            if (entry.isEmpty()) continue;
            int level = 0;
            int space = entry.lastIndexOf(' ');
            if (space > 0) {
                try {
                    level = Integer.parseInt(entry.substring(space + 1));
                    entry = entry.substring(0, space).trim();
                } catch (NumberFormatException ignored) {
                }
            }
            String id = entry.replace(' ', '_');
            if (!id.contains(":")) id = "minecraft:" + id;
            out.add(new Want(id, level));
        }
        return out;
    }

    /** Whether the book {@code id} at {@code level} for {@code price} emeralds is one of {@code wanted}. */
    static boolean matches(List<Want> wanted, String id, int level, int maxLevel, int price, int maxPrice) {
        if (maxPrice > 0 && price > maxPrice) return false;
        for (Want want : wanted) {
            if (!want.id().equals(id)) continue;
            if (level >= (want.level() <= 0 ? maxLevel : want.level())) return true;
        }
        return false;
    }
}
