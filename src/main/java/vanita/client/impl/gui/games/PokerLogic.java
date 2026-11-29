package vanita.client.impl.gui.games;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Texas Hold'em Poker engine supporting 2 to 6 players.
 */
public final class PokerLogic {

    public record Card(int suit, int rank) {
        // suit: 0=Hearts, 1=Diamonds, 2=Clubs, 3=Spades
        // rank: 2..14 (14 = Ace)
        public String rankStr() {
            return switch (rank) {
                case 14 -> "A";
                case 13 -> "K";
                case 12 -> "Q";
                case 11 -> "J";
                case 10 -> "10";
                default -> String.valueOf(rank);
            };
        }

        public String suitStr() {
            return switch (suit) {
                case 0 -> "♥";
                case 1 -> "♦";
                case 2 -> "♣";
                case 3 -> "♠";
                default -> "?";
            };
        }

        public boolean isRed() {
            return suit == 0 || suit == 1;
        }
    }

    public static final class PlayerState {
        public final String name;
        public final boolean bot;
        public int chips = 1000;
        public int currentBet;
        public boolean folded;
        public boolean allIn;
        public final List<Card> hand = new ArrayList<>(2);

        public PlayerState(String name, boolean bot) {
            this.name = name;
            this.bot = bot;
        }
    }

    public enum Phase { PRE_FLOP, FLOP, TURN, RIVER, SHOWDOWN }

    private final List<PlayerState> players = new ArrayList<>();
    private final List<Card> deck = new ArrayList<>(52);
    private final List<Card> community = new ArrayList<>(5);
    private Phase phase = Phase.PRE_FLOP;
    private int pot;
    private int currentHighestBet;
    private int activePlayerIndex;
    private int dealerIndex;
    private String winnerMsg = "";

    public PokerLogic() {
        resetGame(List.of(new PlayerState("Você", false), new PlayerState("Steve", true)));
    }

    public void resetGame(List<PlayerState> newPlayers) {
        players.clear();
        players.addAll(newPlayers);
        dealerIndex = 0;
        startNewHand();
    }

    public void startNewHand() {
        deck.clear();
        for (int s = 0; s < 4; s++) {
            for (int r = 2; r <= 14; r++) {
                deck.add(new Card(s, r));
            }
        }
        Collections.shuffle(deck);

        community.clear();
        pot = 0;
        currentHighestBet = 20; // Big blind
        phase = Phase.PRE_FLOP;
        winnerMsg = "";

        for (PlayerState p : players) {
            p.hand.clear();
            p.folded = p.chips <= 0;
            p.currentBet = 0;
            p.allIn = false;
            if (!p.folded) {
                p.hand.add(deck.remove(deck.size() - 1));
                p.hand.add(deck.remove(deck.size() - 1));
            }
        }

        // Post blinds
        if (players.size() >= 2) {
            int sbIdx = (dealerIndex + 1) % players.size();
            int bbIdx = (dealerIndex + 2) % players.size();
            betPlayer(players.get(sbIdx), 10);
            betPlayer(players.get(bbIdx), 20);
            activePlayerIndex = (dealerIndex + 3) % players.size();
        }
    }

    private void betPlayer(PlayerState p, int amount) {
        int actual = Math.min(p.chips, amount);
        p.chips -= actual;
        p.currentBet += actual;
        pot += actual;
        if (p.chips == 0) p.allIn = true;
        if (p.currentBet > currentHighestBet) currentHighestBet = p.currentBet;
    }

    public void playerAction(String action) {
        if (phase == Phase.SHOWDOWN || players.isEmpty()) return;
        PlayerState p = players.get(activePlayerIndex);
        switch (action.toLowerCase(java.util.Locale.ROOT)) {
            case "fold" -> p.folded = true;
            case "check" -> {
                // Allowed if currentBet == currentHighestBet
            }
            case "call" -> {
                int needed = currentHighestBet - p.currentBet;
                betPlayer(p, needed);
            }
            case "raise" -> {
                int raiseTo = currentHighestBet + 40;
                int needed = raiseTo - p.currentBet;
                betPlayer(p, needed);
            }
        }
        advanceTurn();
    }

    private void advanceTurn() {
        // Check if only one player remaining
        int active = 0;
        PlayerState last = null;
        for (PlayerState p : players) {
            if (!p.folded) { active++; last = p; }
        }
        if (active <= 1 && last != null) {
            last.chips += pot;
            winnerMsg = last.name + " venceu a mão!";
            phase = Phase.SHOWDOWN;
            return;
        }

        // Next active player
        int tries = 0;
        do {
            activePlayerIndex = (activePlayerIndex + 1) % players.size();
            tries++;
        } while (tries < players.size() && (players.get(activePlayerIndex).folded || players.get(activePlayerIndex).allIn));

        // Check if round of betting is done
        boolean roundDone = true;
        for (PlayerState p : players) {
            if (!p.folded && !p.allIn && p.currentBet < currentHighestBet) {
                roundDone = false;
                break;
            }
        }

        if (roundDone || tries >= players.size()) {
            nextPhase();
        } else if (players.get(activePlayerIndex).bot && phase != Phase.SHOWDOWN) {
            botAction();
        }
    }

    private void nextPhase() {
        for (PlayerState p : players) p.currentBet = 0;
        currentHighestBet = 0;
        activePlayerIndex = (dealerIndex + 1) % players.size();

        switch (phase) {
            case PRE_FLOP -> {
                phase = Phase.FLOP;
                community.add(deck.remove(deck.size() - 1));
                community.add(deck.remove(deck.size() - 1));
                community.add(deck.remove(deck.size() - 1));
            }
            case FLOP -> {
                phase = Phase.TURN;
                community.add(deck.remove(deck.size() - 1));
            }
            case TURN -> {
                phase = Phase.RIVER;
                community.add(deck.remove(deck.size() - 1));
            }
            case RIVER -> {
                phase = Phase.SHOWDOWN;
                evaluateShowdown();
                return;
            }
        }

        if (players.get(activePlayerIndex).bot) botAction();
    }

    private void botAction() {
        PlayerState bot = players.get(activePlayerIndex);
        if (bot.folded || bot.allIn) { advanceTurn(); return; }
        // Simple poker AI
        int needed = currentHighestBet - bot.currentBet;
        if (needed == 0) {
            playerAction("check");
        } else if (needed <= 40) {
            playerAction("call");
        } else {
            if (Math.random() < 0.6) playerAction("call");
            else playerAction("fold");
        }
    }

    private void evaluateShowdown() {
        PlayerState bestPlayer = null;
        int bestScore = -1;
        for (PlayerState p : players) {
            if (p.folded) continue;
            int score = scoreHand(p.hand, community);
            if (score > bestScore) {
                bestScore = score;
                bestPlayer = p;
            }
        }
        if (bestPlayer != null) {
            bestPlayer.chips += pot;
            winnerMsg = bestPlayer.name + " venceu com a melhor mão!";
        }
    }

    private int scoreHand(List<Card> hole, List<Card> comm) {
        List<Card> all = new ArrayList<>(hole);
        all.addAll(comm);
        int maxRank = 0;
        for (Card c : all) if (c.rank > maxRank) maxRank = c.rank;
        return maxRank;
    }

    public List<PlayerState> players() { return players; }
    public List<Card> community() { return community; }
    public Phase phase() { return phase; }
    public int pot() { return pot; }
    public int currentHighestBet() { return currentHighestBet; }
    public int activePlayerIndex() { return activePlayerIndex; }
    public String winnerMsg() { return winnerMsg; }
}
