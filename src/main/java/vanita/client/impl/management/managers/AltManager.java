package vanita.client.impl.management.managers;

import com.mojang.authlib.minecraft.UserApiService;
import com.mojang.authlib.services.MinecraftServicesDiscoveryService;
import com.mojang.authlib.services.ProfileResult;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.multiplayer.ProfileKeyPairManager;
import net.minecraft.client.multiplayer.chat.report.ReportEnvironment;
import net.minecraft.client.multiplayer.chat.report.ReportingContext;
import net.minecraft.util.Util;
import vanita.client.EntryPoint;
import vanita.client.impl.management.alts.Alt;
import vanita.client.impl.management.alts.AltFile;
import vanita.client.impl.management.alts.AltList;
import vanita.client.impl.management.alts.MicrosoftAuth;
import vanita.client.impl.util.log.Log;
import vanita.client.mixin.MinecraftAccessor;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * The accounts in {@code <gameDir>/vanita/alts.json} and the session swap. The file holds refresh tokens: its content
 * is never logged. Saved only when the list changes. Client thread.
 */
public class AltManager {
    private final Path file = Minecraft.getInstance().gameDirectory.toPath()
            .resolve(EntryPoint.MOD_ID).resolve("alts.json");
    private AltList list = new AltList();

    /**
     * alts.json exists but could not be read (locked, access denied, failed move to .broken). Saving would overwrite
     * the refresh tokens still in it, so nothing is written for the rest of the session.
     */
    private boolean loadFailed;
    private boolean saveBlockedLogged;

    /**
     * Built once, lazily, only to create user API services for Microsoft accounts. The services key set is disabled,
     * so unlike the game's own discovery service it fetches and schedules no public keys.
     */
    private MinecraftServicesDiscoveryService authService;

    /** What the game started with, captured on the first switch so Restore puts it all back. */
    private Original original;

    private record Original(User user, CompletableFuture<ProfileResult> profileFuture, UserApiService api,
                            CompletableFuture<UserApiService.UserProperties> properties,
                            ProfileKeyPairManager keys, ReportingContext reporting) {
    }

    public void load() {
        try {
            AltFile.Loaded loaded = AltFile.load(file);
            list = loaded.list();
            loadFailed = false;
            if (loaded.recovered()) Log.warn("alts.json was unreadable; moved to alts.json.broken and started empty");
        } catch (IOException e) {
            Log.error("Could not read alts.json ({}); starting with no accounts and not saving this session",
                    e.getClass().getSimpleName());
            list = new AltList();
            loadFailed = true;
        }
    }

    /** True when alts.json could not be read: changes stay in memory and are never written over it. */
    public boolean loadFailed() {
        return loadFailed;
    }

    public void save() {
        if (loadFailed) {
            if (!saveBlockedLogged) {
                Log.warn("Not saving alts.json: it could not be read at startup");
                saveBlockedLogged = true;
            }
            return;
        }
        try {
            AltFile.save(file, list);
        } catch (IOException e) {
            Log.error("Could not write alts.json ({})", e.getClass().getSimpleName());
        }
    }

    public List<Alt> all() {
        return list.all();
    }

    /** False when the name is invalid or already on the list; nothing is saved then. */
    public boolean addOffline(String name) {
        if (!Alt.validName(name) || !list.add(Alt.offline(name))) return false;
        save();
        return true;
    }

    public void upsert(Alt alt) {
        list.upsert(alt);
        save();
    }

    public void remove(Alt alt) {
        if (list.remove(alt)) save();
    }

    public boolean switched() {
        return original != null;
    }

    public String currentName() {
        return Minecraft.getInstance().getUser().getName();
    }

    /** True when the game is playing as this account right now. */
    public boolean isCurrent(Alt alt) {
        User user = Minecraft.getInstance().getUser();
        return alt.getUuid() != null ? alt.getUuid().equals(user.getProfileId()) : alt.getName().equalsIgnoreCase(user.getName());
    }

    /** Switches to the account. False inside a world, or for a Microsoft account that still needs its refresh. */
    public boolean apply(Alt alt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null || alt.needsRefresh() || alt.getUuid() == null) return false;
        MinecraftAccessor access = (MinecraftAccessor) mc;
        if (original == null) {
            original = new Original(mc.getUser(), access.vanita$profileFuture(), access.vanita$userApiService(),
                    access.vanita$userPropertiesFuture(), access.vanita$profileKeyPairManager(),
                    mc.getReportingContext());
        }

        boolean online = alt.getType() == Alt.Type.MICROSOFT;
        User user = online
                ? new User(alt.getName(), alt.getUuid(), alt.getAccessToken(), Optional.ofNullable(alt.getXuid()),
                        Optional.of(MicrosoftAuth.CLIENT_ID))
                : new User(alt.getName(), alt.getUuid(), "0", Optional.empty(), Optional.empty());

        access.vanita$setUser(user);
        // A null profile makes getGameProfile() build the profile from the new user, so the name and skin follow.
        access.vanita$setProfileFuture(CompletableFuture.completedFuture(null));
        rebuildUserServices(mc, access, user, online);
        return true;
    }

    /** Back to the account the game started with. False inside a world or when nothing was switched. */
    public boolean restoreOriginal() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null || original == null) return false;
        MinecraftAccessor access = (MinecraftAccessor) mc;
        access.vanita$setUser(original.user());
        access.vanita$setProfileFuture(original.profileFuture());
        access.vanita$setUserApiService(original.api());
        access.vanita$setUserPropertiesFuture(original.properties());
        access.vanita$setProfileKeyPairManager(original.keys());
        access.vanita$setReportingContext(original.reporting());
        original = null;
        return true;
    }

    /**
     * Without this the chat-signing keys and the user properties (multiplayer allowed, bans, chat abilities) stay the
     * original account's, and a secure-chat server kicks the alt on its first message. A failure keeps the switch and
     * leaves the account offline-like: chat signing off, offline properties.
     */
    private void rebuildUserServices(Minecraft mc, MinecraftAccessor access, User user, boolean online) {
        UserApiService api = UserApiService.OFFLINE;
        ProfileKeyPairManager keys = ProfileKeyPairManager.EMPTY_KEY_MANAGER;
        if (online) {
            try {
                if (authService == null) authService = MinecraftServicesDiscoveryService.create(mc.getProxy(), false);
                api = authService.createUserApiService(user.getAccessToken());
                keys = ProfileKeyPairManager.create(api, user, mc.gameDirectory.toPath());
            } catch (Exception e) {
                Log.error("Could not rebuild chat keys for the new account ({})", e.getClass().getSimpleName());
                api = UserApiService.OFFLINE;
                keys = ProfileKeyPairManager.EMPTY_KEY_MANAGER;
            }
        }
        access.vanita$setUserApiService(api);
        access.vanita$setUserPropertiesFuture(properties(api));
        access.vanita$setProfileKeyPairManager(keys);
        access.vanita$setReportingContext(ReportingContext.create(ReportEnvironment.local(), api));
    }

    /**
     * Built the way the Minecraft constructor builds it (supplyAsync on the non-critical IO pool). Any failure,
     * not only AuthenticationException, falls back to the offline properties so join() never throws.
     */
    private static CompletableFuture<UserApiService.UserProperties> properties(UserApiService api) {
        if (api == UserApiService.OFFLINE) return CompletableFuture.completedFuture(UserApiService.OFFLINE_PROPERTIES);
        return CompletableFuture.supplyAsync(() -> {
            try {
                return api.fetchProperties();
            } catch (Exception e) {
                Log.error("Could not fetch user properties for the new account ({})", e.getClass().getSimpleName());
                return UserApiService.OFFLINE_PROPERTIES;
            }
        }, Util.nonCriticalIoPool());
    }
}
