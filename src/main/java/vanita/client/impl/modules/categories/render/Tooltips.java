package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult.Success;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientBundleTooltip;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.RegistryOps;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.component.Bees;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity.Occupant;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.joml.Matrix3x2fStack;
import vanita.client.impl.event.events.AbstractContainerScreenRenderTooltipEvent;
import vanita.client.impl.event.events.DisconnectEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.render.tooltips.BundleTooltipComponent;
import vanita.client.impl.modules.categories.render.tooltips.ContainerTooltipComponent;
import vanita.client.impl.modules.categories.render.tooltips.CountingDataOutput;
import vanita.client.impl.modules.categories.render.tooltips.MapTooltipComponent;
import vanita.client.impl.modules.categories.render.tooltips.ShulkerBoxItemPreview;
import vanita.client.impl.modules.categories.render.tooltips.ShulkerPreviewScreen;
import vanita.client.impl.setting.settings.BooleanSetting;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@AutoService(Module.class)
public class Tooltips extends Module {
    public static Tooltips INSTANCE;

    public final BooleanSetting colored = bool("Colored", "Tint tooltip border to match the shulker color", true);
    public final BooleanSetting majorityItem = bool("MajorityItem", "Draw the majority item icon on shulker boxes", false);
    public final BooleanSetting keepText = bool("KeepText", "Keep item text when drawing container/map preview", true);
    public final BooleanSetting shulkerContent = bool("ShulkerContent", "Draw 3x9 contents grid in shulker box tooltips", true);
    public final BooleanSetting bundleContent = bool("BundleContent", "Draw custom bundle contents grid", true);
    public final BooleanSetting beeNest = bool("BeeNest", "Show bee occupants and flower position", false);
    public final BooleanSetting mapOverlay = bool("MapOverlay", "Draw rendered map preview for map items", true);
    public final BooleanSetting size = bool("Size", "Show serialized item byte size in tooltip", false);

    public final List<ShulkerBoxItemPreview> inventoryContainerSnapshots = Collections.synchronizedList(new ArrayList<>());
    private Color tooltipColor;

    private static final int SHULKER_SLOT_COUNT = 27;
    private static final float ITEM_PREVIEW_SCALE = 0.625F;
    private static final float ITEM_PREVIEW_OFFSET_X = 11.0F;

    public Tooltips() {
        super("Tooltips", "Draws advanced tooltips on items", Category.RENDER);
        INSTANCE = this;
        listen(AbstractContainerScreenRenderTooltipEvent.class, this::onRenderTooltip);
        listen(DisconnectEvent.class, event -> setTooltipColor(null));
    }

    public static boolean isAltDown() {
        return InputConstants.isKeyDown(InputConstants.KEY_LALT);
    }

    public boolean shouldInspectContents(ItemStack stack) {
        if (!isEnabled() || !isAltDown()) {
            return false;
        }

        if (shulkerContent.get()) {
            if (stack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof ShulkerBoxBlock) {
                return true;
            }
        }

        if (bundleContent.get()) {
            if (stack.is(ItemTags.BUNDLES)) {
                return true;
            }
        }

        return false;
    }

    public Color getTooltipColor() {
        return !colored.get() ? null : tooltipColor;
    }

    public void setTooltipColor(Color color) {
        this.tooltipColor = color;
    }

    @Override
    public void onDisable() {
        setTooltipColor(null);
        inventoryContainerSnapshots.clear();
    }

    @Override
    public void onTick() {
        if (majorityItem.get() && MC.player != null && MC.player.containerMenu != null) {
            inventoryContainerSnapshots.clear();
            for (Slot slot : MC.player.containerMenu.slots) {
                ShulkerBoxItemPreview preview = ShulkerBoxItemPreview.create(slot.getItem());
                if (preview != null) {
                    inventoryContainerSnapshots.add(preview);
                }
            }
        }
    }

    private void onRenderTooltip(AbstractContainerScreenRenderTooltipEvent event) {
        if (!(event.getScreen() instanceof AbstractContainerScreen<?>)) return;
        Slot focusedSlot = event.getSlot();
        if (focusedSlot == null || !focusedSlot.hasItem()) {
            setTooltipColor(null);
            return;
        }

        ItemStack hoveredStack = focusedSlot.getItem();
        NonNullList<ItemStack> containerItems = NonNullList.withSize(SHULKER_SLOT_COUNT, ItemStack.EMPTY);

        // Color selection for shulker box
        if (hoveredStack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof ShulkerBoxBlock shulkerBlock) {
            if (shulkerBlock.getColor() != null) {
                Color baseColor = new Color(shulkerBlock.getColor().getMapColor().col, false);
                float[] rgbComponents = new float[3];
                baseColor.getColorComponents(rgbComponents);
                setTooltipColor(new Color(rgbComponents[0], rgbComponents[1], rgbComponents[2], 0.75F));
            } else {
                setTooltipColor(null);
            }
        } else {
            setTooltipColor(null);
        }

        // Bundle component
        BundleTooltipComponent bundleComponent = BundleTooltipComponent.fromSlot(focusedSlot);
        if (bundleComponent != null && bundleContent.get()) {
            event.getTooltipComponents().removeIf(component -> component instanceof ClientBundleTooltip);
            event.getTooltipComponents().add(bundleComponent);
        }

        // Shulker container contents
        ItemContainerContents containedItems = hoveredStack.get(DataComponents.CONTAINER);
        if (containedItems != null) {
            List<ItemStack> contentList = containedItems.itemCopies().toList();
            int slotCount = Math.min(contentList.size(), containerItems.size());
            for (int i = 0; i < slotCount; i++) {
                containerItems.set(i, contentList.get(i));
            }
        }
        readLegacyContainerItems(hoveredStack, containerItems);

        if (!containerItems.stream().allMatch(ItemStack::isEmpty) && shulkerContent.get()) {
            if (MC.mouseHandler.isMiddlePressed()) {
                if (!(event.getScreen() instanceof ShulkerPreviewScreen) && MC.player != null) {
                    Inventory menuInventory = MC.player.getInventory();
                    ShulkerBoxMenu previewMenu = new ShulkerBoxMenu(1337, menuInventory,
                            new SimpleContainer(containerItems.toArray(new ItemStack[SHULKER_SLOT_COUNT])));
                    Component previewTitle = hoveredStack.getHoverName();
                    ShulkerPreviewScreen previewScreen = new ShulkerPreviewScreen(previewMenu, menuInventory, previewTitle, event.getScreen());
                    MC.gui.setScreen(previewScreen);
                }
            }

            if (keepText.get()) {
                event.getTooltipComponents().add(new ContainerTooltipComponent(containerItems));
            } else {
                event.getTooltipComponents().clear();
                Component containerTitle = hoveredStack.getHoverName();
                event.getTooltipComponents().addAll(List.of(
                        ClientTooltipComponent.create(containerTitle.getVisualOrderText()),
                        new ContainerTooltipComponent(containerItems)
                ));
            }
        }

        // Map item preview
        if (hoveredStack.is(Items.FILLED_MAP) && mapOverlay.get()) {
            MapId mapIdData = hoveredStack.get(DataComponents.MAP_ID);
            int mapId = mapIdData == null ? -1 : mapIdData.id();
            MapItemSavedData mapData = mapId == -1 || MC.level == null ? null : MapItem.getSavedData(mapIdData, MC.level);
            if (mapData != null) {
                if (!keepText.get()) {
                    event.getTooltipComponents().clear();
                    Component mapTitle = hoveredStack.getHoverName();
                    event.getTooltipComponents().addAll(List.of(
                            ClientTooltipComponent.create(mapTitle.getVisualOrderText()),
                            new MapTooltipComponent(mapId, mapData)
                    ));
                } else {
                    event.getTooltipComponents().add(new MapTooltipComponent(mapId, mapData));
                }

                MutableComponent hint = Component.literal("Hold Left-Alt to hide item amount.")
                        .withStyle(style -> style.applyFormat(ChatFormatting.YELLOW));
                event.getTooltipComponents().add(ClientTooltipComponent.create(hint.getVisualOrderText()));
            }
        }

        // Bee occupants
        Bees bees = hoveredStack.get(DataComponents.BEES);
        if (bees != null && beeNest.get()) {
            for (Occupant occupant : bees.bees()) {
                CompoundTag beeTag = occupant.entityData().copyTagWithoutId();
                if (beeTag.contains("FlowerPos")) {
                    Optional<BlockPos> flowerResult = beeTag.read("flower_pos", BlockPos.CODEC);
                    BlockPos flowerPosition = flowerResult.orElse(null);
                    if (flowerPosition != null) {
                        Component flowerComponent = Component.literal("Position " + flowerPosition.toShortString());
                        event.getTooltipComponents().add(ClientTooltipComponent.create(flowerComponent.getVisualOrderText()));
                    }
                }
            }
        }

        // Serialized size
        if (size.get() && MC.player != null) {
            CountingDataOutput counter = new CountingDataOutput();
            Provider registries = MC.player.registryAccess();
            RegistryOps<Tag> registryOps = registries.createSerializationContext(NbtOps.INSTANCE);
            if (ItemStack.CODEC.encodeStart(registryOps, hoveredStack) instanceof Success<Tag> encodedItem) {
                try {
                    encodedItem.value().write(counter);
                    Component sizeComponent = Component.literal(formatSize(counter.getByteCount()));
                    event.getTooltipComponents().add(ClientTooltipComponent.create(sizeComponent.getVisualOrderText()));
                } catch (Throwable ignored) {
                }
            }
        }
    }

    public void renderItemPreview(GuiGraphicsExtractor graphics, ItemStack stack, float x, float y) {
        Matrix3x2fStack pose = graphics.pose();
        pose.pushMatrix();
        pose.scale(ITEM_PREVIEW_SCALE, ITEM_PREVIEW_SCALE);
        pose.translate(ITEM_PREVIEW_OFFSET_X, 0.0F);
        int itemX = (int) (x / ITEM_PREVIEW_SCALE);
        int itemY = (int) (y / ITEM_PREVIEW_SCALE);
        graphics.item(stack, itemX, itemY);
        pose.popMatrix();
    }

    private String formatSize(long bytes) {
        long kb = bytes / 1024L;
        long mb = kb / 1024L;
        if (mb > 0L) {
            return String.format("%,d MB", mb);
        } else if (kb > 0L) {
            return String.format("%,d KB", kb);
        } else {
            return String.format("%,d B", bytes);
        }
    }

    private void readLegacyContainerItems(ItemStack stack, List<ItemStack> slots) {
        if (MC.player == null) return;
        Provider registries = MC.player.registryAccess();
        RegistryOps<Tag> registryOps = registries.createSerializationContext(NbtOps.INSTANCE);
        CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
        if (customData == null) return;

        CompoundTag rootTag = customData.copyTag();
        if (!rootTag.contains("BlockEntityTag")) return;
        CompoundTag blockEntityTag = rootTag.getCompoundOrEmpty("BlockEntityTag");
        if (!blockEntityTag.contains("Items")) return;

        ListTag itemTags = blockEntityTag.getListOrEmpty("Items");
        int slotCount = Math.min(itemTags.size(), slots.size());
        for (int index = 0; index < slotCount; index++) {
            CompoundTag itemTag = itemTags.getCompoundOrEmpty(index);
            String itemId = itemTag.getStringOr("id", "minecraft:air");
            if (itemId.equals("minecraft:air")) continue;

            if (ItemStack.CODEC.parse(registryOps, itemTag) instanceof Success<ItemStack> parsed) {
                ItemStack item = parsed.value();
                if (itemTag.contains("Count")) {
                    byte count = itemTag.getByteOr("Count", (byte) 0);
                    if (count <= 0) continue;
                    item.setCount(count);
                }
                slots.set(index, item);
            }
        }
    }
}
