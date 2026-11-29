package vanita.client.impl.modules.categories.player;

import com.google.auto.service.AutoService;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeCollection;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.util.Mth;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SmithingTemplateItem;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.display.RecipeDisplayEntry;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.TickPostEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.RegistryListSetting;
import vanita.client.impl.util.models.Timer;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.RotationMath;
import vanita.client.impl.util.player.Swings;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's AutoCraft: with a crafting table open, crafts the listed items from your recipe book and takes the result
 * (None shift-clicks it, Throw drops it, Pickup holds it). Rockets are laid out by hand: one paper, three gunpowder.
 * AutoOpen opens a table in reach; FastClose crafts without showing the table.
 */
@AutoService(Module.class)
public class AutoCraft extends Module {
    public enum Drop {
        None(ContainerInput.QUICK_MOVE), Throw(ContainerInput.THROW), Pickup(ContainerInput.PICKUP);

        final ContainerInput click;

        Drop(ContainerInput click) {
            this.click = click;
        }
    }

    private static final List<Ingredient> ROCKET = List.of(Ingredient.of(Items.PAPER), Ingredient.of(Items.GUNPOWDER));
    private static final int[] GUNPOWDER_SLOTS = {2, 4, 5};

    public final RegistryListSetting items = items("Items", "What to craft");
    public final RegistryListSetting recipeBlackList = items("RecipeBlackList", "Never uses these as ingredients");
    public final NumberSetting delay = num("Delay", "Wait between crafts", 75, 1500, 150, 1).withSuffix("ms");
    public final NumberSetting frequency = num("Frequency", "Recipes placed per craft", 1, 6, 1, 1);
    public final EnumSetting<Drop> drop = enm("Drop", "Shift-click the result, throw it, or hold it", Drop.None);
    public final BooleanSetting craftAll = bool("CraftAll", "Places the recipe as many times as it fits", () -> drop.get() == Drop.None, false);
    public final BooleanSetting fastClose = bool("FastClose", "Crafts without showing the table, and closes it", false);
    public final BooleanSetting autoOpen = bool("AutoOpen", "Opens a crafting table in reach", false);
    public final NumberSetting range = num("Range", "How far the table may be", 1, 6, 4, 0.1).withSuffix("m").in(autoOpen);
    public final BooleanSetting raytrace = bool("Raytrace", "Only a table you can see", false).in(autoOpen);
    public final BooleanSetting strictDirection = bool("StrictDirection", "Clicks a face turned to you", false).in(autoOpen);
    public final BooleanSetting rotate = bool("Rotate", "Looks at the table", false).in(autoOpen);
    public final BooleanSetting limit = bool("Limit", "Stops once you have Max", () -> !craftAll.get(), false);
    public final NumberSetting max = num("Max", "How many to keep", 1, 64, 64, 1).in(limit);
    public final BooleanSetting stackLimit = bool("StackLimit", "Max counts stacks", false).in(limit);

    private final Timer crafted = new Timer();
    private final Timer opened = new Timer();
    private int closeIn = -1;

    public AutoCraft() {
        super("AutoCraft", "Crafts the listed items for you", Category.PLAYER);
        listen(TickPostEvent.class, e -> onTickPost());
    }

    /** MixinMinecraft, setScreen: FastClose keeps the crafting table off screen; its menu stays open. */
    public static boolean hidesScreen(Screen screen) {
        // MixinGui calls this on every setScreen, also before Manager.init(), when there are no modules yet
        if (!(screen instanceof CraftingScreen) || Manager.MODULE == null) return false;
        AutoCraft module = Manager.MODULE.get(AutoCraft.class);
        return module != null && module.isEnabled() && module.fastClose.get();
    }

    @Override
    public void onDisable() {
        closeIn = -1;
    }

    private void onTickPost() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null) return;
        if (closeIn >= 0 && closeIn-- == 0) {
            player.connection.send(new ServerboundContainerClosePacket(player.containerMenu.containerId));
            player.containerMenu = player.inventoryMenu;
        }
        RecipeDisplayEntry recipe = recipe(player);
        if (recipe == null) return;
        if (autoOpen.get() && opened.passedMs(500) && !(MC.gui.screen() instanceof AbstractContainerScreen<?>) && !(player.containerMenu instanceof CraftingMenu)) {
            openTable(player);
        }
        if (!(player.containerMenu instanceof CraftingMenu menu) || !crafted.passedMs(delay.getLong())) return;
        ItemStack result = result(recipe);
        if (result.is(Items.FIREWORK_ROCKET)) {
            if (!layRocket(player, menu)) return;
        } else {
            for (int i = 0; i < count(player, result.getItem()); i++) MC.gameMode.handlePlaceRecipe(menu.containerId, recipe.id(), craftAll.get());
        }
        MC.gameMode.handleContainerInput(menu.containerId, 0, 1, drop.get().click, player);
        if (drop.get() == Drop.Pickup && result.getCount() + menu.getCarried().getCount() > menu.getCarried().getMaxStackSize()) {
            MC.gameMode.handleContainerInput(menu.containerId, -999, 0, ContainerInput.PICKUP, player);
        }
        if (fastClose.get()) closeIn = 1;
        crafted.reset();
    }

    /** Puts a paper and three gunpowder in the grid, a click at a time; true once the rocket is ready to take. */
    private boolean layRocket(LocalPlayer player, CraftingMenu menu) {
        int gunpowder = -1;
        int paper = -1;
        for (int i = 10; i < menu.slots.size(); i++) {
            ItemStack stack = menu.getSlot(i).getItem();
            if (stack.is(Items.GUNPOWDER) && gunpowder == -1) gunpowder = i;
            if (stack.is(Items.PAPER) && paper == -1) paper = i;
        }
        if (paper != -1 && menu.getSlot(1).getItem().isEmpty()) {
            crafted.reset();
            MC.gameMode.handleContainerInput(menu.containerId, paper, 0, ContainerInput.PICKUP, player);
            MC.gameMode.handleContainerInput(menu.containerId, 1, 0, ContainerInput.PICKUP, player);
            if (!menu.getCarried().isEmpty()) MC.gameMode.handleContainerInput(menu.containerId, paper, 0, ContainerInput.PICKUP, player);
            return false;
        }
        boolean laid = true;
        for (int slot : GUNPOWDER_SLOTS) {
            if (!menu.getSlot(slot).getItem().is(Items.GUNPOWDER)) laid = false;
        }
        if (gunpowder != -1 && !laid) {
            MC.gameMode.handleContainerInput(menu.containerId, gunpowder, 0, ContainerInput.PICKUP, player);
            for (int slot : GUNPOWDER_SLOTS) {
                if (!menu.getSlot(slot).getItem().is(Items.GUNPOWDER) && !menu.getCarried().isEmpty()) {
                    MC.gameMode.handleContainerInput(menu.containerId, slot, 1, ContainerInput.PICKUP, player);
                }
            }
            MC.gameMode.handleContainerInput(menu.containerId, gunpowder, 0, ContainerInput.PICKUP, player);
            crafted.reset();
            return false;
        }
        ItemStack rocket = menu.getSlot(0).getItem();
        Fireworks fireworks = rocket.getOrDefault(DataComponents.FIREWORKS, new Fireworks(0, List.of()));
        return rocket.is(Items.FIREWORK_ROCKET) && fireworks.flightDuration() == 3 && laid;
    }

    /** The first recipe in your book for a listed item that you have the ingredients for, under Limit. */
    private RecipeDisplayEntry recipe(LocalPlayer player) {
        if (items.get().isEmpty()) return null;
        ContextMap context = SlotDisplayContext.fromLevel(MC.level);
        for (RecipeCollection collection : player.getRecipeBook().getCollections()) {
            for (RecipeDisplayEntry entry : collection.getRecipes()) {
                List<ItemStack> results = entry.resultItems(context);
                if (results.isEmpty()) continue;
                ItemStack result = results.getFirst();
                if (result.isEmpty() || result.getItem() instanceof SmithingTemplateItem || !items.contains(result.getItem())) continue;
                List<Ingredient> ingredients = result.is(Items.FIREWORK_ROCKET) ? ROCKET : entry.craftingRequirements().orElse(List.of());
                if (have(player, ingredients) && underLimit(player, result.getItem())) return entry;
            }
        }
        return null;
    }

    private static ItemStack result(RecipeDisplayEntry entry) {
        List<ItemStack> results = entry.resultItems(SlotDisplayContext.fromLevel(MC.level));
        return results.isEmpty() ? ItemStack.EMPTY : results.getFirst();
    }

    private int held(LocalPlayer player, Item item) {
        int count = 0;
        for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
            if (stack.is(item)) count += stack.getCount();
        }
        return count;
    }

    private int wanted(Item item) {
        return stackLimit.get() ? max.getInt() * item.getDefaultMaxStackSize() : max.getInt();
    }

    private boolean underLimit(LocalPlayer player, Item item) {
        return !limit.get() || craftAll.get() || held(player, item) < wanted(item);
    }

    /** How many times to place the recipe: Frequency, or what is left to Max. */
    private int count(LocalPlayer player, Item item) {
        if (!limit.get()) return frequency.getInt();
        return Mth.clamp(wanted(item) - held(player, item), 0, frequency.getInt());
    }

    /** Every ingredient is in the open menu, none blacklisted. */
    private boolean have(LocalPlayer player, List<Ingredient> ingredients) {
        Map<Item, Integer> counts = new HashMap<>();
        for (Slot slot : player.containerMenu.slots) counts.merge(slot.getItem().getItem(), slot.getItem().getCount(), Integer::sum);
        for (Ingredient ingredient : ingredients) {
            if (ingredient.isEmpty()) continue;
            boolean found = false;
            for (Item option : ingredient.items().map(holder -> holder.value()).toList()) {
                if (recipeBlackList.contains(option)) return false;
                int left = counts.getOrDefault(option, 0);
                if (left >= 1) {
                    counts.put(option, left - 1);
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return true;
    }

    private void openTable(LocalPlayer player) {
        Vec3 eye = player.getEyePosition();
        double r = range.getDouble();
        int reach = Mth.ceil(r);
        BlockPos origin = BlockPos.containing(eye);
        for (int x = -reach; x <= reach; x++) {
            for (int y = -reach; y <= reach; y++) {
                for (int z = -reach; z <= reach; z++) {
                    BlockPos pos = origin.offset(x, y, z);
                    if (Vec3.atCenterOf(pos).distanceTo(eye) > r || !MC.level.getBlockState(pos).is(Blocks.CRAFTING_TABLE)) continue;
                    if (raytrace.get() && !visible(player, pos)) continue;
                    Direction face = face(eye, pos);
                    if (face == null && strictDirection.get()) continue;
                    if (face == null) face = Direction.UP;
                    Vec3 hit = Vec3.atCenterOf(pos);
                    if (rotate.get()) {
                        float[] rotation = RotationMath.rotation(eye.x, eye.y, eye.z, hit.x, hit.y, hit.z);
                        AimArbiter.sendNow(rotation[0], rotation[1]);
                    }
                    MC.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, pos, false));
                    Swings.use(player, InteractionHand.MAIN_HAND);
                    opened.reset();
                    return;
                }
            }
        }
    }

    /** An open face of the table turned toward the eyes, or null. */
    private static Direction face(Vec3 eye, BlockPos pos) {
        Vec3 center = Vec3.atCenterOf(pos);
        for (Direction direction : Direction.values()) {
            if (!MC.level.getBlockState(pos.relative(direction)).canBeReplaced()) continue;
            double toward = (eye.x - center.x) * direction.getStepX() + (eye.y - center.y) * direction.getStepY() + (eye.z - center.z) * direction.getStepZ();
            if (toward > 0.5) return direction;
        }
        return null;
    }

    /** One of the table's corners can be seen. */
    private static boolean visible(LocalPlayer player, BlockPos pos) {
        Vec3 eye = player.getEyePosition();
        for (double x : new double[]{0.05, 0.95}) {
            for (double y : new double[]{0.05, 0.95}) {
                for (double z : new double[]{0.05, 0.95}) {
                    Vec3 corner = new Vec3(pos.getX() + x, pos.getY() + y, pos.getZ() + z);
                    BlockHitResult hit = MC.level.clip(new ClipContext(eye, corner, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                    if (hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos)) return true;
                }
            }
        }
        return false;
    }
}
