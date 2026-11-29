package vanita.client.impl.gui.viewmodel;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import vanita.client.impl.modules.categories.render.ViewModel;
import vanita.client.impl.setting.settings.NumberSetting;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * Mio's ViewModel editor: the world stays visible and the mouse drags the hands. Left rotates, right moves, middle
 * scales; the scroll wheel works on the depth axis. Both hands move together unless Ctrl is held, then only the
 * one on that half of the screen (left half is the offhand). Ctrl+Z undoes, Delete resets, Esc goes back.
 */
public class ViewModelEditorScreen extends Screen {
    private enum Mode {NONE, ROTATE, MOVE, SCALE}

    /** Mouse pixels to setting units for move and scale; rotation takes one degree per pixel. */
    private static final double DRAG_UNIT = 0.005;
    private static final float SCROLL_STEP = 0.1f;
    private static final float SCROLL_DEGREES = 10.0f;
    private static final long SCROLL_GROUP_MS = 100;
    private static final int LINE = 0x64FFFFFF;
    private static final int TEXT = 0xB4FFFFFF;
    private static final List<String> HELP = List.of(
            "Left Click - Rotate", "Right Click - Move", "Middle Click - Scale",
            "Mouse Scroll - Move by Z", "Mouse Scroll + Shift - Rotate by Z", "Mouse Scroll + Alt - Scale by Z",
            "Hold Ctrl - Modify one", "Hold Shift - Lock axis", "Ctrl + Z - Undo", "Delete - Reset to defaults");

    private final ViewModel module;
    private final Screen parent;
    private final Deque<float[]> history = new ArrayDeque<>();
    private Mode mode = Mode.NONE;
    private float[] dragStart;
    private double startX;
    private double startY;
    private boolean offhandSide;
    private long lastScroll;

    public ViewModelEditorScreen(ViewModel module, Screen parent) {
        super(Component.literal("ViewModel"));
        this.module = module;
        this.parent = parent;
        dragStart = capture();
        history.push(dragStart);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** No blur or dim: the hands are what is being edited. */
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        int mid = width / 2;
        graphics.fill(mid - 1, 0, mid + 1, 48, LINE);
        int y = 52;
        for (String line : HELP) {
            graphics.centeredText(font, line, mid, y, TEXT);
            y += font.lineHeight + 1;
        }
        graphics.fill(mid - 1, y + 2, mid + 1, height, LINE);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        mode = switch (event.button()) {
            case InputConstants.MOUSE_BUTTON_LEFT -> Mode.ROTATE;
            case InputConstants.MOUSE_BUTTON_RIGHT -> Mode.MOVE;
            case InputConstants.MOUSE_BUTTON_MIDDLE -> Mode.SCALE;
            default -> Mode.NONE;
        };
        if (mode == Mode.NONE) return false;
        dragStart = capture();
        history.push(dragStart);
        offhandSide = event.x() < width / 2.0;
        startX = event.x();
        startY = event.y();
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        mode = Mode.NONE;
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (mode == Mode.NONE) return false;
        float horizontal = units(startX - event.x()) * (offhandSide ? -1 : 1);
        float vertical = units(startY - event.y());
        if (shift()) {
            if (Math.abs(horizontal) > Math.abs(vertical)) vertical = 0;
            else horizontal = 0;
        }
        switch (mode) {
            case MOVE -> {
                drag(InteractionHand.MAIN_HAND, module.position(InteractionHand.MAIN_HAND), 0, horizontal, vertical);
                drag(InteractionHand.OFF_HAND, module.position(InteractionHand.OFF_HAND), 3, horizontal, vertical);
            }
            case SCALE -> {
                drag(InteractionHand.MAIN_HAND, module.scale(InteractionHand.MAIN_HAND), 6, -horizontal, vertical);
                drag(InteractionHand.OFF_HAND, module.scale(InteractionHand.OFF_HAND), 9, -horizontal, vertical);
            }
            case ROTATE -> {
                float yaw = (float) (horizontal / DRAG_UNIT);
                float pitch = (float) (vertical / DRAG_UNIT);
                rotate(InteractionHand.MAIN_HAND, 12, pitch, yaw);
                rotate(InteractionHand.OFF_HAND, 15, pitch, yaw);
            }
            default -> {
            }
        }
        return true;
    }

    /** X and Y of {@code hand} from where the drag started; skipped for the other hand while Ctrl is held. */
    private void drag(InteractionHand hand, NumberSetting[] axes, int at, float horizontal, float vertical) {
        if (!edits(hand, offhandSide)) return;
        axes[0].set(dragStart[at] + horizontal);
        axes[1].set(dragStart[at + 1] + vertical);
    }

    private void rotate(InteractionHand hand, int at, float pitch, float yaw) {
        if (!edits(hand, offhandSide)) return;
        NumberSetting[] axes = module.rotation(hand);
        axes[0].set(ViewModel.wrapDegrees(dragStart[at] + pitch));
        axes[1].set(ViewModel.wrapDegrees(dragStart[at + 1] + yaw));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY == 0) return false;
        long now = System.currentTimeMillis();
        if (now - lastScroll > SCROLL_GROUP_MS) history.push(capture());
        lastScroll = now;
        boolean offhand = mouseX < width / 2.0;
        for (InteractionHand hand : InteractionHand.values()) {
            if (!edits(hand, offhand)) continue;
            if (shift()) {
                NumberSetting roll = module.rotation(hand)[2];
                roll.set(ViewModel.wrapDegrees(roll.getFloat() + (float) scrollY * SCROLL_DEGREES));
            } else {
                NumberSetting depth = (alt() ? module.scale(hand) : module.position(hand))[2];
                depth.set(depth.getFloat() - (float) scrollY * SCROLL_STEP);
            }
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_Z && ctrl()) {
            float[] last = history.size() > 1 ? history.pop() : history.peek();
            if (last != null) apply(last);
            return true;
        }
        if (event.key() == InputConstants.KEY_DELETE) {
            history.push(capture());
            for (InteractionHand hand : InteractionHand.values()) {
                for (NumberSetting setting : module.position(hand)) setting.reset();
                for (NumberSetting setting : module.scale(hand)) setting.reset();
                for (NumberSetting setting : module.rotation(hand)) setting.reset();
            }
            dragStart = capture();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    /** Without Ctrl both hands change; with it only the hand on the side the mouse is on. */
    private static boolean edits(InteractionHand hand, boolean offhandSide) {
        return !ctrl() || (hand == InteractionHand.OFF_HAND) == offhandSide;
    }

    private static float units(double pixels) {
        return (float) (Math.floor(pixels * DRAG_UNIT * 100.0) / 100.0);
    }

    /** Position, scale and rotation of both hands, in the order 0-2 main pos, 3-5 off pos, 6-11 scales, 12-17 rotations. */
    private float[] capture() {
        float[] values = new float[18];
        int i = 0;
        for (NumberSetting[] group : groups()) for (NumberSetting setting : group) values[i++] = setting.getFloat();
        return values;
    }

    private void apply(float[] values) {
        int i = 0;
        for (NumberSetting[] group : groups()) for (NumberSetting setting : group) setting.set(values[i++]);
        dragStart = values;
    }

    private NumberSetting[][] groups() {
        return new NumberSetting[][]{
                module.position(InteractionHand.MAIN_HAND), module.position(InteractionHand.OFF_HAND),
                module.scale(InteractionHand.MAIN_HAND), module.scale(InteractionHand.OFF_HAND),
                module.rotation(InteractionHand.MAIN_HAND), module.rotation(InteractionHand.OFF_HAND)};
    }

    private static boolean shift() {
        return InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
    }

    private static boolean ctrl() {
        return InputConstants.isKeyDown(InputConstants.KEY_LCONTROL) || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL);
    }

    private static boolean alt() {
        return InputConstants.isKeyDown(InputConstants.KEY_LALT) || InputConstants.isKeyDown(InputConstants.KEY_RALT);
    }
}
