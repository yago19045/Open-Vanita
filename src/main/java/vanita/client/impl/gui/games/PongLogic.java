package vanita.client.impl.gui.games;

import java.util.Random;

/**
 * Ping pong against the computer on a {@value #W}×{@value #H} field: you on the left, first to {@value #TARGET}.
 * The ball leaves a paddle at an angle set by where it hit, a little faster each time.
 */
public final class PongLogic {

    public static final float W = 200;
    public static final float H = 120;
    public static final float PADDLE_H = 24;
    public static final float PADDLE_W = 3;
    public static final float PADDLE_INSET = 6;
    public static final float BALL = 4;
    public static final int TARGET = 7;

    static final float START_SPEED = 110;
    static final float MAX_SPEED = 260;
    static final float SPEEDUP = 1.06f;
    static final float PLAYER_SPEED = 150;
    /** How fast the computer's paddle moves, by level: easy, normal, hard. */
    static final float[] AI_SPEEDS = {70, 95, 135};
    /** Sideways pull given to the ball by a paddle that is moving when it hits, in units per second squared. */
    static final float SPIN = 260;
    /** How quickly the pull fades, as the share left after a second. */
    static final float SPIN_FADE = 0.25f;
    static final float MAX_ANGLE = (float) Math.toRadians(60);
    static final float SERVE_DELAY = 0.8f;
    /** How long a remote paddle still counts as moving after it last moved, for the curve it puts on the ball. */
    static final float REMOTE_IDLE = 0.1f;

    private final Random random;
    private float playerY;
    private float aiY;
    private float ballX;
    private float ballY;
    private float vx;
    private float vy;
    private float speed;
    private float serveDelay;
    private int playerScore;
    private int aiScore;
    private int move;
    private int aiMove;
    private int level = 1;
    private float spin;
    private Event event = Event.NONE;
    /** The right paddle is an online opponent's, put where they say, instead of the computer's. */
    private boolean remote;
    private float remoteIdle;

    /** What the last update did, for the screen's effects. */
    public enum Event {
        NONE, PADDLE, WALL, PLAYER_SCORES, AI_SCORES
    }

    public PongLogic(Random random) {
        this.random = random;
        reset();
    }

    public void reset() {
        playerScore = 0;
        aiScore = 0;
        playerY = H / 2;
        aiY = H / 2;
        aiMove = 0;
        remoteIdle = 0;
        serve(random.nextBoolean() ? 1 : -1);
    }

    /** 0 easy, 1 normal, 2 hard. */
    public void level(int level) {
        this.level = Math.max(0, Math.min(AI_SPEEDS.length - 1, level));
    }

    public int level() {
        return level;
    }

    private void serve(int towardsX) {
        ballX = W / 2;
        ballY = H / 2;
        speed = START_SPEED;
        spin = 0;
        float angle = (random.nextFloat() * 2 - 1) * (float) Math.toRadians(30);
        vx = towardsX * speed * (float) Math.cos(angle);
        vy = speed * (float) Math.sin(angle);
        serveDelay = SERVE_DELAY;
    }

    /** -1 up, 1 down, 0 still. */
    public void move(int direction) {
        move = Integer.signum(direction);
    }

    /** The right paddle steered from outside (an online opponent) instead of by the computer. */
    public void remote(boolean on) {
        remote = on;
    }

    /** The online opponent's paddle where they last said; moving, it curves the ball for a moment. */
    public void opponentPaddle(float y) {
        float next = clampPaddle(y);
        int direction = (int) Math.signum(next - aiY);
        if (direction != 0) {
            aiMove = direction;
            remoteIdle = REMOTE_IDLE;
        }
        aiY = next;
    }

    public void update(float dt) {
        event = Event.NONE;
        if (over()) return;
        playerY = clampPaddle(playerY + move * PLAYER_SPEED * dt);
        if (remote) {
            // An online opponent's paddle only moves when they say; it stops curving once they stop.
            remoteIdle -= dt;
            if (remoteIdle <= 0) aiMove = 0;
        } else {
            // The computer follows the ball while it comes its way, and drifts back to the middle otherwise.
            float target = vx > 0 ? ballY : H / 2;
            float gap = target - aiY;
            float reach = AI_SPEEDS[level] * dt;
            float step = Math.max(-reach, Math.min(reach, gap));
            aiMove = Math.abs(step) > reach * 0.5f ? (int) Math.signum(step) : 0;
            aiY = clampPaddle(aiY + step);
        }
        if (serveDelay > 0) {
            serveDelay -= dt;
            return;
        }
        float lastX = ballX;
        vy += spin * dt;
        spin *= (float) Math.pow(SPIN_FADE, dt);
        ballX += vx * dt;
        ballY += vy * dt;
        float r = BALL / 2;
        if (ballY < r) {
            ballY = r;
            vy = Math.abs(vy);
            spin = -spin * 0.5f;
            event = Event.WALL;
        } else if (ballY > H - r) {
            ballY = H - r;
            vy = -Math.abs(vy);
            spin = -spin * 0.5f;
            event = Event.WALL;
        }
        float leftFace = PADDLE_INSET + PADDLE_W;
        float rightFace = W - PADDLE_INSET - PADDLE_W;
        if (vx < 0 && lastX - r >= leftFace && ballX - r < leftFace && touches(playerY)) {
            bounce(playerY, 1);
            spin = move * SPIN;
            ballX = leftFace + r;
            event = Event.PADDLE;
        } else if (vx > 0 && lastX + r <= rightFace && ballX + r > rightFace && touches(aiY)) {
            bounce(aiY, -1);
            // An online opponent curves it like the player does; of the computers, only the hard one does.
            spin = remote ? aiMove * SPIN : level == 2 ? aiMove * SPIN * 0.6f : 0;
            ballX = rightFace - r;
            event = Event.PADDLE;
        }
        if (ballX < -r) {
            aiScore++;
            event = Event.AI_SCORES;
            if (!over()) serve(-1);
        } else if (ballX > W + r) {
            playerScore++;
            event = Event.PLAYER_SCORES;
            if (!over()) serve(1);
        }
    }

    public Event event() {
        return event;
    }

    public float spin() {
        return spin;
    }

    public float speed() {
        return speed;
    }

    private boolean touches(float paddleY) {
        return Math.abs(ballY - paddleY) <= PADDLE_H / 2 + BALL / 2;
    }

    private void bounce(float paddleY, int towardsX) {
        float offset = Math.max(-1, Math.min(1, (ballY - paddleY) / (PADDLE_H / 2)));
        float angle = offset * MAX_ANGLE;
        speed = Math.min(MAX_SPEED, speed * SPEEDUP);
        vx = towardsX * speed * (float) Math.cos(angle);
        vy = speed * (float) Math.sin(angle);
    }

    static float clampPaddle(float y) {
        return Math.max(PADDLE_H / 2, Math.min(H - PADDLE_H / 2, y));
    }

    /** For tests: the ball somewhere known, already in play. */
    void place(float x, float y, float velocityX, float velocityY) {
        ballX = x;
        ballY = y;
        vx = velocityX;
        vy = velocityY;
        speed = (float) Math.hypot(velocityX, velocityY);
        serveDelay = 0;
    }

    /** For tests. */
    void paddles(float player, float ai) {
        playerY = player;
        aiY = ai;
    }

    public boolean over() {
        return playerScore >= TARGET || aiScore >= TARGET;
    }

    public boolean playerWon() {
        return playerScore >= TARGET;
    }

    public float playerY() {
        return playerY;
    }

    public float aiY() {
        return aiY;
    }

    public float ballX() {
        return ballX;
    }

    public float ballY() {
        return ballY;
    }

    public float vx() {
        return vx;
    }

    public float vy() {
        return vy;
    }

    public int playerScore() {
        return playerScore;
    }

    public int aiScore() {
        return aiScore;
    }

    public boolean serving() {
        return serveDelay > 0;
    }
}
