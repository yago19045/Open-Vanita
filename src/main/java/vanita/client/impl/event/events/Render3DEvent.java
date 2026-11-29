package vanita.client.impl.event.events;

import vanita.client.impl.event.Event;
import com.mojang.blaze3d.vertex.PoseStack;

public record Render3DEvent(PoseStack poseStack, float partialTicks) implements Event {
    public PoseStack getMatrix() {
        return poseStack;
    }

    public float getDelta() {
        return partialTicks;
    }
}