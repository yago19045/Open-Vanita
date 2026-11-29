package vanita.client.impl.modules;

import vanita.client.impl.modules.categories.client.GUI;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import lombok.Getter;
import lombok.Setter;
import vanita.client.impl.event.Event;
import vanita.client.impl.event.Priority;
import vanita.client.impl.event.Subscriptions;
import vanita.client.impl.event.events.*;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.categories.client.Notification;
import vanita.client.impl.setting.Setting;
import vanita.client.impl.setting.settings.*;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.keyboard.BindMode;

public abstract class Module {

    @Getter
    private final String name;
    @Getter
    private final String description;
    @Getter
    private final Category category;
    @Getter
    private volatile boolean enabled;
    @Getter
    private final List<Setting<?>> settings = new ArrayList<>();
    @Setter
    @Getter
    private boolean hidden = false;

    private final int id;

    private final Subscriptions subscriptions = new Subscriptions();

    /** The NORMAL module whose bind this GRIMV3 one uses, or null. */
    private Module bindOwner;

    public BindSetting bind = register(new BindSetting("Bind", "module's bind", -1));
    /** Set by right-clicking the Bind button, so it has no row of its own. */
    public EnumSetting<BindMode> bindMode = enm("Bind Mode", "Toggle on press, on only while held, or on except while held", () -> false, BindMode.Toggle);
    public BooleanSetting drawn = register(new BooleanSetting("Drawn", "module's drawn state", true));
    public BooleanSetting debug = register(new BooleanSetting("Debug", "", () -> false, false));

    public Module(String name, String description, Category category) {
        this.name = name;
        this.description = description;
        this.category = category;
        this.id = Objects.hash(name);

        listen(TickEvent.class, e -> {
            onTick();
        });
        listen(UpdateEvent.class, e -> {
            onUpdate(e);
        });
        listen(RenderBlockOutlineEvent.class, this::onRenderBlockOutline);
        listen(Render2DEvent.class, this::onRender2D);
        listen(Render3DEvent.class, this::onRender3D);
    }

    /**
     * Declares a listener that is active only while this module is enabled.
     * Call it from the constructor or a field initializer; a call while enabled registers immediately.
     * Dispatch is by exact event class: listen to {@code PacketEvent.Receive} or
     * {@code PacketEvent.Send}, never to {@code PacketEvent}.
     */
    protected final <T extends Event> void listen(Class<T> type, Consumer<T> action) {
        listen(type, Priority.NORMAL, action);
    }

    protected final <T extends Event> void listen(Class<T> type, Priority priority, Consumer<T> action) {
        subscriptions.add(type, priority, action);
    }

    public void onToggle() {
    }

    public void onEnable() {
    }

    public void onDisable() {
    }

    public void onTick() {
    }

    public void onUpdate(UpdateEvent event) {
    }

    public void onRenderBlockOutline(RenderBlockOutlineEvent event) {
    }

    public void onRender2D(Render2DEvent event) {
    }

    public void onRender3D(Render3DEvent event) {
    }

    /**
     * Whether a config brings this module back enabled. A module that opens a screen is off: at startup there is no
     * window to open it on yet.
     */
    public boolean restoresEnabled() {
        return true;
    }

    /**
     * Whether the module is on when a config says nothing about it (a config saved before the module existed). A
     * module that answers true also turns itself on in its constructor, so a new default config saves it on.
     */
    public boolean enabledByDefault() {
        return false;
    }

    public void toggle() {
        if (this.enabled) {
            disable();
        } else {
            enable();
        }
    }

    public void enable() {
        if (this.enabled) return;
        // A module of the other AntiCheat mode's set stays off: only one version of a name runs.
        if (Manager.MODULE != null && !Manager.MODULE.isActive(this)) return;
        this.enabled = true;

        subscriptions.subscribe();

        notifyState(true);
        this.onEnable();
        this.onToggle();
    }

    public void disable() {
        if (!this.enabled) return;
        this.enabled = false;

        subscriptions.unsubscribe();

        notifyState(false);
        this.onDisable();
        this.onToggle();
    }

    public void setEnabled(boolean state) {
        if (state) {
            enable();
        } else {
            disable();
        }
    }

    private void notifyState(boolean state) {
        Notification notif = Notification.getInstance();
        if (notif != null) {
            notif.notify(name, state, id);
        } else {
            ChatUtil.sendReplacing("toggle:" + name, ChatUtil.prefix()
                    .append(Component.literal(name + " was ").withStyle(ChatFormatting.WHITE))
                    .append(Component.literal(state ? "enabled" : "disabled").withStyle(state ? ChatFormatting.GREEN : ChatFormatting.RED)));
        }
    }

    protected <S extends Setting<?>> S register(S setting) {
        setting.setModule(this);
        this.settings.add(setting);
        return setting;
    }

    /** A button that runs {@code action} when clicked in the ClickGUI. */
    protected ActionSetting action(String name, String description, Runnable action) {
        return register(new ActionSetting(name, description, null, action));
    }

    /** A collapsible header; place settings under it with {@code .in(group)}. */
    protected GroupSetting group(String name) {
        return register(new GroupSetting(name, ""));
    }

    protected BooleanSetting bool(String name, String description, boolean defaultValue) {
        return register(new BooleanSetting(name, description, defaultValue));
    }

    protected BooleanSetting bool(String name, String description, BooleanSupplier visibility, boolean defaultValue) {
        return register(new BooleanSetting(name, description, visibility, defaultValue));
    }

    protected BooleanSetting bool(String name, boolean defaultValue) {
        return register(new BooleanSetting(name, "", defaultValue));
    }

    protected BooleanSetting bool(String name, BooleanSupplier visibility, boolean defaultValue) {
        return register(new BooleanSetting(name, "", visibility, defaultValue));
    }

    protected NumberSetting num(String name, String description, Number min, Number max, Number defaultValue) {
        return register(new NumberSetting(name, description, min, max, defaultValue));
    }

    protected NumberSetting num(String name, String description, Number min, Number max, Number defaultValue, BooleanSupplier visibility) {
        return register(new NumberSetting(name, description, visibility, min, max, defaultValue));
    }

    protected NumberSetting num(String name, String description, Number min, Number max, Number defaultValue, Number step) {
        return register(new NumberSetting(name, description, min, max, defaultValue, step));
    }

    protected NumberSetting num(String name, String description, BooleanSupplier visibility, Number min, Number max, Number defaultValue) {
        return register(new NumberSetting(name, description, visibility, min, max, defaultValue));
    }

    protected NumberSetting num(String name, String description, BooleanSupplier visibility, Number min, Number max, Number defaultValue, Number step, String displayIfMin, String displayIfMax) {
        return register(new NumberSetting(name, description, visibility, min, max, defaultValue, step, displayIfMin, displayIfMax));
    }

    protected NumberSetting num(String name, String description, Number min, Number max, Number defaultValue, Number step, String displayIfMin, String displayIfMax) {
        return register(new NumberSetting(name, description, min, max, defaultValue, step, displayIfMin, displayIfMax));
    }

    protected NumberSetting num(String name, Number min, Number max, Number defaultValue) {
        return register(new NumberSetting(name, "", min, max, defaultValue));
    }

    protected NumberSetting num(String name, Number min, Number max, Number defaultValue, BooleanSupplier visibility) {
        return register(new NumberSetting(name, "", visibility, min, max, defaultValue));
    }

    protected NumberSetting num(String name, Number min, Number max, Number defaultValue, Number step) {
        return register(new NumberSetting(name, "", min, max, defaultValue, step));
    }

    protected NumberSetting num(String name, BooleanSupplier visibility, Number min, Number max, Number defaultValue) {
        return register(new NumberSetting(name, "", visibility, min, max, defaultValue));
    }

    protected NumberSetting num(String name, BooleanSupplier visibility, Number min, Number max, Number defaultValue, String displayIfMin) {
        return register(new NumberSetting(name, "", visibility, min, max, defaultValue, displayIfMin));
    }

    protected NumberSetting num(String name, BooleanSupplier visibility, Number min, Number max, Number defaultValue, Number step) {
        return register(new NumberSetting(name, "", visibility, min, max, defaultValue, step));
    }

    protected NumberSetting num(String name, BooleanSupplier visibility, Number min, Number max, Number defaultValue, Number step, String displayIfMin, String displayIfMax) {
        return register(new NumberSetting(name, "", visibility, min, max, defaultValue, step, displayIfMin, displayIfMax));
    }

    protected NumberSetting num(String name, Number min, Number max, Number defaultValue, Number step, String displayIfMin, String displayIfMax) {
        return register(new NumberSetting(name, "", min, max, defaultValue, step, displayIfMin, displayIfMax));
    }

    protected <E extends Enum<E>> EnumSetting<E> enm(String name, String description, E defaultValue) {
        return register(new EnumSetting<>(name, description, defaultValue));
    }

    protected <E extends Enum<E>> EnumSetting<E> enm(String name, String description, BooleanSupplier visibility, E defaultValue) {
        return register(new EnumSetting<>(name, description, visibility, defaultValue));
    }

    protected <E extends Enum<E>> EnumSetting<E> enm(String name, E defaultValue) {
        return register(new EnumSetting<>(name, "", defaultValue));
    }

    protected <E extends Enum<E>> EnumSetting<E> enm(String name, BooleanSupplier visibility, E defaultValue) {
        return register(new EnumSetting<>(name, "", visibility, defaultValue));
    }

    protected BindSetting bind(String name, String description, int defaultKey) {
        return register(new BindSetting(name, description, defaultKey));
    }

    protected BindSetting bind(String name, String description, boolean visibility, int defaultKey) {
        return register(new BindSetting(name, description, visibility, defaultKey));
    }

    protected BindSetting bind(String name, int defaultKey) {
        return register(new BindSetting(name, "", defaultKey));
    }

    protected BindSetting bind(String name, boolean visibility, int defaultKey) {
        return register(new BindSetting(name, "", visibility, defaultKey));
    }

    protected StringSetting str(String name, String description, String defaultValue) {
        return register(new StringSetting(name, description, defaultValue));
    }

    protected StringSetting str(String name, String description, BooleanSupplier visibility, String defaultValue) {
        return register(new StringSetting(name, description, visibility, defaultValue));
    }

    protected StringSetting str(String name, String defaultValue) {
        return register(new StringSetting(name, "", defaultValue));
    }

    protected StringSetting str(String name, BooleanSupplier visibility, String defaultValue) {
        return register(new StringSetting(name, "", visibility, defaultValue));
    }

    protected <T> SetSetting<T> set(String name, String description, Class<T> type) {
        return register(new SetSetting<>(name, description, type));
    }

    protected <T> SetSetting<T> set(String name, String description, Class<T> type, Set<T> defaultValues) {
        return register(new SetSetting<>(name, description, type, defaultValues));
    }

    protected <T> SetSetting<T> set(String name, Class<T> type) {
        return register(new SetSetting<>(name, "", type));
    }

    protected <T> SetSetting<T> set(String name, Class<T> type, Set<T> defaultValues) {
        return register(new SetSetting<>(name, "", type, defaultValues));
    }

    /** Blocks picked in the ClickGUI's picker; pair it with a {@link vanita.client.impl.setting.settings.ListMode}. */
    protected RegistryListSetting blocks(String name, String description) {
        return register(new RegistryListSetting(name, description, null, RegistryListSetting.Registry.BLOCKS));
    }

    /** Items picked in the ClickGUI's picker; pair it with a {@link vanita.client.impl.setting.settings.ListMode}. */
    protected RegistryListSetting items(String name, String description) {
        return register(new RegistryListSetting(name, description, null, RegistryListSetting.Registry.ITEMS));
    }

    /** Potions picked in the ClickGUI's picker; pair it with a {@link vanita.client.impl.setting.settings.ListMode}. */
    protected RegistryListSetting potions(String name, String description) {
        return register(new RegistryListSetting(name, description, null, RegistryListSetting.Registry.POTIONS));
    }

    protected ColorSetting color(String name, String description, Color defaultValue) {
        return register(new ColorSetting(name, description, defaultValue));
    }

    protected ColorSetting color(String name, String description, Color defaultValue, boolean allowAlpha) {
        return register(new ColorSetting(name, description, defaultValue, allowAlpha));
    }

    protected ColorSetting color(String name, String description, BooleanSupplier visibility, Color defaultValue, boolean allowAlpha) {
        return register(new ColorSetting(name, description, visibility, defaultValue, allowAlpha));
    }

    protected ColorSetting color(String name, Color defaultValue) {
        return register(new ColorSetting(name, "", defaultValue));
    }

    protected ColorSetting color(String name, Color defaultValue, boolean allowAlpha) {
        return register(new ColorSetting(name, "", defaultValue, allowAlpha));
    }

    protected ColorSetting color(String name, BooleanSupplier visibility, Color defaultValue, boolean allowAlpha) {
        return register(new ColorSetting(name, "", visibility, defaultValue, allowAlpha));
    }

    /** Shown beside the name in the ModuleList (the mode, the target...); null for nothing. */
    public String getInfo() {
        return null;
    }

    public boolean getDrawn() {
        return drawn.get();
    }

    public void setDrawn(boolean b) {
        drawn.setValue(b);
    }

    public void setDebug(boolean debug) {
        this.debug.setValue(debug);
    }

    /** Which AntiCheat mode shows this module. */
    public Profile getProfile() {
        return Profile.BOTH;
    }

    /** The key a config saves this module under: a GRIMV3 module's own, so both versions of a name keep theirs. */
    public String getConfigKey() {
        return getProfile() == Profile.GRIMV3 ? "GrimV3/" + name : name;
    }

    /** The NORMAL module this one shares its bind with, or null when the bind is its own. */
    public Module getBindOwner() {
        return bindOwner;
    }

    /** Uses {@code owner}'s bind and bind mode, the same objects: one key for both versions of a name. */
    public void shareBind(Module owner) {
        settings.set(settings.indexOf(bind), owner.bind);
        settings.set(settings.indexOf(bindMode), owner.bindMode);
        bind = owner.bind;
        bindMode = owner.bindMode;
        bindOwner = owner;
    }

    public void setBind(int bind) {
        this.bind.setKey(bind);
    }

    /** Reverse means on unless the bind is held, so picking it turns the module on. */
    public void setBindMode(BindMode mode) {
        bindMode.set(mode);
        if (mode == BindMode.Reverse && !isEnabled()) enable();
    }

    /** Whether this module moves to the Farm column when GUI's FarmModules is on. */
    public boolean isFarm() {
        return false;
    }

    /** The GUI column this module sits in; its config category stays {@link #getCategory()}. */
    public Category shownCategory() {
        GUI gui = GUI.INSTANCE;
        return Category.shown(category, isFarm(), gui != null && gui.farmModules.get());
    }

    @Getter
    public enum Category {
        CLIENT("Client"),
        COMBAT("Combat"),
        /** Only a column: shown when GUI's FarmModules is on, gathering the modules that {@link #isFarm()}. */
        FARM("Farm"),
        HUD("Hud"),
        MISC("Misc"),
        MOVEMENT("Movement"),
        PLAYER("Player"),
        RENDER("Render");

        private final String name;

        Category(String name) {
            this.name = name;
        }

        /** The column a module of {@code own} shows in: Farm for a farm module while FarmModules is on. */
        public static Category shown(Category own, boolean farm, boolean farmModules) {
            return farm && farmModules ? FARM : own;
        }
    }
}