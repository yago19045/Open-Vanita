package vanita.client.impl.management.managers;

import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.Profile;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.util.keyboard.BindMode;
import vanita.client.impl.util.log.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;

/**
 * Every module, and the set the AntiCheat mode shows: NORMAL and BOTH in Vanilla and NCP, GRIMV3 and BOTH in GrimV3.
 * The GUI, the HUD, the commands and the binds only see the shown set; the config sees every module.
 */
public class ModuleManager {

    private final List<Module> modules = new ArrayList<>();
    private final List<Module> normalView = new ArrayList<>();
    private final List<Module> grimView = new ArrayList<>();
    private final Map<Class<?>, Module> byClass = new HashMap<>();
    private final Map<String, Module> normalByName = new HashMap<>();
    private final Map<String, Module> grimByName = new HashMap<>();
    private final List<Runnable> profileListeners = new CopyOnWriteArrayList<>();
    private volatile boolean grim;

    /** Category, then name; of two twins the NORMAL one first, so the bind's owner registers before its borrower. */
    static final Comparator<Module> ORDER = Comparator.comparingInt((Module m) -> m.getCategory().ordinal())
            .thenComparing(Module::getName, String.CASE_INSENSITIVE_ORDER)
            .thenComparingInt(m -> m.getProfile().ordinal());

    public void initialize() {
        ServiceLoader.load(Module.class, ModuleManager.class.getClassLoader()).stream()
                .map(ServiceLoader.Provider::get)
                .sorted(ORDER)
                .forEach(this::register);
        grim = AntiCheat.grimV3();
    }

    public void register(Module module) {
        if (module == null || byClass.containsKey(module.getClass())) return;
        modules.add(module);
        byClass.put(module.getClass(), module);
        String key = module.getName().toLowerCase(java.util.Locale.ROOT);
        Profile profile = module.getProfile();
        if (profile != Profile.GRIMV3) {
            normalView.add(module);
            normalByName.put(key, module);
        }
        if (profile != Profile.NORMAL) {
            grimView.add(module);
            grimByName.put(key, module);
        }
        linkBind(module, key);
    }

    /** A GRIMV3 module and the NORMAL one of the same name share one bind, whichever registers first. */
    private void linkBind(Module module, String key) {
        if (module.getProfile() == Profile.GRIMV3) {
            Module twin = normalByName.get(key);
            if (twin != null && twin.getProfile() == Profile.NORMAL) module.shareBind(twin);
        } else if (module.getProfile() == Profile.NORMAL) {
            Module twin = grimByName.get(key);
            if (twin != null && twin.getProfile() == Profile.GRIMV3 && twin.getBindOwner() == null) twin.shareBind(module);
        }
    }

    public void unregister(Module module) {
        if (module == null) return;
        modules.remove(module);
        normalView.remove(module);
        grimView.remove(module);
        byClass.remove(module.getClass());
        String key = module.getName().toLowerCase(java.util.Locale.ROOT);
        normalByName.remove(key, module);
        grimByName.remove(key, module);
    }

    /** The modules the AntiCheat mode shows. */
    public List<Module> getModules() {
        return Collections.unmodifiableList(grim ? grimView : normalView);
    }

    /** Every module of both sets, for the config. */
    public List<Module> all() {
        return Collections.unmodifiableList(modules);
    }

    public Stream<Module> stream() {
        return getModules().stream();
    }

    public List<Module> getModulesByCategory(Module.Category category) {
        return stream().filter(m -> m.shownCategory() == category).toList();
    }

    public Module getModuleByName(String name) {
        return name == null ? null : (grim ? grimByName : normalByName).get(name.toLowerCase(java.util.Locale.ROOT));
    }

    @SuppressWarnings("unchecked")
    public <T extends Module> T get(Class<T> clazz) {
        return (T) byClass.get(clazz);
    }

    /** The GrimV3 set is shown. */
    public boolean isGrim() {
        return grim;
    }

    /** Whether the AntiCheat mode shows {@code module}. */
    public boolean isActive(Module module) {
        Profile profile = module.getProfile();
        return profile == Profile.BOTH || profile == (grim ? Profile.GRIMV3 : Profile.NORMAL);
    }

    /**
     * Shows the GrimV3 set or the normal one. Every module of both sets turns off, the shared ones stay as they are,
     * and the new set's Reverse modules turn on (Reverse is on unless the bind is held). A module or a listener that
     * throws is logged and the switch goes on.
     */
    public void setGrim(boolean value) {
        if (grim == value) return;
        try {
            for (Module module : modules) {
                if (module.getProfile() == Profile.BOTH || !module.isEnabled()) continue;
                try {
                    module.disable();
                } catch (Throwable t) {
                    Log.error("Failed to turn off {} on the AntiCheat mode change", module.getName(), t);
                }
            }
        } finally {
            grim = value;
            for (Module module : modules) {
                if (module.getProfile() == Profile.BOTH || module.isEnabled() || !isActive(module)) continue;
                if (module.bindMode.get() != BindMode.Reverse) continue;
                try {
                    module.enable();
                } catch (Throwable t) {
                    Log.error("Failed to turn on {} on the AntiCheat mode change", module.getName(), t);
                }
            }
            for (Runnable listener : profileListeners) {
                try {
                    listener.run();
                } catch (Throwable t) {
                    Log.error("An AntiCheat mode listener failed", t);
                }
            }
        }
    }

    /** Runs {@code listener} after each change of the shown set. */
    public void onProfileChange(Runnable listener) {
        profileListeners.add(listener);
    }
}
