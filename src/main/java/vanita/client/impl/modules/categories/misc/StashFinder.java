package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.ChatFormatting;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.vehicle.boat.ChestBoat;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import vanita.client.EntryPoint;
import vanita.client.impl.event.events.ChunkLoadEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.SoundSetting;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.log.Log;
import vanita.client.impl.util.sound.ClientSound;
import vanita.client.impl.util.sound.SoundPlayer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's StashFinder: tells you about chunks that look like a stash when they load: many chests, a shulker box, or
 * several chest minecarts or chest boats. Chests that came with the world (dungeons, fortresses, bastions, ancient
 * cities, trial chambers) can be ignored. Log keeps every find in vanita/stashfinder.json.
 */
@AutoService(Module.class)
public class StashFinder extends Module {
    public final BooleanSetting chests = bool("Chests", "Chunks with many chests", true);
    public final NumberSetting chestCount = num("ChestCount", "How many chests", 2, 20, 5, 1, null, null).in(chests);
    public final BooleanSetting shulkers = bool("Shulkers", "Chunks with a shulker box", true);
    public final BooleanSetting stackedCarts = bool("StackedCarts", "Chunks with two or more chest minecarts or boats", true);
    public final BooleanSetting notify = bool("Notify", "Tells you in chat", true);
    public final BooleanSetting censorCoords = bool("CensorCoords", "Leaves the coordinates out of chat", false).in(notify);
    public final BooleanSetting webhook = bool("DiscordWebhook", "Sends stash notifications to Discord webhook", false);
    public final vanita.client.impl.setting.settings.StringSetting webhookUrl = str("WebhookURL", "Discord webhook URL", "").in(webhook);
    public final BooleanSetting log = bool("Log", "Keeps the finds in vanita/stashfinder.json", true);
    public final BooleanSetting sound = bool("Sound", "Plays a sound", true);
    public final SoundSetting type = register(new SoundSetting("Type", "The sound", "OriginalSounds/playerping")).in(sound);
    public final NumberSetting volume = num("Volume", "How loud", 0, 100, 100, 1, null, null).withSuffix("%").in(sound);
    public final BooleanSetting ignoreNatural = bool("IgnoreNatural", "Skips chests the world generated", false);
    public final BooleanSetting dungeon = bool("Dungeon", "Dungeons", true).in(ignoreNatural);
    public final BooleanSetting fortress = bool("Fortress", "Nether fortresses", true).in(ignoreNatural);
    public final BooleanSetting bastion = bool("Bastion", "Bastions", true).in(ignoreNatural);
    public final BooleanSetting ancientCity = bool("AncientCity", "Ancient cities", false).in(ignoreNatural);
    public final BooleanSetting trialChambers = bool("TrialChambers", "Trial chambers", true).in(ignoreNatural);

    private static final Set<Block> BASTION = Set.of(Blocks.BLACKSTONE, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.GILDED_BLACKSTONE);
    private static final Set<Block> CITY = Set.of(Blocks.DEEPSLATE_BRICKS, Blocks.CRACKED_DEEPSLATE_BRICKS, Blocks.DEEPSLATE_TILES,
            Blocks.CRACKED_DEEPSLATE_TILES, Blocks.DEEPSLATE, Blocks.CHISELED_DEEPSLATE, Blocks.SCULK);
    private static final Set<Block> CHAMBER = Set.of(Blocks.EMERALD_BLOCK, Blocks.DIAMOND_BLOCK, Blocks.GOLD_BLOCK, Blocks.RAW_COPPER_BLOCK);
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private record Stash(String id, int x, int z, String dimension, String server) {}

    private final Path file = MC.gameDirectory.toPath().resolve(EntryPoint.MOD_ID).resolve("stashfinder.json");
    private final List<Stash> stashes = new ArrayList<>();
    private boolean loaded;
    private long lastSound;

    public StashFinder() {
        super("StashFinder", "Logs and notifies you about possible stashes", Category.MISC);
        drawn.set(false);
        listen(ChunkLoadEvent.class, e -> onChunk(e.chunk()));
    }

    private void onChunk(LevelChunk chunk) {
        if (MC.level == null) return;
        if (!loaded) load();
        ChunkPos pos = chunk.getPos();
        String time = new SimpleDateFormat("MM/dd HH:mm a").format(new Date());
        int chestsFound = 0;
        boolean shulker = false;
        for (BlockEntity entity : chunk.getBlockEntities().values()) {
            if (entity instanceof ShulkerBoxBlockEntity) shulker = true;
            else if (entity instanceof ChestBlockEntity && !(ignoreNatural.get() && natural(chunk, entity.getBlockPos()))) chestsFound++;
        }
        if (shulkers.get() && shulker && found(time, "a shulkerbox", pos)) return;
        if (chests.get() && chestsFound >= chestCount.getInt() && found(time, chestsFound + " chests", pos)) return;
        if (!stackedCarts.get()) return;
        AABB box = new AABB(pos.getMinBlockX(), MC.level.getMinY(), pos.getMinBlockZ(), pos.getMaxBlockX() + 1, MC.level.getMaxY(), pos.getMaxBlockZ() + 1);
        int vehicles = MC.level.getEntitiesOfClass(MinecartChest.class, box, e -> !e.isRemoved()).size()
                + MC.level.getEntitiesOfClass(ChestBoat.class, box, e -> !e.isRemoved()).size();
        if (vehicles >= 2) found(time, vehicles + " storage vehicles", pos);
    }

    /** A single chest the world generated, judged by the block under it and around it. */
    private boolean natural(LevelChunk chunk, BlockPos pos) {
        BlockState state = chunk.getBlockState(pos);
        if (!state.is(Blocks.CHEST)) return false;
        Block below = chunk.getBlockState(pos.below()).getBlock();
        boolean single = state.getValue(BlockStateProperties.CHEST_TYPE) == ChestType.SINGLE;
        if (MC.level.dimension() == Level.NETHER) {
            return (fortress.get() && single && below == Blocks.NETHER_BRICKS) || (bastion.get() && BASTION.contains(below));
        }
        if (MC.level.dimension() != Level.OVERWORLD || !single) return false;
        if (trialChambers.get() && pos.getY() <= 34) {
            if (below == Blocks.CHISELED_TUFF_BRICKS) return true;
            if (CHAMBER.contains(below)) {
                for (Direction dir : Direction.Plane.HORIZONTAL) {
                    if (CHAMBER.contains(chunk.getBlockState(pos.relative(dir)).getBlock())) return true;
                }
            }
        }
        if (ancientCity.get() && pos.getY() <= -32 && pos.getY() >= -51 && CITY.contains(below)) return true;
        return dungeon.get() && (below == Blocks.MOSSY_COBBLESTONE || below == Blocks.COBBLESTONE);
    }

    /** Records the find unless that chunk was found before; true when it was new. */
    private boolean found(String time, String what, ChunkPos pos) {
        int x = pos.getMiddleBlockX();
        int z = pos.getMiddleBlockZ();
        if (stashes.stream().anyMatch(s -> s.x() == x && s.z() == z)) return false;
        ServerData server = MC.getCurrentServer();
        stashes.add(new Stash(time + " (" + what + ")", x, z, MC.level.dimension().identifier().getPath(), server == null ? "singleplayer" : server.ip));
        if (log.get()) save();
        if (notify.get()) {
            MutableComponent text = Component.literal("StashFinder has found " + what + " at: ").withStyle(ChatFormatting.WHITE);
            text.append(censorCoords.get() ? "<hidden>" : x + ", " + z + ".");
            ChatUtil.sendSilentMessage(text);
        }
        if (webhook.get() && !webhookUrl.get().isBlank()) {
            sendDiscordWebhook(webhookUrl.get(), x, z, what, server == null ? "Singleplayer" : server.ip, MC.level.dimension().identifier().getPath());
        }
        if (sound.get() && System.currentTimeMillis() - lastSound >= 5000) {
            ClientSound s = type.getSound();
            if (s != null) SoundPlayer.play(s, volume.getFloat() / 100f, false);
            lastSound = System.currentTimeMillis();
        }
        return true;
    }

    private void load() {
        loaded = true;
        if (!Files.exists(file)) return;
        try {
            JsonElement root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
            if (!root.isJsonObject() || !root.getAsJsonObject().has("stashes")) return;
            for (JsonElement element : root.getAsJsonObject().getAsJsonArray("stashes")) {
                try {
                    stashes.add(GSON.fromJson(element, Stash.class));
                } catch (RuntimeException ignored) {
                    // A broken entry is skipped; the rest still load.
                }
            }
        } catch (IOException | RuntimeException e) {
            Log.error("Could not read stashfinder.json", e);
        }
    }

    private void save() {
        JsonArray array = new JsonArray();
        for (Stash stash : stashes) array.add(GSON.toJsonTree(stash));
        JsonObject root = new JsonObject();
        root.add("stashes", array);
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException e) {
            Log.error("Could not save stashfinder.json", e);
        }
    }

    private static void sendDiscordWebhook(String url, int x, int z, String what, String server, String dimension) {
        if (url == null || url.isBlank() || !url.startsWith("http")) return;
        String json = "{"
                + "\"embeds\": [{"
                + "\"title\": \"📦 Stash / Base Found!\","
                + "\"color\": 16766720,"
                + "\"fields\": ["
                + "{\"name\": \"Coordinates\", \"value\": \"X: " + x + " Z: " + z + "\", \"inline\": true},"
                + "{\"name\": \"Details\", \"value\": \"" + escapeJson(what) + "\", \"inline\": true},"
                + "{\"name\": \"Server\", \"value\": \"" + escapeJson(server) + "\", \"inline\": true},"
                + "{\"name\": \"Dimension\", \"value\": \"" + escapeJson(dimension) + "\", \"inline\": true}"
                + "],"
                + "\"footer\": {\"text\": \"Vanita Client Base Hunter\"}"
                + "}]"
                + "}";
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            try {
                java.net.http.HttpClient client = java.net.http.HttpClient.newHttpClient();
                java.net.http.HttpRequest req = java.net.http.HttpRequest.newBuilder()
                        .uri(java.net.URI.create(url))
                        .header("Content-Type", "application/json")
                        .POST(java.net.http.HttpRequest.BodyPublishers.ofString(json))
                        .build();
                client.send(req, java.net.http.HttpResponse.BodyHandlers.discarding());
            } catch (Exception ignored) {
            }
        });
    }

    private static String escapeJson(String raw) {
        if (raw == null) return "";
        return raw.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ");
    }
}
