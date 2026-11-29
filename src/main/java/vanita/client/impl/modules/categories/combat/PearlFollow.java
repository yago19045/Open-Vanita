package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.KeyInputEvent;
import vanita.client.impl.event.events.MotionEvent;
import vanita.client.impl.event.events.MouseInputEvent;
import vanita.client.impl.event.events.UpdateEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.player.Phase;
import vanita.client.impl.setting.settings.BindSetting;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.keyboard.Keybinding;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.HotbarSwap.SwapMode;
import vanita.client.impl.util.player.PearlFollowMath;
import vanita.client.impl.util.player.RotationMath;
import vanita.client.impl.util.player.Swings;
import vanita.client.impl.util.render.TrajectorySimulator;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Throws your ender pearl to where another player's pearl lands. Each pearl stays followable for HoldTime; Auto throws
 * by itself, otherwise the Throw bind does. The aim is searched with the same simulator that predicts the other pearl.
 */
@AutoService(Module.class)
public class PearlFollow extends Module {
    public enum Select { Look, Latest, Closest }

    private static final TrajectorySimulator.Targets PEARLS = new TrajectorySimulator.Targets(false, false, false, true, false, false);
    private static final int MAX_FLIGHT_TICKS = 200;
    private static final double MAX_RANGE = 150.0;
    /** Between two throws that land as well, the one in the air for less time; 50 ticks weigh a block. */
    private static final double TICK_COST = 0.02;
    private static final int RETRY_TICKS = 4;
    private static final float[] REFINE_STEPS = {1f, 0.5f, 0.2f, 0.05f};
    private static final int REFINE_MOVES = 8;

    public final BooleanSetting auto = bool("Auto", "Throws by itself as soon as a player throws a pearl", false);
    public final BindSetting throwBind = register(new BindSetting("Throw", "Hold it to throw at a pearl, once per press", () -> !auto.get(), Keybinding.NONE_CODE));
    public final EnumSetting<Select> select = enm("Select", "Which pearl to follow when there are several", Select.Look);
    public final NumberSetting holdTime = num("HoldTime", "Seconds a pearl can be followed after it is thrown", 0.5, 30, 5, 0.5);
    public final NumberSetting distance = num("Distance", "Blocks short of the pearl's landing to land, on your side", 0, 10, 0, 0.5);
    public final NumberSetting maxMiss = num("MaxMiss", "Does not throw when the best throw lands further than this from the spot", 0.5, 10, 3, 0.5);
    public final BooleanSetting friends = bool("Friends", "Also follows your friends' pearls", true);
    public final BooleanSetting notify = bool("Notify", "Shows each pearl's owner and the time it has left in chat", true);

    private static final class Tracked {
        final int pearl;
        final String owner;
        final Vec3 landing;
        final long deadline;
        /** Auto followed another pearl while this one was up: it only counts down now. */
        boolean spent;
        long shown = -1;

        Tracked(int pearl, String owner, Vec3 landing, long deadline) {
            this.pearl = pearl;
            this.owner = owner;
            this.landing = landing;
            this.deadline = deadline;
        }
    }

    private record Aim(Tracked target, int slot, float yaw, float pitch) {}

    private record Shot(Vec3 landing, double miss, int ticks) {}

    private final TrajectorySimulator simulator = new TrajectorySimulator();
    private final List<Tracked> tracked = new ArrayList<>();
    private final Set<Integer> seen = new HashSet<>();
    private ClientLevel lastLevel;
    private Aim aim;
    private boolean held;
    /** Cleared by a throw from the bind, set again when the key comes up: one throw per press. */
    private boolean armed = true;
    private int retry;

    public PearlFollow() {
        super("PearlFollow", "Throws your pearl where another player's pearl lands", Category.COMBAT);
        listen(MotionEvent.class, this::onMotion);
        listen(KeyInputEvent.class, event -> {
            if (event.action() != InputConstants.REPEAT) onBind(Keybinding.ofKey(event.key()).code(), event.action() == InputConstants.PRESS);
        });
        listen(MouseInputEvent.class, event -> onBind(Keybinding.ofMouse(event.button()).code(), event.action() == InputConstants.PRESS));
    }

    @Override
    public void onDisable() {
        for (Tracked pearl : tracked) finish(pearl, "no longer followed");
        reset();
    }

    @Override
    public String getInfo() {
        return tracked.isEmpty() ? null : String.valueOf(tracked.size());
    }

    private void reset() {
        tracked.clear();
        seen.clear();
        aim = null;
        held = false;
        armed = true;
        retry = 0;
    }

    private void onBind(int code, boolean pressed) {
        if (throwBind.getKey() == Keybinding.NONE_CODE || code != throwBind.getKey()) return;
        if (pressed && MC.gui.screen() != null) return;
        held = pressed;
        if (!pressed) armed = true;
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        ClientLevel level = MC.level;
        LocalPlayer player = MC.player;
        if (level == null || player == null) {
            reset();
            lastLevel = null;
            return;
        }
        if (level != lastLevel) {
            reset();
            lastLevel = level;
        }
        discover(level, player);
        long now = System.currentTimeMillis();
        tracked.removeIf(pearl -> {
            if (now < pearl.deadline) return false;
            finish(pearl, "expired");
            return true;
        });
        if (notify.get()) tracked.forEach(pearl -> show(pearl, now));
    }

    /** Predicts the landing of each pearl the first tick it is seen with a known thrower. */
    private void discover(ClientLevel level, LocalPlayer player) {
        Set<Integer> live = new HashSet<>();
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof ThrownEnderpearl pearl)) continue;
            int id = pearl.getId();
            live.add(id);
            if (seen.contains(id) || !(pearl.getOwner() instanceof Player owner)) continue;
            seen.add(id);
            String name = owner.getGameProfile().name();
            if (owner == player || (!friends.get() && Manager.FRIEND.contains(name))) continue;
            Vec3 landing = simulator.fromProjectile(pearl, 1f) ? landing() : null;
            if (landing == null) continue;
            tracked.removeIf(old -> old.owner.equals(name));
            tracked.add(new Tracked(id, name, landing, System.currentTimeMillis() + (long) (holdTime.get().doubleValue() * 1000.0)));
        }
        seen.retainAll(live);
    }

    /** Where the simulated flight ends; null when it leaves the loaded world or flies too long. */
    private Vec3 landing() {
        Shot end = flight(null);
        return end == null ? null : end.landing();
    }

    private Shot flight(Vec3 target) {
        for (int tick = 1; tick <= MAX_FLIGHT_TICKS; tick++) {
            HitResult hit = simulator.step();
            if (hit == null) continue;
            if (hit.getType() == HitResult.Type.MISS) return null;
            Vec3 at = hit.getLocation();
            return new Shot(at, target == null ? 0 : at.distanceTo(target), tick);
        }
        return null;
    }

    private void show(Tracked pearl, long now) {
        long tenths = Math.max(0, (pearl.deadline - now + 99) / 100);
        if (tenths == pearl.shown) return;
        pearl.shown = tenths;
        send(pearl, ChatFormatting.AQUA + pearl.owner + ChatFormatting.WHITE + "'s pearl: "
                + ChatFormatting.GRAY + String.format(Locale.ROOT, "%.1fs", tenths / 10.0));
    }

    private void finish(Tracked pearl, String what) {
        if (notify.get()) send(pearl, ChatFormatting.AQUA + pearl.owner + ChatFormatting.WHITE + "'s pearl " + ChatFormatting.GRAY + what);
    }

    private static void send(Tracked pearl, String message) {
        ChatUtil.sendInfo("pearlfollow:" + pearl.owner, message);
    }

    private void onMotion(MotionEvent event) {
        LocalPlayer player = MC.player;
        if (player == null || MC.gameMode == null) return;
        if (event.pre()) {
            aim = plan(player);
            if (aim == null) return;
            AimArbiter.request(this, AimArbiter.PEARL_FOLLOW, aim.yaw(), aim.pitch());
            if (AimArbiter.outranked(this)) aim = null;
        } else if (aim != null) {
            Aim shot = aim;
            aim = null;
            if (tracked.contains(shot.target())) release(player, shot);
        }
    }

    /** This tick's throw, or null. Runs after the tick's movement, from the spot the pearl will leave. */
    private Aim plan(LocalPlayer player) {
        if (tracked.isEmpty() || !wants() || Phase.aiming() || player.isFallFlying() || player.getVehicle() != null) return null;
        if (retry > 0) {
            retry--;
            return null;
        }
        Tracked target = pick(player);
        if (target == null) return null;
        int slot = KeyPearl.pearlSlot(player);
        if (slot < 0) return null;
        ItemStack stack = player.getInventory().getItem(slot);
        if (player.getCooldowns().isOnCooldown(stack)) return null;
        double[] spot = PearlFollowMath.offset(target.landing.x, target.landing.z, player.getX(), player.getZ(), distance.get().doubleValue());
        Aim found = solve(player, stack, slot, target, new Vec3(spot[0], target.landing.y, spot[1]));
        if (found == null) retry = RETRY_TICKS;
        return found;
    }

    private boolean wants() {
        return auto.get() || (held && armed);
    }

    private Tracked pick(LocalPlayer player) {
        List<Tracked> open = tracked.stream().filter(pearl -> !pearl.spent).toList();
        if (open.isEmpty()) return null;
        return switch (select.get()) {
            case Latest -> open.get(open.size() - 1);
            case Closest -> open.stream().min(Comparator.comparingDouble(pearl -> pearl.landing.distanceToSqr(player.position()))).orElse(null);
            case Look -> {
                Vec3 eye = player.getEyePosition();
                Vec3 look = player.getLookAngle();
                yield open.stream().min(Comparator.comparingDouble(pearl -> {
                    Vec3 to = pearl.landing.subtract(eye);
                    return PearlFollowMath.angle(look.x, look.y, look.z, to.x, to.y, to.z);
                })).orElse(null);
            }
        };
    }

    /** Scans the pitches, sharpens the best one and corrects the yaw for your own movement. */
    private Aim solve(LocalPlayer player, ItemStack stack, int slot, Tracked tracked, Vec3 target) {
        Vec3 eye = player.getEyePosition();
        if (Math.hypot(target.x - eye.x, target.z - eye.z) > MAX_RANGE) return null;
        float savedYaw = player.getYRot();
        float savedPitch = player.getXRot();
        try {
            float yaw = RotationMath.rotation(eye.x, eye.y, eye.z, target.x, target.y, target.z)[0];
            float pitch = Float.NaN;
            double bestScore = Double.MAX_VALUE;
            for (float candidate = -88f; candidate <= 88f; candidate += 2f) {
                Shot shot = shot(player, stack, target, yaw, candidate);
                if (shot == null) continue;
                double score = shot.miss() + shot.ticks() * TICK_COST;
                if (score < bestScore) {
                    bestScore = score;
                    pitch = candidate;
                }
            }
            if (Float.isNaN(pitch)) return null;
            for (int pass = 0; pass < 2; pass++) {
                pitch = refine(player, stack, target, yaw, pitch);
                Shot shot = shot(player, stack, target, yaw, pitch);
                if (shot == null) return null;
                float wanted = RotationMath.rotation(eye.x, 0, eye.z, target.x, 0, target.z)[0];
                float landed = RotationMath.rotation(eye.x, 0, eye.z, shot.landing().x, 0, shot.landing().z)[0];
                yaw = RotationMath.wrap(yaw + RotationMath.wrap(wanted - landed));
            }
            pitch = refine(player, stack, target, yaw, pitch);
            Shot last = shot(player, stack, target, yaw, pitch);
            if (last == null || last.miss() > maxMiss.get().doubleValue()) return null;
            return new Aim(tracked, slot, yaw, pitch);
        } finally {
            player.setYRot(savedYaw);
            player.setXRot(savedPitch);
        }
    }

    private float refine(LocalPlayer player, ItemStack stack, Vec3 target, float yaw, float start) {
        float pitch = start;
        double best = miss(player, stack, target, yaw, pitch);
        for (float step : REFINE_STEPS) {
            for (int move = 0; move < REFINE_MOVES; move++) {
                double up = miss(player, stack, target, yaw, pitch - step);
                double down = miss(player, stack, target, yaw, pitch + step);
                if (Math.min(up, down) >= best) break;
                pitch += up < down ? -step : step;
                best = Math.min(up, down);
            }
        }
        return pitch;
    }

    private double miss(LocalPlayer player, ItemStack stack, Vec3 target, float yaw, float pitch) {
        Shot shot = shot(player, stack, target, yaw, pitch);
        return shot == null ? Double.MAX_VALUE : shot.miss();
    }

    private Shot shot(LocalPlayer player, ItemStack stack, Vec3 target, float yaw, float pitch) {
        player.setYRot(yaw);
        player.setXRot(Math.max(-90f, Math.min(90f, pitch)));
        if (!simulator.fromItem(player, stack, PEARLS, 0, player.getDeltaMovement(), 0, 1f)) return null;
        return flight(target);
    }

    /** The use packet carries the player's rotation and the server applies it, so it has to be the aim here too. */
    private void release(LocalPlayer player, Aim shot) {
        float savedYaw = player.getYRot();
        float savedPitch = player.getXRot();
        player.setYRot(shot.yaw());
        player.setXRot(shot.pitch());
        boolean thrown;
        try {
            SwapMode mode = shot.slot() < Inventory.SELECTION_SIZE ? SwapMode.Silent : SwapMode.Alt;
            thrown = HotbarSwap.run(mode, shot.slot(), () -> {
                MC.gameMode.useItem(player, InteractionHand.MAIN_HAND);
                Swings.use(player, InteractionHand.MAIN_HAND);
            });
        } finally {
            player.setYRot(savedYaw);
            player.setXRot(savedPitch);
        }
        if (!thrown) return;
        finish(shot.target(), "followed");
        tracked.remove(shot.target());
        if (auto.get()) tracked.forEach(pearl -> pearl.spent = true);
        else armed = false;
    }
}
