package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.CameraType;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.event.events.Render2DEvent;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.theme.Shade;
import vanita.client.impl.util.render.FillRenderer;
import vanita.client.impl.util.render.LineRenderer;
import vanita.client.impl.util.render.WorldToScreen;

import java.awt.Color;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@AutoService(Module.class)
public class ESP extends Module {

    public static ESP INSTANCE;
    private static final long CHORUS_HOLD_MS = 3500L;
    private final Map<Vec3, Long> chorusPositions = new ConcurrentHashMap<>();

    // --- Box Settings ---
    public final BooleanSetting box = bool("Box", "Draw 3D bounding box around entities", true);
    public final BooleanSetting boxFill = bool("Fill", "Fill bounding box with translucent color", false).in(box);
    public final NumberSetting boxWidth = num("BoxWidth", "Box line width in pixels", 0.5f, 5.0f, 1.5f, 0.5f).in(box);
    public final ColorSetting boxOutlineColor = color("BoxOutline", "Box outline color", new Color(255, 255, 255, 220), true).in(box);
    public final ColorSetting boxFillColor = color("BoxFillColor", "Box fill color", new Color(255, 255, 255, 40), true).in(box);

    // --- Skeleton Settings ---
    public final GroupSetting skeletonGroup = group("Skeleton");
    public final BooleanSetting skeleton = bool("Skeleton", "Render 3D skeletal bones on players", true).in(skeletonGroup);
    public final NumberSetting skeletonWidth = num("SkeletonWidth", "Width of bone lines in pixels", 0.5f, 5.0f, 1.5f, 0.5f).in(skeleton);
    public final ColorSetting skeletonColor = color("SkeletonColor", "Bone line color", new Color(255, 255, 255, 220), true).shade(Shade.LIGHTER).in(skeleton);
    public final BooleanSetting selfSkeleton = bool("SelfSkeleton", "Render skeleton on own player model", false).in(skeleton);

    // --- Target Filters ---
    public final GroupSetting targets = group("Targets");
    public final BooleanSetting players = bool("Players", "Target other players", true).in(targets);
    public final BooleanSetting monsters = bool("Monsters", "Target hostile mobs", false).in(targets);
    public final BooleanSetting animals = bool("Animals", "Target passive mobs", false).in(targets);
    public final BooleanSetting items = bool("Items", "Target dropped items", false).in(targets);
    public final BooleanSetting pearl = bool("Pearl", "Target thrown ender pearls", false).in(targets);
    public final BooleanSetting chorus = bool("Chorus", "Show chorus fruit teleport positions", false).in(targets);
    public final ColorSetting chorusText = color("ChorusText", "Teleport label color", Color.WHITE, true).shade(Shade.PALE).in(chorus);

    public final NumberSetting maxDistance = num("MaxDistance", "Maximum render distance", 10.0f, 256.0f, 64.0f, 5.0f).withSuffix("m");

    public ESP() {
        super("ESP", "Highlights entities with 3D bounding boxes and skeletal bone structures", Category.RENDER);
        listen(PacketEvent.Receive.class, this::onPacketReceive);
        INSTANCE = this;
    }

    @Override
    public void onDisable() {
        chorusPositions.clear();
    }

    @Override
    public void onTick() {
        if (MC.level == null || MC.player == null) {
            chorusPositions.clear();
            return;
        }
        long now = System.currentTimeMillis();
        chorusPositions.entrySet().removeIf(entry -> now - entry.getValue() > CHORUS_HOLD_MS);
    }

    private void onPacketReceive(PacketEvent.Receive event) {
        if (!chorus.get() || !(event.packet() instanceof ClientboundSoundPacket packet)
                || !packet.getSound().value().equals(SoundEvents.CHORUS_FRUIT_TELEPORT)) return;
        chorusPositions.put(new Vec3(packet.getX(), packet.getY(), packet.getZ()), System.currentTimeMillis());
    }

    @Override
    public void onRender2D(Render2DEvent event) {
        if (!chorus.get() || MC.level == null || MC.player == null) return;
        long now = System.currentTimeMillis();
        double maxDistSq = Math.pow(maxDistance.getDouble(), 2);
        Vec3 camera = MC.gameRenderer.mainCamera().position();
        for (Map.Entry<Vec3, Long> entry : chorusPositions.entrySet()) {
            if (now - entry.getValue() > CHORUS_HOLD_MS || entry.getKey().distanceToSqr(camera) > maxDistSq) continue;
            Optional<Vector3f> screen = WorldToScreen.projectToGui(entry.getKey());
            if (screen.isEmpty()) continue;
            Vector3f point = screen.get();
            Manager.FONT.centered(event.context(), "Player teleport", point.x, point.y - Manager.FONT.height() / 2f,
                    chorusText.get().getRGB(), true);
        }
    }

    public boolean isTarget(Entity entity) {
        if (entity == null) return false;
        if (entity instanceof Player && players.get()) return true;
        if (entity instanceof Enemy && monsters.get()) return true;
        if (entity instanceof Animal && animals.get()) return true;
        if (entity instanceof ItemEntity && items.get()) return true;
        if (entity instanceof ThrownEnderpearl && pearl.get()) return true;
        return false;
    }

    private void applyPartRotation(PoseStack poseStack, ModelPart part) {
        if (part.zRot != 0.0F) poseStack.last().pose().rotateZ(part.zRot);
        if (part.yRot != 0.0F) poseStack.last().pose().rotateY(-part.yRot);
        if (part.xRot != 0.0F) poseStack.last().pose().rotateX(-part.xRot);
    }

    private static Vector3f toCamera(PoseStack poseStack, double x, double y, double z) {
        Matrix4f mat = poseStack.last().pose();
        Vector4f v = new Vector4f((float) x, (float) y, (float) z, 1.0f).mul(mat);
        return new Vector3f(v.x, v.y, v.z);
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        if (MC.level == null || MC.player == null) return;

        Vec3 camPos = MC.gameRenderer.mainCamera().position();
        double maxDistSq = Math.pow(maxDistance.getDouble(), 2);

        boolean doBox = box.get();
        boolean doFill = doBox && boxFill.get();
        boolean doSkeleton = skeleton.get();

        if (!doBox && !doSkeleton) return;

        // 1. Box Fill pass (if enabled)
        if (doFill) {
            int fillArgb = boxFillColor.get().getRGB();
            try (FillRenderer fills = FillRenderer.begin(event.poseStack())) {
                for (Entity entity : MC.level.entitiesForRendering()) {
                    if (entity == null || !entity.isAlive()) continue;
                    if (entity == MC.player) continue;
                    if (!isTarget(entity)) continue;

                    Vec3 pos = entity.getPosition(event.partialTicks());
                    if (pos.distanceToSqr(camPos) > maxDistSq) continue;

                    fills.box(interpolatedBox(entity, event.partialTicks()), fillArgb);
                }
            } catch (Exception ignored) {
            }
        }

        // 2. Lines pass (Boxes & Skeletons)
        try (LineRenderer lines = LineRenderer.begin(event.poseStack())) {
            float bWidth = boxWidth.getFloat();
            int bOutlineArgb = boxOutlineColor.get().getRGB();
            float sWidth = skeletonWidth.getFloat();
            int sArgb = skeletonColor.get().getRGB();

            for (Entity entity : MC.level.entitiesForRendering()) {
                if (entity == null || !entity.isAlive()) continue;
                if (entity == MC.player && !selfSkeleton.get()) continue;
                if (!isTarget(entity) && entity != MC.player) continue;

                Vec3 pos = entity.getPosition(event.partialTicks());
                if (pos.distanceToSqr(camPos) > maxDistSq) continue;

                // Render Box Outline
                if (doBox && entity != MC.player) {
                    lines.box(interpolatedBox(entity, event.partialTicks()), bOutlineArgb, bWidth);
                }

                // Render Skeleton (Players only)
                if (doSkeleton && entity instanceof Player player) {
                    if (player == MC.player) {
                        if (!selfSkeleton.get() || MC.options.getCameraType() == CameraType.FIRST_PERSON) continue;
                    }

                    renderPlayerSkeleton(lines, player, event, camPos, sWidth, sArgb);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static AABB interpolatedBox(Entity entity, float partialTicks) {
        return entity.getBoundingBox().move(entity.getPosition(partialTicks).subtract(entity.position()));
    }

    private void renderPlayerSkeleton(LineRenderer lines, Player player, Render3DEvent event, Vec3 camPos, float width, int argb) {
        var dispatcher = MC.getEntityRenderDispatcher();
        if (!(dispatcher.getRenderer(player) instanceof AvatarRenderer avatarRenderer)) return;

        PlayerModel model = (PlayerModel) avatarRenderer.getModel();
        AvatarRenderState state = (AvatarRenderState) avatarRenderer.createRenderState(player, event.partialTicks());
        model.setupAnim(state);

        PoseStack pose = new PoseStack();
        Vec3 rel = player.getPosition(event.partialTicks()).subtract(camPos);
        pose.pushPose();
        pose.translate(rel.x, rel.y, rel.z);

        float bodyYaw = state.bodyRot;
        double bodyAngleRad = (bodyYaw + 180.0f) * (Math.PI / 180.0);
        Quaternionf bodyRot = new Quaternionf().setAngleAxis(bodyAngleRad, 0.0, -1.0, 0.0);
        pose.last().pose().rotate(bodyRot);

        if (player.isFallFlying()) {
            float fallScale = state.fallFlyingScale();
            if (!state.isAutoSpinAttack) {
                float flyingPitchAngle = fallScale * (-90.0f - state.xRot);
                pose.last().pose().rotate(Axis.XP.rotationDegrees(flyingPitchAngle));
            }
            if (state.shouldApplyFlyingYRot) {
                pose.last().pose().rotate(Axis.YP.rotation(state.flyingYRot));
            }
        } else if (state.swimAmount > 0.0F) {
            float targetSwimPitch = state.isInWater ? -90.0F - state.xRot : -90.0F;
            float swimPitch = Mth.lerp(state.swimAmount, 0.0F, targetSwimPitch);
            pose.last().pose().rotate(Axis.XP.rotationDegrees(swimPitch));
            if (player.isVisuallySwimming()) {
                pose.translate(0.0F, -1.0F, 0.3F);
            }
        }

        boolean crouching = player.isShiftKeyDown();
        double torsoStartY = crouching ? 0.60 : 0.70;
        double torsoZ = crouching ? 0.23 : 0.0;
        double torsoEndY = crouching ? 1.05 : 1.40;
        double shoulderY = crouching ? 1.05 : 1.35;
        double hipY = crouching ? 0.60 : 0.70;

        // 1. Torso Spine
        Vector3f spineStart = toCamera(pose, 0.0, torsoStartY, torsoZ);
        Vector3f spineEnd = toCamera(pose, 0.0, torsoEndY, 0.0);
        lines.segment(spineStart.x, spineStart.y, spineStart.z, spineEnd.x, spineEnd.y, spineEnd.z, argb, width);

        // 2. Shoulders
        Vector3f shoulderL = toCamera(pose, -0.37, shoulderY, 0.0);
        Vector3f shoulderR = toCamera(pose, 0.37, shoulderY, 0.0);
        lines.segment(shoulderL.x, shoulderL.y, shoulderL.z, shoulderR.x, shoulderR.y, shoulderR.z, argb, width);

        // 3. Pelvis / Hips
        Vector3f hipL = toCamera(pose, -0.15, hipY, torsoZ);
        Vector3f hipR = toCamera(pose, 0.15, hipY, torsoZ);
        lines.segment(hipL.x, hipL.y, hipL.z, hipR.x, hipR.y, hipR.z, argb, width);

        // 4. Head
        pose.pushPose();
        float headY = crouching ? 1.05F : 1.40F;
        pose.translate(0.0F, headY, 0.0F);
        applyPartRotation(pose, model.head);
        Vector3f headBase = toCamera(pose, 0.0, 0.0, 0.0);
        Vector3f headTop = toCamera(pose, 0.0, 0.15, 0.0);
        lines.segment(headBase.x, headBase.y, headBase.z, headTop.x, headTop.y, headTop.z, argb, width);
        pose.popPose();

        // 5. Right Leg
        pose.pushPose();
        float rLegY = crouching ? 0.60F : 0.70F;
        float rLegZ = crouching ? 0.23F : 0.0F;
        pose.translate(0.15F, rLegY, rLegZ);
        applyPartRotation(pose, model.rightLeg);
        Vector3f rLegBase = toCamera(pose, 0.0, 0.0, 0.0);
        Vector3f rLegFoot = toCamera(pose, 0.0, -0.60, 0.0);
        lines.segment(rLegBase.x, rLegBase.y, rLegBase.z, rLegFoot.x, rLegFoot.y, rLegFoot.z, argb, width);
        pose.popPose();

        // 6. Left Leg
        pose.pushPose();
        float lLegY = crouching ? 0.60F : 0.70F;
        float lLegZ = crouching ? 0.23F : 0.0F;
        pose.translate(-0.15F, lLegY, lLegZ);
        applyPartRotation(pose, model.leftLeg);
        Vector3f lLegBase = toCamera(pose, 0.0, 0.0, 0.0);
        Vector3f lLegFoot = toCamera(pose, 0.0, -0.60, 0.0);
        lines.segment(lLegBase.x, lLegBase.y, lLegBase.z, lLegFoot.x, lLegFoot.y, lLegFoot.z, argb, width);
        pose.popPose();

        // 7. Right Arm
        pose.pushPose();
        float rArmY = crouching ? 1.05F : 1.35F;
        pose.translate(0.37F, rArmY, 0.0F);
        applyPartRotation(pose, model.rightArm);
        Vector3f rArmBase = toCamera(pose, 0.0, 0.0, 0.0);
        Vector3f rArmHand = toCamera(pose, 0.0, -0.55, 0.0);
        lines.segment(rArmBase.x, rArmBase.y, rArmBase.z, rArmHand.x, rArmHand.y, rArmHand.z, argb, width);
        pose.popPose();

        // 8. Left Arm
        pose.pushPose();
        float lArmY = crouching ? 1.05F : 1.35F;
        pose.translate(-0.37F, lArmY, 0.0F);
        applyPartRotation(pose, model.leftArm);
        Vector3f lArmBase = toCamera(pose, 0.0, 0.0, 0.0);
        Vector3f lArmHand = toCamera(pose, 0.0, -0.55, 0.0);
        lines.segment(lArmBase.x, lArmBase.y, lArmBase.z, lArmHand.x, lArmHand.y, lArmHand.z, argb, width);
        pose.popPose();

        pose.popPose();
    }
}

