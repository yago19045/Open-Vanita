package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.DisconnectEvent;
import vanita.client.impl.event.events.EntityEvent;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.event.events.TickEvent;
import vanita.client.impl.event.events.UpdateEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.util.chat.ChatUtil;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Combat & Grim Anticheat Telemetry Logger.
 * Records precise timing, packets, crystal place/break delays, surround ghost blocks,
 * and server setbacks for analyzing anticheat flags and tuning combat bypasses.
 */
@AutoService(Module.class)
public class CombatLogger extends Module {
    public static CombatLogger INSTANCE;

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private static final DateTimeFormatter FILE_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

    public final BooleanSetting logToFile = bool("LogToFile", "Save all combat telemetry to a log file in vanita/logs", true);
    public final BooleanSetting chatAlerts = bool("ChatAlerts", "Print critical Grim desyncs and setbacks in chat", true);
    public final BooleanSetting logAutoCrystal = bool("AutoCrystal", "Log crystal placements, attacks, and timings", true);
    public final BooleanSetting logSurround = bool("Surround", "Log surround block placements and broken blocks", true);
    public final BooleanSetting logGrimFlags = bool("GrimFlags", "Log server setbacks, rubberbands, and ghost block cancels", true);
    public final BooleanSetting logPackets = bool("RawPackets", "Log low-level combat packet traffic", false);

    private final ConcurrentLinkedQueue<String> queue = new ConcurrentLinkedQueue<>();
    private final Map<BlockPos, Long> recentPlaces = new ConcurrentHashMap<>();
    private final Map<Integer, Long> crystalPlaceTimes = new ConcurrentHashMap<>();

    private BufferedWriter writer;
    private Path currentFile;
    private long tickCounter;

    public CombatLogger() {
        super("CombatLogger", "Combat & Grim telemetry logger", Category.COMBAT);
        INSTANCE = this;
        listen(TickEvent.class, e -> tickCounter++);
        listen(UpdateEvent.class, e -> flushQueue());
        listen(PacketEvent.Send.class, this::onSend);
        listen(PacketEvent.Receive.class, this::onReceive);
        listen(EntityEvent.Spawn.class, this::onEntitySpawn);
        listen(DisconnectEvent.class, e -> flushQueue());
    }

    public static boolean active() {
        return INSTANCE != null && INSTANCE.isEnabled();
    }

    @Override
    public void onEnable() {
        queue.clear();
        recentPlaces.clear();
        crystalPlaceTimes.clear();
        tickCounter = 0;

        if (logToFile.get()) {
            try {
                Path logDir = FabricLoader.getInstance().getGameDir().resolve("vanita").resolve("logs");
                if (!Files.exists(logDir)) Files.createDirectories(logDir);

                String fileName = "combat_" + LocalDateTime.now().format(FILE_DATE_FORMAT) + ".log";
                currentFile = logDir.resolve(fileName);
                writer = Files.newBufferedWriter(currentFile, StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND);

                String server = MC.getCurrentServer() != null ? MC.getCurrentServer().ip : "Singleplayer";
                String player = MC.player != null ? MC.player.getName().getString() : "Unknown";

                writeHeader(server, player);
                ChatUtil.sendInfo("CombatLogger iniciado! Gravando em: vanita/logs/" + fileName);
            } catch (IOException e) {
                ChatUtil.sendError("Falha ao abrir arquivo de log do CombatLogger: " + e.getMessage());
            }
        } else {
            ChatUtil.sendInfo("CombatLogger ativado (modo somente chat/console).");
        }
    }

    @Override
    public void onDisable() {
        flushQueue();
        if (writer != null) {
            try {
                writer.write("\n=== SESSAO DE COMBATE ENCERRADA ===\n");
                writer.flush();
                writer.close();
            } catch (IOException ignored) {
            } finally {
                writer = null;
            }
        }
        if (currentFile != null) {
            ChatUtil.sendInfo("CombatLogger desativado! Log salvo em: " + currentFile.getFileName());
            currentFile = null;
        }
    }

    private void writeHeader(String server, String player) {
        enqueue("================================================================");
        enqueue("          VANITA CLIENT - COMBAT & GRIM TELEMETRY LOG           ");
        enqueue("Data/Hora: " + LocalDateTime.now());
        enqueue("Jogador: " + player);
        enqueue("Servidor: " + server);
        enqueue("================================================================\n");
    }

    private void onSend(PacketEvent.Send event) {
        Packet<?> packet = event.packet();

        if (packet instanceof ServerboundUseItemOnPacket use) {
            BlockHitResult hit = use.hitResult();
            BlockPos pos = hit.getBlockPos();
            recentPlaces.put(pos.immutable(), System.currentTimeMillis());

            if (logPackets.get()) {
                record("PACKET:SEND", String.format("UseItemOn pos=%s face=%s hand=%s",
                        pos.toShortString(), hit.getDirection(), use.hand()));
            }
        } else if (packet instanceof ServerboundAttackPacket attack) {
            if (logPackets.get()) {
                record("PACKET:SEND", "AttackPacket -> Target Entity ID: " + attack.entityId());
            }
        } else if (packet instanceof ServerboundPunchPacket) {
            if (logPackets.get()) {
                record("PACKET:SEND", "PunchPacket (Swing Hand)");
            }
        }
    }

    private void onReceive(PacketEvent.Receive event) {
        Packet<?> packet = event.packet();

        // 1. Grim / Server Setback (Teleport packet)
        if (packet instanceof ClientboundPlayerPositionPacket position) {
            if (MC.player != null) {
                Vec3 targetPos = position.change().position();
                double delta = MC.player.position().distanceTo(targetPos);
                String msg = String.format("Server setback/rubberband! TeleportId=%d Delta=%.2fm TargetPos=(%.1f, %.1f, %.1f)",
                        position.id(), delta, targetPos.x, targetPos.y, targetPos.z);
                record("GRIM:SETBACK", msg);

                if (chatAlerts.get()) {
                    ChatUtil.sendError(String.format("[Grim Setback] Rubberband de %.2fm detectado!", delta));
                }
            }
        }
        // 2. Grim / Server Ghost Block Cancel
        else if (packet instanceof ClientboundBlockUpdatePacket update) {
            BlockPos pos = update.getPos();
            Long placeTime = recentPlaces.remove(pos);
            if (placeTime != null) {
                BlockState state = update.getBlockState();
                if (state.isAir() || state.canBeReplaced()) {
                    long delay = System.currentTimeMillis() - placeTime;
                    String msg = String.format("Server rejeitou bloco em %s apos %dms -> Reset para AIR! (Ghost Block)",
                            pos.toShortString(), delay);
                    record("GRIM:GHOST_BLOCK", msg);

                    if (chatAlerts.get()) {
                        ChatUtil.sendError("[Grim Flag] Ghost block em " + pos.toShortString() + " rejeitado pelo servidor!");
                    }
                }
            }
        }
    }

    private void onEntitySpawn(EntityEvent.Spawn event) {
        Entity entity = event.entity();
        if (entity.getType() == EntityTypes.END_CRYSTAL) {
            record("AC:SPAWN", String.format("EndCrystal spawned por pacote! ID=%d pos=(%.1f, %.1f, %.1f)",
                    entity.getId(), entity.getX(), entity.getY(), entity.getZ()));
        }
    }

    public static void log(String tag, String message) {
        if (!active()) return;
        INSTANCE.record(tag, message);
    }

    public static void acPlace(BlockPos pos, Direction face, double targetDmg, double selfDmg, float yaw, float pitch) {
        if (!active() || !INSTANCE.logAutoCrystal.get()) return;
        INSTANCE.record("AutoCrystal", String.format("PLACE pos=%s face=%s dmg=%.1f self=%.1f rot=(%.1f, %.1f)",
                pos.toShortString(), face, targetDmg, selfDmg, yaw, pitch));
    }

    public static void acAttack(int entityId, BlockPos pos, long delayMs) {
        if (!active() || !INSTANCE.logAutoCrystal.get()) return;
        INSTANCE.record("AutoCrystal", String.format("ATTACK id=%d pos=%s delay=%dms", entityId, pos.toShortString(), delayMs));
    }

    public static void surroundPlace(BlockPos pos, Direction face, String blockName) {
        if (!active() || !INSTANCE.logSurround.get()) return;
        INSTANCE.record("Surround", String.format("PLACE pos=%s face=%s block=%s", pos.toShortString(), face, blockName));
    }

    public static void surroundBreak(BlockPos pos, Direction dir) {
        if (!active() || !INSTANCE.logSurround.get()) return;
        INSTANCE.record("Surround", String.format("BREAK_DETECTED dir=%s pos=%s -> Repondo...", dir, pos.toShortString()));
    }

    public void record(String tag, String message) {
        String timestamp = LocalDateTime.now().format(TIME_FORMAT);
        String line = String.format("[%s] [Tick %-5d] [%-14s] %s", timestamp, tickCounter, tag, message);
        enqueue(line);
    }

    private void enqueue(String line) {
        queue.add(line);
    }

    private void flushQueue() {
        if (writer == null || queue.isEmpty()) return;
        try {
            String line;
            while ((line = queue.poll()) != null) {
                writer.write(line);
                writer.newLine();
            }
            writer.flush();
        } catch (IOException ignored) {
        }
    }
}
