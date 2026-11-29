package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractCommandBlockEditScreen;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.gui.screens.inventory.BookEditScreen;
import net.minecraft.client.gui.screens.inventory.StructureBlockEditScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import org.lwjgl.sdl.SDLMouse;
import vanita.client.impl.event.events.MotionEvent;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.gui.GUIScreen;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.player.Speedmine;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.mixin.KeyMappingAccessor;
import vanita.client.mixin.MultiPlayerGameModeAccessor;
import vanita.client.impl.util.player.MoveUtil;

import java.util.ArrayList;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's NoSlow. Items: using an item does not slow you (Strict picks the bypass: NCP resends your slot, Slow only
 * skips the slowdown on some ticks, Constantiam eats instead of using blocks; the Grim modes are OpenHachimi's: Grim
 * uses the other hand before each movement packet, Grim50 is free on the odd ticks of the use, Grim95 also on the
 * even ones by swapping the item out of the hand around the movement packet).
 * Sneak and Crawl: no slowdown while crouching or crawling. GuiMove: you walk with screens open (StrictInventory
 * makes inventory clicks look legit). Portals: screens stay open in portals. Blocks: ice, slime, soul sand, honey
 * and berry bushes stop slowing you; Web drops cobwebs (Grim: the server is told you broke them).
 */
@AutoService(Module.class)
public class NoSlow extends Module {
    public enum Mode { None, NCP, Grim, Grim50, Grim95, Slow, Constantiam }

    /** NCP only drops the web's hold on your side; Grim also tells the server you broke the webs you are in. */
    public enum WebMode { Off, NCP, Grim }

    public final BooleanSetting guiMove = bool("GuiMove", "Walks with screens open", true);
    public final BooleanSetting portals = bool("Portals", "Screens stay open in portals", true);
    public final BooleanSetting items = bool("Items", "Using items does not slow you", true);
    public final BooleanSetting sneak = bool("Sneak", "Sneaking does not slow you", false);
    public final BooleanSetting crawl = bool("Crawl", "Crawling does not slow you", false);
    public final GroupSetting strict = group("Strict");
    public final EnumSetting<Mode> mode = enm("Mode", "The anticheat bypass for Items", Mode.None).in(strict);
    public final BooleanSetting multiTask = bool("MultiTask", "StrictInventory: keeps using the item while clicking", true).in(strict);
    public final BooleanSetting offhandSwap = bool("OffhandSwap", "Grim95: an item used from the offhand is swapped out on the even ticks too, as the main hand's is",
            () -> mode.get() == Mode.Grim95, true).in(strict);
    public final BooleanSetting strictInventory = bool("StrictInventory", "GuiMove: inventory clicks look legit", false);
    public final GroupSetting blocks = group("Blocks");
    public final BooleanSetting ice = bool("Ice", "Ice is not slippery", false).in(blocks);
    public final BooleanSetting slime = bool("Slime", "Slime does not slow you", false).in(blocks);
    public final BooleanSetting noSlimeBounce = bool("NoSlimeBounce", "Slime does not bounce you", () -> slime.get(), true).in(blocks);
    public final BooleanSetting soulSand = bool("SoulSand", "Soul sand and honey do not slow you", false).in(blocks);
    public final BooleanSetting honey = bool("Honey", "Honey walls do not hold you", false).in(blocks);
    public final BooleanSetting berryBush = bool("BerryBush", "Berry bushes do not hold you", false).in(blocks);
    public final EnumSetting<WebMode> web = enm("Web", "Cobwebs do not hold you, as if they were not there", WebMode.Off).in(blocks);
    public final BooleanSetting mineable = bool("Mineable", "Grim: webs hold you again while Speedmine breaks a block, so its break is kept",
            () -> web.get() == WebMode.Grim, false).in(blocks);

    private int groundTicks;
    private long airborne;
    /** StrictInventory: the hop is out; the next ground move goes as airborne. */
    private boolean hopped;
    private boolean released;
    private boolean hoppedThisTick;
    private boolean resending;
    /** Grim95: the menu slot the item went to before this tick's movement packet, -1 when none. */
    private int swappedTo = -1;
    /** Grim95: the swapped item came from the offhand. */
    private boolean swappedOffhand;

    public NoSlow() {
        super("NoSlow", "Cancels several things that may slow you down", Category.MOVEMENT);
        drawn.set(false);
        listen(PacketEvent.Send.class, this::onSend);
        listen(MotionEvent.class, this::onMotion);
    }

    private static NoSlow active() {
        NoSlow module = Manager.MODULE.get(NoSlow.class);
        return module != null && module.isEnabled() ? module : null;
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        released = false;
        hoppedThisTick = false;
        if (player == null) return;
        groundTicks = player.onGround() ? groundTicks + 1 : 0;
        if (!player.onGround()) airborne = System.currentTimeMillis();
        if (guiMove.get() && guiMoveAllowed() && !(MC.gui.screen() instanceof GUIScreen)) turnWithArrows(player);
    }

    /** MixinLocalPlayer: whether using an item slows the player; {@code original} is vanilla's answer. */
    public static boolean slowedByItem(boolean original) {
        NoSlow module = active();
        LocalPlayer player = MC.player;
        if (!original || module == null || !module.items.get() || player == null || player.isPassenger()) return original;
        switch (module.mode.get()) {
            case Slow -> {
                boolean skip = (player.tickCount % 3 == 0 || player.tickCount % 4 == 0) && player.tickCount % 12 != 0 && !player.isFallFlying();
                return !skip;
            }
            case Grim -> {
                return otherHand(player) == null;
            }
            case Grim50 -> {
                return !NoSlowGrim.fifty(player.getTicksUsingItem());
            }
            case Grim95 -> {
                return !ninetyFive(player);
            }
            default -> {
                return false;
            }
        }
    }

    /** MixinLocalPlayer: whether crouching or crawling slows the player. */
    public static boolean slowedByPose(boolean original) {
        NoSlow module = active();
        LocalPlayer player = MC.player;
        if (!original || module == null || player == null) return original;
        if (player.isVisuallyCrawling()) return !module.crawl.get();
        return !module.sneak.get();
    }

    /** MixinLocalPlayer: a screen stays open in a portal. */
    public static boolean keepsScreenInPortal() {
        NoSlow module = active();
        return module != null && module.portals.get();
    }

    /** MixinEntity: soul sand and honey keep their speed for the local player. */
    public static boolean ignoresSpeedFactor() {
        NoSlow module = active();
        return module != null && module.soulSand.get();
    }

    /** MixinLivingEntity: ice and the like are as slippery as stone for the local player. */
    public static float friction(float original) {
        NoSlow module = active();
        return module != null && module.ice.get() && original > 0.6f ? 0.6f : original;
    }

    public static boolean ignoresSlime() {
        NoSlow module = active();
        return module != null && module.slime.get();
    }

    public static boolean ignoresSlimeBounce() {
        NoSlow module = active();
        return module != null && module.slime.get() && module.noSlimeBounce.get();
    }

    public static boolean ignoresHoney() {
        NoSlow module = active();
        return module != null && module.honey.get();
    }

    public static boolean ignoresBerryBush() {
        NoSlow module = active();
        return module != null && module.berryBush.get();
    }

    /** MixinWebBlock: cobwebs do not hold the local player. */
    public static boolean ignoresWebs() {
        NoSlow module = active();
        return module != null && module.webActive();
    }

    private boolean webActive() {
        return switch (web.get()) {
            case Off -> false;
            case NCP -> true;
            case Grim -> !mineable.get() || !speedmineBreaking();
        };
    }

    /** Speedmine has a block it is breaking that is still there. */
    private static boolean speedmineBreaking() {
        Speedmine.MineView mine = Speedmine.primary();
        return mine != null && MC.level != null && !MC.level.getBlockState(mine.pos()).isAir();
    }

    /**
     * Grim: right before the movement packet, every web in your hitbox is reported broken, so the server moves you
     * through it like through air while the client ignores it too.
     */
    private void breakWebs(LocalPlayer player) {
        if (MC.level == null || web.get() != WebMode.Grim || !webActive()) return;
        BlockPos.betweenClosedStream(player.getBoundingBox()).map(BlockPos::immutable)
                .filter(pos -> MC.level.getBlockState(pos).is(Blocks.COBWEB))
                .forEach(pos -> player.connection.send(new ServerboundPlayerActionPacket(
                        ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, pos, Direction.DOWN)));
    }

    /** MixinKeyboardInput: whether a movement key is down, read from the keyboard itself while a screen is open. */
    public static boolean keyDown(KeyMapping key) {
        NoSlow module = active();
        if (module == null || !module.guiMove.get() || key == MC.options.keyShift || !guiMoveAllowed()) return key.isDown();
        // A KeyMapping holds the game's own SDL codes (scancode, or mouse button 1 left, 2 middle, 3 right, 4 and up).
        InputConstants.Key bound = ((KeyMappingAccessor) key).vanita$key();
        if (bound.getType() == InputConstants.Type.MOUSE) {
            return bound.getValue() >= 1 && (SDLMouse.SDL_GetMouseState(null, null) & (1 << (bound.getValue() - 1))) != 0;
        }
        return bound.getType() == InputConstants.Type.KEYBOARD && bound.getValue() != -1 && InputConstants.isKeyDown(bound.getValue());
    }

    /** A screen is open and nothing in it takes typing. */
    private static boolean guiMoveAllowed() {
        Screen screen = MC.gui.screen();
        if (screen == null || screen instanceof ChatScreen || screen instanceof AbstractSignEditScreen || screen instanceof AnvilScreen
                || screen instanceof AbstractCommandBlockEditScreen || screen instanceof StructureBlockEditScreen || screen instanceof BookEditScreen) return false;
        if (screen instanceof GUIScreen gui && gui.typing()) return false;
        return !(screen.getFocused() instanceof EditBox);
    }

    /** GuiMove: the arrow keys turn you while a screen is open. */
    private static void turnWithArrows(LocalPlayer player) {
        if (InputConstants.isKeyDown(InputConstants.KEY_DOWN)) player.setXRot(Math.min(player.getXRot() + 8, 90));
        else if (InputConstants.isKeyDown(InputConstants.KEY_UP)) player.setXRot(Math.max(player.getXRot() - 8, -90));
        if (InputConstants.isKeyDown(InputConstants.KEY_RIGHT)) player.setYRot(player.getYRot() + 8);
        else if (InputConstants.isKeyDown(InputConstants.KEY_LEFT)) player.setYRot(player.getYRot() - 8);
    }

    private void onSend(PacketEvent.Send event) {
        LocalPlayer player = MC.player;
        if (resending || player == null || !(event.packet() instanceof ServerboundMovePlayerPacket packet)) return;
        ItemStack using = player.getItemInHand(player.getUsedItemHand());
        if (player.isUsingItem() && items.get() && !player.isPassenger() && !player.isFallFlying() && using.has(DataComponents.FOOD) && mode.get() == Mode.NCP) {
            send(player, new ServerboundSetCarriedItemPacket(player.getInventory().getSelectedSlot()));
        }
        if (guiMove.get() && strictInventory.get() && !grim(mode.get()) && mode.get() != Mode.Slow && hopped && !player.isPassenger()
                && player.onGround() && System.currentTimeMillis() - airborne >= 200 && !player.isFallFlying()) {
            event.setCancelled(true);
            boolean collision = packet.horizontalCollision();
            double x = packet.getX(player.getX());
            double y = packet.getY(player.getY());
            double z = packet.getZ(player.getZ());
            float yaw = packet.getYRot(player.getYRot());
            float pitch = packet.getXRot(player.getXRot());
            ServerboundMovePlayerPacket airborneMove;
            if (packet instanceof ServerboundMovePlayerPacket.PosRot) airborneMove = new ServerboundMovePlayerPacket.PosRot(x, y, z, yaw, pitch, false, collision);
            else if (packet instanceof ServerboundMovePlayerPacket.Pos) airborneMove = new ServerboundMovePlayerPacket.Pos(x, y, z, false, collision);
            else if (packet instanceof ServerboundMovePlayerPacket.Rot) airborneMove = new ServerboundMovePlayerPacket.Rot(yaw, pitch, false, collision);
            else airborneMove = new ServerboundMovePlayerPacket.StatusOnly(false, collision);
            send(player, airborneMove);
            hopped = false;
        }
    }

    /** MixinMultiPlayerGameMode: an inventory click is about to go out. */
    public static void beforeClick() {
        NoSlow module = active();
        LocalPlayer player = MC.player;
        if (module == null || player == null || !module.guiMove.get() || !module.strictInventory.get() || grim(module.mode.get())) return;
        if (!module.multiTask.get() && !module.released) {
            MC.gameMode.releaseUsingItem(player);
            module.released = true;
        }
        if (!MoveUtil.moving(player) || module.mode.get() == Mode.Slow) return;
        if (module.groundTicks > 1 && !module.hoppedThisTick) {
            module.send(player, new ServerboundMovePlayerPacket.Pos(player.getX(), player.getY() + 0.0626, player.getZ(), false, false));
            module.hoppedThisTick = true;
            module.hopped = true;
        }
        if (player.isSprinting()) module.send(player, new ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
        if (player.isShiftKeyDown()) module.send(player, new ServerboundPlayerInputPacket(withShift(player.input.keyPresses, false)));
    }

    /** MixinMultiPlayerGameMode: an inventory click went out. */
    public static void afterClick() {
        NoSlow module = active();
        LocalPlayer player = MC.player;
        if (module == null || player == null || !module.guiMove.get() || module.mode.get() != Mode.NCP || !MoveUtil.moving(player)) return;
        if (player.isSprinting()) module.send(player, new ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.START_SPRINTING));
        if (player.isShiftKeyDown()) module.send(player, new ServerboundPlayerInputPacket(withShift(player.input.keyPresses, true)));
    }

    /** MixinMultiPlayerGameMode, Constantiam: right-clicking a block with food eats instead. True when it did. */
    public static boolean eatsInstead(InteractionHand hand, BlockHitResult hit) {
        NoSlow module = active();
        LocalPlayer player = MC.player;
        if (module == null || player == null || module.mode.get() != Mode.Constantiam || !module.items.get() || player.isFallFlying()) return false;
        if (!player.getItemInHand(hand).has(DataComponents.FOOD)) return false;
        if (MC.level.getBlockState(hit.getBlockPos()).getMenuProvider(MC.level, hit.getBlockPos()) != null) return false;
        MC.gameMode.useItem(player, InteractionHand.MAIN_HAND);
        return true;
    }

    private static Input withShift(Input keys, boolean shift) {
        return new Input(keys.forward(), keys.backward(), keys.left(), keys.right(), keys.jump(), shift, keys.sprint());
    }

    private static boolean grim(Mode mode) {
        return mode == Mode.Grim || mode == Mode.Grim50 || mode == Mode.Grim95;
    }

    /** Hachimi: Grim's bypass goes out right before this tick's movement packet, Grim95's swap back right after. */
    private void onMotion(MotionEvent event) {
        LocalPlayer player = MC.player;
        if (player == null || MC.gameMode == null) return;
        if (!event.pre()) {
            if (swappedTo != -1) swap(player, swappedTo, swappedOffhand);
            swappedTo = -1;
            return;
        }
        breakWebs(player);
        if (!items.get() || !player.isUsingItem() || player.isPassenger()) return;
        if (mode.get() == Mode.Grim) {
            InteractionHand hand = otherHand(player);
            if (hand != null) sendUse(player, hand);
        } else if (mode.get() == Mode.Grim95 && ninetyFive(player)
                && NoSlowGrim.swapTick(player.getTicksUsingItem(), player.getUsedItemHand() == InteractionHand.OFF_HAND, offhandSwap.get())) {
            int slot = emptySlot(player);
            if (slot != -1) {
                boolean offhand = player.getUsedItemHand() == InteractionHand.OFF_HAND;
                swap(player, slot, offhand);
                swappedTo = slot;
                swappedOffhand = offhand;
            }
        }
    }

    /**
     * Grim (Hachimi's GrimLegacy): the hand whose use the server takes instead, holding an item that does nothing when
     * used: the main hand (what the server holds) while eating from the offhand, else the offhand. Null when neither.
     */
    private static InteractionHand otherHand(LocalPlayer player) {
        int held = ((MultiPlayerGameModeAccessor) MC.gameMode).vanita$carriedIndex();
        if (player.getUsedItemHand() == InteractionHand.OFF_HAND && !slowsDown(player.getInventory().getItem(held))) return InteractionHand.MAIN_HAND;
        if (player.getUsedItemHand() == InteractionHand.MAIN_HAND && !slowsDown(player.getOffhandItem())) return InteractionHand.OFF_HAND;
        return null;
    }

    /** Grim95: this tick's use does not slow, as Hachimi checks it. */
    private static boolean ninetyFive(LocalPlayer player) {
        if (player.isFallFlying() || player.containerMenu != player.inventoryMenu || emptySlot(player) == -1) return false;
        NoSlow module = active();
        boolean offhandSwap = module != null && module.offhandSwap.get();
        return NoSlowGrim.ninetyFive(player.getTicksUsingItem(), player.getUsedItemHand() == InteractionHand.OFF_HAND, offhandSwap);
    }

    private static int emptySlot(LocalPlayer player) {
        List<Boolean> empty = new ArrayList<>();
        for (Slot slot : player.inventoryMenu.slots) empty.add(slot.getItem().isEmpty());
        return NoSlowGrim.emptySlot(empty);
    }

    /** Grim95: swaps menu slot {@code slot} with the hotbar slot the server holds, or with the offhand (button 40). */
    private static void swap(LocalPlayer player, int slot, boolean offhand) {
        int button = offhand ? 40 : ((MultiPlayerGameModeAccessor) MC.gameMode).vanita$carriedIndex();
        MC.gameMode.handleContainerInput(player.inventoryMenu.containerId, slot, button, ContainerInput.SWAP, player);
    }

    private void sendUse(LocalPlayer player, InteractionHand hand) {
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        ((MultiPlayerGameModeAccessor) MC.gameMode).vanita$startPrediction(MC.level, sequence -> new ServerboundUseItemPacket(hand, sequence, yaw, pitch));
    }

    /** Hachimi's food, bow, crossbow and shield, plus what a use would drink, throw or cast. */
    private static boolean slowsDown(ItemStack stack) {
        return stack.has(DataComponents.FOOD) || stack.has(DataComponents.CONSUMABLE) || stack.is(Items.BOW) || stack.is(Items.CROSSBOW)
                || stack.is(Items.SHIELD) || stack.is(Items.FISHING_ROD) || stack.getItem() instanceof ProjectileItem;
    }

    private void send(LocalPlayer player, net.minecraft.network.protocol.Packet<?> packet) {
        resending = true;
        try {
            player.connection.send(packet);
        } finally {
            resending = false;
        }
    }

    @Override
    public String getInfo() {
        return mode.get().name();
    }
}
