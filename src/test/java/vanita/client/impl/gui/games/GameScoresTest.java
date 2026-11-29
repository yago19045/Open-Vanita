package vanita.client.impl.gui.games;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameScoresTest {

    @TempDir
    Path dir;

    @Test
    void keepsOnlyTheBestAndSurvivesAReload() {
        Path file = dir.resolve("games.json");
        GameScores scores = new GameScores(file);
        assertFalse(scores.has("snake"));
        assertTrue(scores.submit("snake", 10, false));
        assertFalse(scores.submit("snake", 7, false));
        assertTrue(scores.submit("mines.easy", 40, true));
        assertTrue(scores.submit("mines.easy", 35, true));
        scores.increment("pong.wins");
        scores.increment("pong.wins");

        GameScores again = new GameScores(file);
        assertEquals(10, again.best("snake"));
        assertEquals(35, again.best("mines.easy"));
        assertEquals(2, again.best("pong.wins"));
    }

    @Test
    void brokenFileStartsEmpty() throws IOException {
        Path file = dir.resolve("games.json");
        Files.writeString(file, "{not json");
        GameScores scores = new GameScores(file);
        assertEquals(0, scores.best("snake"));
        assertTrue(scores.submit("snake", 3, false));
        assertEquals(3, new GameScores(file).best("snake"));
    }
}
