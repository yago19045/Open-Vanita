package vanita.client.impl.grim.mine;

/** GrimSpeedmine's settings as GrimMineCore reads them each tick. */
public record GrimMineConfig(float speed, boolean instant, boolean doubleBreak, boolean autoSwitch, boolean mineAir,
                             boolean checkGround, boolean checkFly, int retryTicks, int miningTicks) {}
