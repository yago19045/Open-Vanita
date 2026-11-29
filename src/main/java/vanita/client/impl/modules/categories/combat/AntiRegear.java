package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.player.Speedmine;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Keeps enemies from regearing out of shulker boxes near you. Block: puts obsidian in front of each box's lid, so it
 * cannot open. Break: mines the boxes with the Speedmine. Both: blocks them and mines them. Boxes you place yourself
 * are left alone.
 */
@AutoService(Module.class)
public class AntiRegear extends PlaceModule {
    public enum Mode { Block, Break, Both }

    /** How long a box you placed stays yours before the check for it being gone starts. */
    private static final long OWN_MS = 200;

    public final EnumSetting<Mode> mode = enm("Mode", "Block the lids, mine the boxes, or both", Mode.Break);
    public final NumberSetting shulkerRange = num("ShulkerRange", "How far a box can be", 0, 6, 4, 0.1, null, null).withSuffix("b");
    public final NumberSetting placeRange = num("PlaceRange", "How far the obsidian is placed", () -> mode.get() != Mode.Break, 0, 6, 4.5, 0.1, null, null).withSuffix("b");

    /** Boxes you placed, by spot, and when. Written from the packet send, which may be off the client thread. */
    private final Map<BlockPos, Long> own = new ConcurrentHashMap<>();

    public AntiRegear() {
        super("AntiRegear", "Blocks or mines enemy shulker boxes near you", Category.COMBAT, false);
        ownSettingsFirst();
        hide(autoDisable, jump, chorus, pearl, rubberBand);
        listen(PacketEvent.Send.class, this::onSendBox);
    }

    @Override
    public void onEnable() {
        super.onEnable();
        own.clear();
    }

    @Override
    protected boolean onlyObsidian() {
        return true;
    }

    @Override
    protected List<BlockPos> positions(LocalPlayer player) {
        forgetGone();
        List<BlockPos> out = new ArrayList<>();
        if (mode.get() == Mode.Break) return out;
        Vec3 eye = player.getEyePosition();
        for (ShulkerBoxBlockEntity box : boxes(player)) {
            BlockPos lid = box.getBlockPos().relative(box.getBlockState().getValue(ShulkerBoxBlock.FACING));
            if (eye.distanceTo(Vec3.atCenterOf(lid)) <= placeRange.getDouble()) out.add(lid);
        }
        return out;
    }

    @Override
    protected void afterPlacing(LocalPlayer player) {
        if (mode.get() == Mode.Block || !Speedmine.active() || Speedmine.manual()) return;
        for (ShulkerBoxBlockEntity box : boxes(player)) {
            BlockPos pos = box.getBlockPos();
            if (Speedmine.owns(pos) || Speedmine.mine(pos)) return;
        }
    }

    /** The shulker boxes within ShulkerRange that you did not place. */
    private List<ShulkerBoxBlockEntity> boxes(LocalPlayer player) {
        List<ShulkerBoxBlockEntity> out = new ArrayList<>();
        int cx = SectionPos.blockToSectionCoord(player.getBlockX());
        int cz = SectionPos.blockToSectionCoord(player.getBlockZ());
        for (int x = cx - 1; x <= cx + 1; x++) {
            for (int z = cz - 1; z <= cz + 1; z++) {
                LevelChunk chunk = MC.level.getChunkSource().getChunk(x, z, false);
                if (chunk == null) continue;
                for (BlockEntity entity : chunk.getBlockEntities().values()) {
                    if (!(entity instanceof ShulkerBoxBlockEntity box) || own.containsKey(box.getBlockPos())) continue;
                    if (player.position().distanceTo(Vec3.atCenterOf(box.getBlockPos())) <= shulkerRange.getDouble()) out.add(box);
                }
            }
        }
        return out;
    }

    /** A box you place: the clicked spot when it can be replaced, else the one beside the clicked face. */
    private void onSendBox(PacketEvent.Send event) {
        if (!(event.packet() instanceof ServerboundUseItemOnPacket packet) || MC.player == null || MC.level == null) return;
        ItemStack held = MC.player.getItemInHand(packet.hand());
        if (!(held.getItem() instanceof BlockItem item) || !(item.getBlock() instanceof ShulkerBoxBlock)) return;
        BlockHitResult hit = packet.hitResult();
        long now = System.currentTimeMillis();
        own.put(hit.getBlockPos().immutable(), now);
        own.put(hit.getBlockPos().relative(hit.getDirection()).immutable(), now);
    }

    /** Your boxes that are gone stop being yours, so a box an enemy puts there later counts. */
    private void forgetGone() {
        long now = System.currentTimeMillis();
        own.entrySet().removeIf(entry -> now - entry.getValue() > OWN_MS
                && !(MC.level.getBlockState(entry.getKey()).getBlock() instanceof ShulkerBoxBlock));
    }
}
