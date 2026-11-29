package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignTextSlot;
import vanita.client.impl.event.events.ChunkLoadEvent;
import vanita.client.impl.event.events.DisconnectEvent;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.SoundSetting;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.sound.ClientSound;
import vanita.client.impl.util.sound.SoundPlayer;

import java.util.LinkedHashSet;
import java.util.Set;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's VisualRange: tells you in chat when a player enters or leaves your render distance, and with Targets also
 * signs in chunks you load and ender pearls thrown near you. Friends show in aqua.
 */
@AutoService(Module.class)
public class VisualRange extends Module {
    public final BooleanSetting join = bool("Join", "When a player comes into range", true);
    public final BooleanSetting leave = bool("Leave", "When a player goes out of range", true);
    public final GroupSetting targets = group("Targets");
    public final BooleanSetting players = bool("Players", "Players with armor", true).in(targets);
    public final BooleanSetting friends = bool("Friends", "Your friends", false).in(targets);
    public final BooleanSetting nakeds = bool("Nakeds", "Players without armor", false).in(targets);
    public final BooleanSetting signs = bool("Signs", "Signs in chunks you load", false).in(targets);
    public final BooleanSetting enderPearls = bool("EnderPearls", "Ender pearls thrown near you", false).in(targets);
    public final BooleanSetting playSound = bool("PlaySound", "Plays a sound too", false);
    public final BooleanSetting onlyEnemies = bool("OnlyEnemies", "Not for friends", false).in(playSound);
    public final SoundSetting sound = register(new SoundSetting("Sound", "The sound", "OriginalSounds/playerping")).in(playSound);
    public final NumberSetting volume = num("Volume", "How loud", 0, 100, 100, 1, null, null).withSuffix("%").in(playSound);

    private final Set<String> inRange = new LinkedHashSet<>();

    public VisualRange() {
        super("VisualRange", "Tells you when players enter or leave your render distance", Category.MISC);
        drawn.set(false);
        listen(PacketEvent.Receive.class, this::onReceive);
        listen(ChunkLoadEvent.class, e -> onChunk(e));
        listen(DisconnectEvent.class, e -> inRange.clear());
    }

    @Override
    public void onDisable() {
        inRange.clear();
    }

    @Override
    public void onTick() {
        if (MC.player == null || MC.level == null) return;
        Set<String> now = new LinkedHashSet<>();
        for (Player other : MC.level.players()) {
            if (other != MC.player && tracks(other)) now.add(other.getGameProfile().name());
        }
        if (now.equals(inRange)) return;
        for (String name : now) {
            if (inRange.contains(name) || !join.get()) continue;
            ChatUtil.sendSilentMessage(name(name).append(Component.literal(" entered visual range.").withStyle(ChatFormatting.WHITE)));
            if (!onlyEnemies.get() || !Manager.FRIEND.contains(name)) ping();
        }
        for (String name : inRange) {
            if (now.contains(name) || !leave.get()) continue;
            ChatUtil.sendSilentMessage(name(name).append(Component.literal(" left visual range.").withStyle(ChatFormatting.WHITE)));
        }
        inRange.clear();
        inRange.addAll(now);
    }

    private boolean tracks(Player other) {
        if (!armored(other)) return nakeds.get();
        if (Manager.FRIEND.contains(other.getGameProfile().name())) return friends.get();
        return players.get();
    }

    private static MutableComponent name(String name) {
        return Component.literal(name).withStyle(Manager.FRIEND.contains(name) ? ChatFormatting.AQUA : ChatFormatting.WHITE);
    }

    private void onChunk(ChunkLoadEvent event) {
        if (!signs.get()) return;
        boolean found = false;
        for (BlockEntity entity : event.chunk().getBlockEntities().values()) {
            if (!(entity instanceof SignBlockEntity sign)) continue;
            MutableComponent text = Component.literal("Found a sign: ");
            boolean empty = true;
            for (Component line : sign.getText(SignTextSlot.FRONT).getMessages(false)) {
                if (ChatFormatting.stripFormatting(line.getString()).isBlank()) continue;
                text.append(line).append(" ");
                empty = false;
            }
            if (empty) text.append("<empty>");
            String at = "%d, %d, %d".formatted(sign.getBlockPos().getX(), sign.getBlockPos().getY(), sign.getBlockPos().getZ());
            ChatUtil.sendSilentMessage(text.withStyle(style -> style.applyFormat(ChatFormatting.WHITE)
                    .withHoverEvent(new HoverEvent.ShowText(Component.literal("at " + at)))));
            found = true;
        }
        if (found) ping();
    }

    /** On the network thread: only reads the packet, then hands the message to the client thread. */
    private void onReceive(PacketEvent.Receive event) {
        if (!enderPearls.get() || !(event.packet() instanceof ClientboundAddEntityPacket add) || add.getType() != EntityTypes.ENDER_PEARL) return;
        String at = "%.0f, %.0f, %.0f".formatted(add.getX(), add.getY(), add.getZ());
        MC.execute(() -> {
            ChatUtil.sendSilentMessage(Component.literal("Ender Pearl entered visual range.").withStyle(style -> style.applyFormat(ChatFormatting.WHITE)
                    .withHoverEvent(new HoverEvent.ShowText(Component.literal("at " + at)))));
            ping();
        });
    }

    private void ping() {
        if (!playSound.get()) return;
        ClientSound s = sound.getSound();
        if (s != null) SoundPlayer.play(s, volume.getFloat() / 100f, false);
    }

    private static boolean armored(Player player) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.isArmor() && !player.getItemBySlot(slot).isEmpty()) return true;
        }
        return false;
    }
}
