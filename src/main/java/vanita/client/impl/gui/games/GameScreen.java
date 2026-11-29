package vanita.client.impl.gui.games;

import com.mojang.blaze3d.platform.InputConstants;
import vanita.client.impl.gui.games.GameDraw.Box;

/** One game on the games page: its logic steps in {@link #update}, and it draws itself into the area it is given. */
abstract class GameScreen {

    /** Its tile on the menu. */
    abstract String title();

    abstract String blurb();

    /** The best score line on its tile and in its header, e.g. "Best 42". */
    abstract String best(GameScores scores);

    /** Starts over. */
    abstract void reset();

    /** {@code dt} in seconds; not called while paused. */
    abstract void update(float dt);

    abstract void render(GameDraw d, Box area);

    /** What shows at the right of the header while playing: score, time... */
    abstract String status();

    /** Whether it runs against the clock: those get a 3-2-1 count before starting and after a pause. */
    boolean realtime() {
        return true;
    }

    /** Leaving the game for the menu. */
    void closed() {
    }

    /** The page stopped being shown (the GUI closed, another page): keys held now are let go. */
    void left() {
    }

    /** Whether leaving the page pauses it; an online match keeps going. */
    boolean pausable() {
        return true;
    }

    /** The hub's code of the game this screen follows when an online match of it is going, or null. */
    String onlineGame() {
        return null;
    }

    void keyPressed(int key) {
    }

    void charTyped(char c) {
    }

    void mouseClicked(double x, double y, int button) {
    }

    /** Whether {@code key} is held down right now, for games steered by holding keys. */
    static boolean held(int key) {
        return InputConstants.isKeyDown(key);
    }
}
