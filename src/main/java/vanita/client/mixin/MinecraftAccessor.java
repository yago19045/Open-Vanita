package vanita.client.mixin;

import com.mojang.authlib.minecraft.UserApiService;
import com.mojang.authlib.services.ProfileResult;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.multiplayer.ProfileKeyPairManager;
import net.minecraft.client.multiplayer.chat.report.ReportingContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.concurrent.CompletableFuture;

/** The session fields the alt manager swaps. They are final in vanilla, hence @Mutable on the setters. */
@Mixin(Minecraft.class)
public interface MinecraftAccessor {
    @Mutable
    @Accessor("user")
    void vanita$setUser(User user);

    @Accessor("profileFuture")
    CompletableFuture<ProfileResult> vanita$profileFuture();

    @Mutable
    @Accessor("profileFuture")
    void vanita$setProfileFuture(CompletableFuture<ProfileResult> future);

    @Accessor("userApiService")
    UserApiService vanita$userApiService();

    @Mutable
    @Accessor("userApiService")
    void vanita$setUserApiService(UserApiService service);

    /** allowsMultiplayer(), multiplayerBan() and computeChatAbilities() read it. */
    @Accessor("userPropertiesFuture")
    CompletableFuture<UserApiService.UserProperties> vanita$userPropertiesFuture();

    @Mutable
    @Accessor("userPropertiesFuture")
    void vanita$setUserPropertiesFuture(CompletableFuture<UserApiService.UserProperties> future);

    @Accessor("profileKeyPairManager")
    ProfileKeyPairManager vanita$profileKeyPairManager();

    @Mutable
    @Accessor("profileKeyPairManager")
    void vanita$setProfileKeyPairManager(ProfileKeyPairManager manager);

    @Accessor("reportingContext")
    void vanita$setReportingContext(ReportingContext context);

    /** MultiTask's hit while an item is in use. */
    @Invoker("startAttack")
    boolean vanita$startAttack();

    /** FastUse: the right-click wait left. */
    @Accessor("rightClickDelay")
    int vanita$rightClickDelay();

    /** Reach LiquidPlace waits like a vanilla place. */
    @Accessor("rightClickDelay")
    void vanita$setRightClickDelay(int delay);

    /** ElytraFly GrimDurability: the right click held back while the elytra was off. */
    @Invoker("startUseItem")
    void vanita$startUseItem();
}
