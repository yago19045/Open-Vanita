package vanita.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vanita.client.impl.event.Events;
import vanita.client.impl.event.events.AbstractContainerScreenRenderTooltipEvent;
import vanita.client.impl.modules.categories.player.InventoryTweaks;
import vanita.client.impl.modules.categories.render.Tooltips;
import vanita.client.impl.modules.categories.render.tooltips.ContainerTooltipComponent;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@Mixin(AbstractContainerScreen.class)
public abstract class MixinAbstractContainerScreen {

    @Shadow
    @Nullable
    protected Slot hoveredSlot;

    @Shadow
    private @Nullable Slot getHoveredSlot(double x, double y) {
        return null;
    }

    @Shadow
    protected abstract void slotClicked(Slot slot, int index, int button, ContainerInput type);

    @Unique
    private int vanita$mouseX;
    @Unique
    private int vanita$mouseY;
    @Unique
    private int vanita$tooltipX;
    @Unique
    private int vanita$tooltipY;
    @Unique
    private Slot vanita$cachedHoveredSlot;
    @Unique
    private MapItemSavedData vanita$slotMapData;
    @Unique
    private int vanita$slotMapId;

    @Inject(method = "extractContents", at = @At("HEAD"))
    private void vanita$captureHoveredSlotAndMouse(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (!Tooltips.isAltDown()) {
            this.vanita$cachedHoveredSlot = this.hoveredSlot;
        }
        this.vanita$mouseX = mouseX;
        this.vanita$mouseY = mouseY;
    }

    @Inject(method = "getHoveredSlot", at = @At("HEAD"), cancellable = true)
    private void vanita$useInspectedHoveredSlot(double mouseX, double mouseY, CallbackInfoReturnable<Slot> cir) {
        Tooltips tooltips = Tooltips.INSTANCE;
        if (tooltips != null && this.vanita$cachedHoveredSlot != null
                && tooltips.shouldInspectContents(this.vanita$cachedHoveredSlot.getItem())) {
            cir.setReturnValue(this.vanita$cachedHoveredSlot);
        }
    }

    @ModifyExpressionValue(
            method = "mouseClicked",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;hasClickedOutside(DDII)Z")
    )
    public boolean vanita$keepInspectedClickInside(boolean originalOutside) {
        Tooltips tooltips = Tooltips.INSTANCE;
        if (tooltips != null && this.vanita$cachedHoveredSlot != null
                && tooltips.shouldInspectContents(this.vanita$cachedHoveredSlot.getItem())) {
            return false;
        }
        return originalOutside;
    }

    @WrapWithCondition(
            method = "extractTooltip",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;setTooltipForNextFrame(Lnet/minecraft/client/gui/Font;Ljava/util/List;Ljava/util/Optional;IILnet/minecraft/resources/Identifier;Z)V"
            )
    )
    private boolean vanita$renderTooltipWithEvent(
            GuiGraphicsExtractor graphics, Font font, List<Component> text, Optional<TooltipComponent> image,
            int tooltipX, int tooltipY, Identifier background, boolean focused
    ) {
        Tooltips tooltips = Tooltips.INSTANCE;
        if (tooltips == null || !tooltips.isEnabled()) {
            return true;
        }

        if (this.vanita$cachedHoveredSlot != null && tooltips.shouldInspectContents(this.vanita$cachedHoveredSlot.getItem())) {
            tooltipX = this.vanita$tooltipX;
            tooltipY = this.vanita$tooltipY;
        } else {
            this.vanita$tooltipX = tooltipX;
            this.vanita$tooltipY = tooltipY;
        }

        List<ClientTooltipComponent> components = new ArrayList<>(text.size() + 1);
        for (Component c : text) {
            components.add(ClientTooltipComponent.create(c.getVisualOrderText()));
        }
        image.ifPresent(i -> components.add(ClientTooltipComponent.create(i)));

        AbstractContainerScreenRenderTooltipEvent event = new AbstractContainerScreenRenderTooltipEvent(
                (Screen) (Object) this,
                this.vanita$cachedHoveredSlot,
                components,
                tooltipX,
                tooltipY,
                this.vanita$mouseX,
                this.vanita$mouseY
        );
        Events.post(event);

        if (!event.isCancelled()) {
            graphics.tooltip(font, event.getTooltipComponents(), event.getX(), event.getY(),
                    DefaultTooltipPositioner.INSTANCE, background, focused);
        }
        return false;
    }

    @Inject(method = "extractSlot", at = @At("HEAD"))
    private void vanita$captureSlotMapData(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        this.vanita$slotMapData = null;
        ItemStack stack = slot.getItem();
        if (stack.is(Items.FILLED_MAP)) {
            MapId mapId = stack.getOrDefault(DataComponents.MAP_ID, new MapId(-1));
            if (mapId.id() != -1 && MC.level != null) {
                this.vanita$slotMapId = mapId.id();
                this.vanita$slotMapData = MapItem.getSavedData(mapId, MC.level);
            }
        }
    }

    @WrapWithCondition(
            method = "extractSlot",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;item(Lnet/minecraft/world/item/ItemStack;III)V")
    )
    private boolean vanita$shouldRenderSlotItem(GuiGraphicsExtractor graphics, ItemStack stack, int itemX, int itemY, int seed) {
        Tooltips tooltips = Tooltips.INSTANCE;
        return tooltips == null || !tooltips.isEnabled() || !tooltips.mapOverlay.get() || this.vanita$slotMapData == null;
    }

    @WrapWithCondition(
            method = "extractSlot",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;itemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V")
    )
    private boolean vanita$renderMapOverlay(GuiGraphicsExtractor graphics, Font font, ItemStack stack, int itemX, int itemY, String countText) {
        Tooltips tooltips = Tooltips.INSTANCE;
        if (tooltips == null || !tooltips.isEnabled() || !tooltips.mapOverlay.get() || this.vanita$slotMapData == null) {
            return true;
        }
        ContainerTooltipComponent.renderMapOverlay(graphics, this.vanita$slotMapData, this.vanita$slotMapId, itemX, itemY);
        if (!Tooltips.isAltDown()) {
            graphics.itemDecorations(font, stack, itemX, itemY);
        }
        return false;
    }

    /** InventoryTweaks FastMove: the click itself moves the first slot, so the drag starts after it. */
    @Inject(method = "mouseClicked", at = @At("HEAD"))
    private void vanita$fastMoveStart(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        InventoryTweaks.onScreenClick(getHoveredSlot(event.x(), event.y()));
    }

    /** InventoryTweaks FastMove: each slot the mouse is dragged over. */
    @Inject(method = "mouseDragged", at = @At("HEAD"), cancellable = true)
    private void vanita$fastMove(MouseButtonEvent event, double dx, double dy, CallbackInfoReturnable<Boolean> cir) {
        Slot hovered = getHoveredSlot(event.x(), event.y());
        if (InventoryTweaks.onScreenDrag((AbstractContainerScreen<?>) (Object) this, event, hovered,
                slot -> slotClicked(slot, slot.index, 0, ContainerInput.QUICK_MOVE))) cir.setReturnValue(true);
    }
}
