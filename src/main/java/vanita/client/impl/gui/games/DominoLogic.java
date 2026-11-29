package vanita.client.impl.gui.games;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Double-Six Dominoes game engine supporting 2 to 4 players.
 */
public final class DominoLogic {

    public record Tile(int left, int right) {
        public boolean matches(int value) {
            return left == value || right == value;
        }

        public Tile flipped() {
            return new Tile(right, left);
        }

        public int points() {
            return left + right;
        }
    }

    public static final class DominoPlayer {
        public final String name;
        public final boolean bot;
        public final List<Tile> hand = new ArrayList<>();

        public DominoPlayer(String name, boolean bot) {
            this.name = name;
            this.bot = bot;
        }
    }

    private final List<DominoPlayer> players = new ArrayList<>();
    private final List<Tile> boneyard = new ArrayList<>(28);
    private final List<Tile> board = new ArrayList<>(28);
    private int currentTurn;
    private int passesInRow;
    private String winnerMsg = "";

    public DominoLogic() {
        resetGame(List.of(new DominoPlayer("Você", false), new DominoPlayer("Steve", true)));
    }

    public void resetGame(List<DominoPlayer> newPlayers) {
        players.clear();
        players.addAll(newPlayers);
        startNewGame();
    }

    public void startNewGame() {
        boneyard.clear();
        board.clear();
        winnerMsg = "";
        currentTurn = 0;
        passesInRow = 0;

        for (int i = 0; i <= 6; i++) {
            for (int j = i; j <= 6; j++) {
                boneyard.add(new Tile(i, j));
            }
        }
        Collections.shuffle(boneyard);

        int handSize = players.size() <= 2 ? 7 : 5;
        for (DominoPlayer p : players) {
            p.hand.clear();
            for (int i = 0; i < handSize; i++) {
                p.hand.add(boneyard.remove(boneyard.size() - 1));
            }
        }

        // First tile to board
        board.add(boneyard.remove(boneyard.size() - 1));
    }

    public int leftEnd() {
        return board.isEmpty() ? -1 : board.get(0).left;
    }

    public int rightEnd() {
        return board.isEmpty() ? -1 : board.get(board.size() - 1).right;
    }

    public boolean canPlay(Tile t) {
        if (board.isEmpty()) return true;
        return t.matches(leftEnd()) || t.matches(rightEnd());
    }

    public void playTile(int index, boolean playOnLeft) {
        if (!winnerMsg.isEmpty() || players.isEmpty()) return;
        DominoPlayer p = players.get(currentTurn);
        if (index < 0 || index >= p.hand.size()) return;
        Tile t = p.hand.get(index);

        if (board.isEmpty()) {
            p.hand.remove(index);
            board.add(t);
        } else if (playOnLeft && t.matches(leftEnd())) {
            p.hand.remove(index);
            if (t.right == leftEnd()) board.add(0, t);
            else board.add(0, t.flipped());
        } else if (!playOnLeft && t.matches(rightEnd())) {
            p.hand.remove(index);
            if (t.left == rightEnd()) board.add(t);
            else board.add(t.flipped());
        } else {
            return;
        }

        passesInRow = 0;
        if (p.hand.isEmpty()) {
            winnerMsg = p.name + " bateu e venceu o Dominó!";
            return;
        }

        advanceTurn();
        checkBotTurn();
    }

    public void passOrDraw() {
        if (!winnerMsg.isEmpty() || players.isEmpty()) return;
        DominoPlayer p = players.get(currentTurn);
        if (!boneyard.isEmpty()) {
            p.hand.add(boneyard.remove(boneyard.size() - 1));
        } else {
            passesInRow++;
            if (passesInRow >= players.size()) {
                // Game locked: lowest pips wins
                DominoPlayer lowest = null;
                int minPips = Integer.MAX_VALUE;
                for (DominoPlayer pl : players) {
                    int sum = 0;
                    for (Tile t : pl.hand) sum += t.points();
                    if (sum < minPips) {
                        minPips = sum;
                        lowest = pl;
                    }
                }
                winnerMsg = "Jogo trancado! " + (lowest != null ? lowest.name : "") + " venceu com menos pontos!";
                return;
            }
            advanceTurn();
        }
        checkBotTurn();
    }

    private void advanceTurn() {
        if (players.isEmpty()) return;
        currentTurn = (currentTurn + 1) % players.size();
    }

    private void checkBotTurn() {
        if (!winnerMsg.isEmpty() || players.isEmpty()) return;
        DominoPlayer bot = players.get(currentTurn);
        if (!bot.bot) return;

        for (int i = 0; i < bot.hand.size(); i++) {
            Tile t = bot.hand.get(i);
            if (t.matches(leftEnd())) {
                playTile(i, true);
                return;
            } else if (t.matches(rightEnd())) {
                playTile(i, false);
                return;
            }
        }
        passOrDraw();
    }

    public List<DominoPlayer> players() { return players; }
    public List<Tile> board() { return board; }
    public List<Tile> boneyard() { return boneyard; }
    public int currentTurn() { return currentTurn; }
    public String winnerMsg() { return winnerMsg; }
}
