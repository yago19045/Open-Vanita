package vanita.client.impl.gui.games;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Uno card game engine supporting 2 to 4 players.
 */
public final class UnoLogic {

    public enum UnoColor { RED, YELLOW, GREEN, BLUE, WILD }

    public record UnoCard(UnoColor color, String value) {
        public boolean matches(UnoCard top, UnoColor chosenWild) {
            if (this.color == UnoColor.WILD) return true;
            if (top.color == UnoColor.WILD) return this.color == chosenWild;
            return this.color == top.color || this.value.equals(top.value);
        }

        public int rgb() {
            return switch (color) {
                case RED -> 0xd63031;
                case YELLOW -> 0xf1c40f;
                case GREEN -> 0x2ecc71;
                case BLUE -> 0x0984e3;
                case WILD -> 0x6c5ce7;
            };
        }
    }

    public static final class UnoPlayer {
        public final String name;
        public final boolean bot;
        public final List<UnoCard> hand = new ArrayList<>();

        public UnoPlayer(String name, boolean bot) {
            this.name = name;
            this.bot = bot;
        }
    }

    private final List<UnoPlayer> players = new ArrayList<>();
    private final List<UnoCard> drawPile = new ArrayList<>();
    private final List<UnoCard> discardPile = new ArrayList<>();
    private UnoColor chosenWildColor = UnoColor.RED;
    private int currentTurn;
    private boolean directionClockwise = true;
    private String winnerMsg = "";

    public UnoLogic() {
        resetGame(List.of(new UnoPlayer("Você", false), new UnoPlayer("Steve", true)));
    }

    public void resetGame(List<UnoPlayer> newPlayers) {
        players.clear();
        players.addAll(newPlayers);
        startNewGame();
    }

    public void startNewGame() {
        drawPile.clear();
        discardPile.clear();
        winnerMsg = "";
        currentTurn = 0;
        directionClockwise = true;

        UnoColor[] colors = {UnoColor.RED, UnoColor.YELLOW, UnoColor.GREEN, UnoColor.BLUE};
        for (UnoColor c : colors) {
            drawPile.add(new UnoCard(c, "0"));
            for (int i = 1; i <= 9; i++) {
                drawPile.add(new UnoCard(c, String.valueOf(i)));
                drawPile.add(new UnoCard(c, String.valueOf(i)));
            }
            drawPile.add(new UnoCard(c, "Skip"));
            drawPile.add(new UnoCard(c, "Skip"));
            drawPile.add(new UnoCard(c, "Rev"));
            drawPile.add(new UnoCard(c, "Rev"));
            drawPile.add(new UnoCard(c, "+2"));
            drawPile.add(new UnoCard(c, "+2"));
        }
        for (int i = 0; i < 4; i++) {
            drawPile.add(new UnoCard(UnoColor.WILD, "Wild"));
            drawPile.add(new UnoCard(UnoColor.WILD, "+4"));
        }
        Collections.shuffle(drawPile);

        for (UnoPlayer p : players) {
            p.hand.clear();
            for (int i = 0; i < 7; i++) p.hand.add(drawCard());
        }

        UnoCard first = drawCard();
        while (first.color == UnoColor.WILD) first = drawCard();
        discardPile.add(first);
        chosenWildColor = first.color;
    }

    private UnoCard drawCard() {
        if (drawPile.isEmpty()) {
            if (discardPile.size() > 1) {
                UnoCard top = discardPile.remove(discardPile.size() - 1);
                drawPile.addAll(discardPile);
                discardPile.clear();
                discardPile.add(top);
                Collections.shuffle(drawPile);
            } else {
                return new UnoCard(UnoColor.RED, "1");
            }
        }
        return drawPile.remove(drawPile.size() - 1);
    }

    public void playCard(int cardIndex, UnoColor wildChoice) {
        if (!winnerMsg.isEmpty() || players.isEmpty()) return;
        UnoPlayer p = players.get(currentTurn);
        if (cardIndex < 0 || cardIndex >= p.hand.size()) return;
        UnoCard card = p.hand.get(cardIndex);
        UnoCard top = topCard();

        if (!card.matches(top, chosenWildColor)) return;

        p.hand.remove(cardIndex);
        discardPile.add(card);
        if (card.color == UnoColor.WILD) {
            chosenWildColor = wildChoice != null ? wildChoice : UnoColor.RED;
        }

        if (p.hand.isEmpty()) {
            winnerMsg = p.name + " venceu a partida de Uno!";
            return;
        }

        // Handle card effects
        if (card.value.equals("Skip")) {
            advanceTurn();
        } else if (card.value.equals("Rev")) {
            directionClockwise = !directionClockwise;
        } else if (card.value.equals("+2")) {
            advanceTurn();
            UnoPlayer victim = players.get(currentTurn);
            victim.hand.add(drawCard());
            victim.hand.add(drawCard());
        } else if (card.value.equals("+4")) {
            advanceTurn();
            UnoPlayer victim = players.get(currentTurn);
            for (int i = 0; i < 4; i++) victim.hand.add(drawCard());
        }

        advanceTurn();
        checkBotTurn();
    }

    public void draw() {
        if (!winnerMsg.isEmpty() || players.isEmpty()) return;
        UnoPlayer p = players.get(currentTurn);
        p.hand.add(drawCard());
        advanceTurn();
        checkBotTurn();
    }

    private void advanceTurn() {
        if (players.isEmpty()) return;
        int step = directionClockwise ? 1 : -1;
        currentTurn = (currentTurn + step + players.size()) % players.size();
    }

    private void checkBotTurn() {
        if (!winnerMsg.isEmpty() || players.isEmpty()) return;
        UnoPlayer bot = players.get(currentTurn);
        if (!bot.bot) return;

        UnoCard top = topCard();
        int playable = -1;
        for (int i = 0; i < bot.hand.size(); i++) {
            if (bot.hand.get(i).matches(top, chosenWildColor)) {
                playable = i;
                break;
            }
        }
        if (playable != -1) {
            playCard(playable, UnoColor.BLUE);
        } else {
            draw();
        }
    }

    public UnoCard topCard() {
        return discardPile.isEmpty() ? new UnoCard(UnoColor.RED, "0") : discardPile.get(discardPile.size() - 1);
    }

    public List<UnoPlayer> players() { return players; }
    public UnoColor chosenWildColor() { return chosenWildColor; }
    public int currentTurn() { return currentTurn; }
    public String winnerMsg() { return winnerMsg; }
}
