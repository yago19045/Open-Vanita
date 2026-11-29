package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.NumberSetting;

/**
 * Keeps a crawling enemy crawling (Mio's FishTrap): a block over the head of anyone in the one block high pose, so
 * they cannot stand up.
 */
@AutoService(Module.class)
public class FishTrap extends AutoTrap {
    /** A box this low is crawling or swimming. */
    private static final double CRAWL_HEIGHT = 1.0;

    public final NumberSetting extrapolation = num("Extrapolation", "Ticks ahead to place, where they are going", 0, 6, 0, 1, "None", null);

    public FishTrap() {
        super("FishTrap", "Traps your enemies in the crawling pose", false);
        hide(targets, head, face, legs, logout);
        ownSettingsFirst();
    }

    @Override
    protected boolean wantsHead() {
        return true;
    }

    @Override
    protected boolean wantsFace() {
        return false;
    }

    @Override
    protected boolean wantsLegs() {
        return false;
    }

    @Override
    protected boolean valid(LocalPlayer player, Player other) {
        return other.getBoundingBox().getYsize() <= CRAWL_HEIGHT && super.valid(player, other);
    }

    /** With Extrapolation, where their last tick of movement carries them. */
    @Override
    protected AABB box(Player other) {
        int ticks = extrapolation.getInt();
        if (ticks == 0) return other.getBoundingBox();
        return other.getBoundingBox().move((other.getX() - other.xo) * ticks, 0, (other.getZ() - other.zo) * ticks);
    }
}
