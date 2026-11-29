package vanita.client.mixin;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LocalPlayer.class)
public interface LocalPlayerAccessor {
    /** The rotation vanilla thinks the server has; sendPosition sends a new one when the real one differs. */
    @Accessor("yRotLast")
    void vanita$setYRotLast(float yaw);

    @Accessor("xRotLast")
    void vanita$setXRotLast(float pitch);

    @Accessor("yRotLast")
    float vanita$getYRotLast();

    @Accessor("xRotLast")
    float vanita$getXRotLast();

    /** The last position sendPosition sent: where the server has the player. */
    @Accessor("xLast")
    double vanita$getXLast();

    @Accessor("yLast")
    double vanita$getYLast();

    @Accessor("zLast")
    double vanita$getZLast();

    /** The onGround and horizontalCollision of the last movement packet sendPosition sent. */
    @Accessor("lastOnGround")
    boolean vanita$getLastOnGround();

    @Accessor("lastHorizontalCollision")
    boolean vanita$getLastHorizontalCollision();

    /** The sprint state the server was last sent. */
    @Accessor("wasSprinting")
    boolean vanita$getWasSprinting();
}
