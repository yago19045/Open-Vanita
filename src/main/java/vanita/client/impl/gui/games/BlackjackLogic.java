package vanita.client.impl.gui.games;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Blackjack (21) engine: Você vs Dealer (jogo de 2), com pontuação contínua e rodadas infinitas.
 */
public final class BlackjackLogic {

    public record Card(int suit, int rank) {
        public String rankStr() {
            return switch (rank) {
                case 1 -> "A";
                case 11 -> "J";
                case 12 -> "Q";
                case 13 -> "K";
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

        public int value() {
            if (rank == 1) return 11;
            return Math.min(rank, 10);
        }

        public boolean isRed() { return suit == 0 || suit == 1; }
    }

    public static final class Hand {
        public final String name;
        public final boolean bot;
        public final List<Card> cards = new ArrayList<>();
        public boolean stood;
        public boolean bust;

        public Hand(String name, boolean bot) {
            this.name = name;
            this.bot = bot;
        }

        public int total() {
            int sum = 0;
            int aces = 0;
            for (Card c : cards) {
                sum += c.value();
                if (c.rank == 1) aces++;
            }
            while (sum > 21 && aces > 0) {
                sum -= 10;
                aces--;
            }
            return sum;
        }

        public boolean isNaturalBlackjack() {
            return cards.size() == 2 && total() == 21;
        }
    }

    private final Hand player = new Hand("Você", false);
    private final Hand dealer = new Hand("Dealer", true);
    private final List<Hand> playerList = List.of(player);
    private final List<Card> deck = new ArrayList<>(52);

    private boolean roundOver;
    private String resultMsg = "";
    private int score = 0;
    private int wins = 0;
    private int losses = 0;
    private int pushes = 0;
    private int streak = 0;
    private int round = 0;

    public BlackjackLogic() {
        startNewRound();
    }

    public void startNewRound() {
        round++;
        deck.clear();
        for (int s = 0; s < 4; s++) {
            for (int r = 1; r <= 13; r++) deck.add(new Card(s, r));
        }
        Collections.shuffle(deck);

        dealer.cards.clear();
        dealer.stood = false;
        dealer.bust = false;
        dealer.cards.add(deck.remove(deck.size() - 1));
        dealer.cards.add(deck.remove(deck.size() - 1));

        player.cards.clear();
        player.stood = false;
        player.bust = false;
        player.cards.add(deck.remove(deck.size() - 1));
        player.cards.add(deck.remove(deck.size() - 1));

        roundOver = false;
        resultMsg = "";

        // Checagem imediata de Blackjack natural (21 com 2 cartas)
        boolean playerBj = player.isNaturalBlackjack();
        boolean dealerBj = dealer.isNaturalBlackjack();

        if (playerBj && dealerBj) {
            player.stood = true;
            dealer.stood = true;
            roundOver = true;
            pushes++;
            score += 25;
            resultMsg = "Empate de Blackjack! Ambos tiraram 21 (+25 pts)";
        } else if (playerBj) {
            player.stood = true;
            dealer.stood = true;
            roundOver = true;
            wins++;
            streak++;
            score += 150;
            resultMsg = "🔥 BLACKJACK NATURAL! Você fez 21 (+150 pts)!";
        } else if (dealerBj) {
            dealer.stood = true;
            player.stood = true;
            roundOver = true;
            losses++;
            streak = 0;
            score = Math.max(0, score - 50);
            resultMsg = "Dealer tirou Blackjack Natural de 21 (-50 pts).";
        }
    }

    public void hit() {
        if (roundOver || player.stood || player.bust) return;
        player.cards.add(deck.remove(deck.size() - 1));
        if (player.total() > 21) {
            player.bust = true;
            player.stood = true;
            roundOver = true;
            losses++;
            streak = 0;
            score = Math.max(0, score - 50);
            resultMsg = "Você estourou com " + player.total() + "! (-50 pts)";
        } else if (player.total() == 21) {
            player.stood = true;
            stand();
        }
    }

    public void stand() {
        if (roundOver) return;
        player.stood = true;

        // Dealer joga: compra até ter pelo menos 17
        while (dealer.total() < 17) {
            dealer.cards.add(deck.remove(deck.size() - 1));
        }
        if (dealer.total() > 21) dealer.bust = true;
        dealer.stood = true;
        roundOver = true;

        int pTotal = player.total();
        int dTotal = dealer.bust ? 0 : dealer.total();

        if (dealer.bust) {
            wins++;
            streak++;
            int gained = 100 + Math.min(100, streak * 20);
            score += gained;
            resultMsg = "Dealer estourou com " + dealer.total() + "! Você venceu (+" + gained + " pts)!";
        } else if (pTotal > dTotal) {
            wins++;
            streak++;
            int gained = 100 + Math.min(100, streak * 20);
            score += gained;
            resultMsg = "Você venceu com " + pTotal + " contra " + dTotal + " (+" + gained + " pts)!";
        } else if (pTotal < dTotal) {
            losses++;
            streak = 0;
            score = Math.max(0, score - 50);
            resultMsg = "Dealer venceu com " + dTotal + " contra " + pTotal + " (-50 pts).";
        } else {
            pushes++;
            score += 25;
            resultMsg = "Empate (Push)! (" + pTotal + ") (+25 pts)";
        }
    }

    public void resetScore() {
        score = 0;
        wins = 0;
        losses = 0;
        pushes = 0;
        streak = 0;
        round = 0;
        startNewRound();
    }

    public List<Hand> players() { return playerList; }
    public Hand player() { return player; }
    public Hand dealer() { return dealer; }
    public int currentTurn() { return 0; }
    public boolean roundOver() { return roundOver; }
    public String resultMsg() { return resultMsg; }
    public int score() { return score; }
    public int wins() { return wins; }
    public int losses() { return losses; }
    public int pushes() { return pushes; }
    public int streak() { return streak; }
    public int round() { return round; }
}
