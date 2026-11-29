package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.Priority;
import vanita.client.impl.event.events.TickEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Sydney's HitboxDesync: puts you a hair over 0.2 blocks from the middle of your block, towards the side you are on,
 * so your box sits on the edge where other clients' hitbox math rounds it wrong. Alternating nudges it back and forth
 * now and then, which confuses other clients' predictions further.
 */
@AutoService(Module.class)
public class HitboxDesync extends Module {
    private static final double EDGE_X = 0.20000000009497754;
    private static final double EDGE_Z = 0.2000000000949811;

    public final BooleanSetting alternating = bool("Alternating", "Moves the box back and forth now and then", false);
    public final BooleanSetting minimal = bool("Minimal", "A smaller back and forth, for servers that need it", alternating::get, false);
    public final BooleanSetting specific = bool("Specific", "A faster back and forth, against some clients", alternating::get, false);
    public final BooleanSetting selfDisable = bool("SelfDisable", "Turns off once the box is moved", () -> !alternating.get(), true);
    public final BooleanSetting jumpDisable = bool("JumpDisable", "Turns off when your height changes", alternating::get, true);

    private double startY;
    private long lastShift;

    public HitboxDesync() {
        super("HitboxDesync", "Offsets your position to break other clients' hitbox math", Category.MISC);
        listen(TickEvent.class, Priority.HIGHEST, e -> desync());
    }

    @Override
    public void onEnable() {
        if (MC.player == null || MC.level == null) {
            disable();
            return;
        }
        startY = MC.player.getY();
        lastShift = System.currentTimeMillis();
    }

    private void desync() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || (alternating.get() && jumpDisable.get() && player.getY() != startY)) {
            disable();
            return;
        }
        Vec3 centre = Vec3.atCenterOf(player.blockPosition());
        double offset = minimal.get() ? 0.001 : 0.002;
        long timeout = specific.get() ? 500 : 1500;
        long now = System.currentTimeMillis();
        boolean shift = now - lastShift >= timeout && alternating.get() && !player.isShiftKeyDown();
        int sx = centre.x - player.getX() > 0 ? 1 : -1;
        int sz = centre.z - player.getZ() > 0 ? 1 : -1;
        double x = centre.x + (shift ? offset : 0) * sx - EDGE_X * sx;
        double z = centre.z + (shift ? offset : 0) * sz - EDGE_Z * sz;
        player.setPos(x, player.getY(), z);
        if (now - lastShift >= timeout) lastShift = now;
        if (selfDisable.get() && !alternating.get()) disable();
    }
}
