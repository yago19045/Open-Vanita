package vanita.client.impl.gui.games;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Truco Paulista engine supporting 2 to 4 players (1v1 or 2v2).
 */
public final class TrucoLogic {

    public record Card(int suit, int rank) {
        // suit: 0=Ouros(♦), 1=Espadas(♠), 2=Copas(♥), 3=Paus(♣)
        // rank: 4, 5, 6, 7, 11(Q), 12(J), 13(K), 14(A), 15(2), 16(3)
        public String rankStr() {
            return switch (rank) {
                case 11 -> "Q";
                case 12 -> "J";
                case 13 -> "K";
                case 14 -> "A";
                case 15 -> "2";
                case 16 -> "3";
                default -> String.valueOf(rank);
            };
        }

        public String suitStr() {
            return switch (suit) {
                case 0 -> "♦";
                case 1 -> "♠";
                case 2 -> "♥";
                case 3 -> "♣";
                default -> "?";
            };
        }

        public boolean isRed() { return suit == 0 || suit == 2; }

        public int power(int manilhaRank) {
            if (rank == manilhaRank) {
                return 100 + suit; // Zap (3) is highest manilha
            }
            return rank;
        }
    }

    public static final class TrucoPlayer {
        public final String name;
        public final boolean bot;
        public final int team; // 0 or 1
        public final List<Card> hand = new ArrayList<>(3);
        public int roundWins;

        public TrucoPlayer(String name, boolean bot, int team) {
            this.name = name;
            this.bot = bot;
            this.team = team;
        }
    }

    public record PlayedCard(Card card, TrucoPlayer player) {}

    private final List<TrucoPlayer> players = new ArrayList<>();
    private final List<Card> deck = new ArrayList<>(40);
    private final List<PlayedCard> currentTrick = new ArrayList<>();
    private Card vira;
    private int manilhaRank;
    private int team0Score;
    private int team1Score;
    private int handValue = 1;
    private int currentTurn;
    private int handStarter;
    private int team0Tricks;
    private int team1Tricks;
    private String trucoShout = "";
    private String winnerMsg = "";

    public TrucoLogic() {
        resetGame(List.of(new TrucoPlayer("Você", false, 0), new TrucoPlayer("Steve", true, 1)));
    }

    public void resetGame(List<TrucoPlayer> newPlayers) {
        players.clear();
        players.addAll(newPlayers);
        team0Score = 0;
        team1Score = 0;
        handStarter = 0;
        startNewHand();
    }

    public void startNewHand() {
        deck.clear();
        int[] ranks = {4, 5, 6, 7, 11, 12, 13, 14, 15, 16};
        for (int s = 0; s < 4; s++) {
            for (int r : ranks) deck.add(new Card(s, r));
        }
        Collections.shuffle(deck);

        vira = deck.remove(deck.size() - 1);
        manilhaRank = nextRank(vira.rank);

        for (TrucoPlayer p : players) {
            p.hand.clear();
            for (int i = 0; i < 3; i++) p.hand.add(deck.remove(deck.size() - 1));
        }

        handValue = 1;
        team0Tricks = 0;
        team1Tricks = 0;
        currentTrick.clear();
        currentTurn = handStarter;
        trucoShout = "";
        winnerMsg = "";
    }

    private static int nextRank(int r) {
        return switch (r) {
            case 4 -> 5;
            case 5 -> 6;
            case 6 -> 7;
            case 7 -> 11;
            case 11 -> 12;
            case 12 -> 13;
            case 13 -> 14;
            case 14 -> 15;
            case 15 -> 16;
            case 16 -> 4;
            default -> 4;
        };
    }

    public void playCard(int index) {
        if (!winnerMsg.isEmpty() || players.isEmpty()) return;
        TrucoPlayer p = players.get(currentTurn);
        if (index < 0 || index >= p.hand.size()) return;

        Card c = p.hand.remove(index);
        currentTrick.add(new PlayedCard(c, p));

        if (currentTrick.size() >= players.size()) {
            endTrick();
        } else {
            advanceTurn();
            checkBotTurn();
        }
    }

    public void askTruco() {
        if (handValue == 1) { handValue = 3; trucoShout = "TRUCO!"; }
        else if (handValue == 3) { handValue = 6; trucoShout = "SEIS!"; }
        else if (handValue == 6) { handValue = 9; trucoShout = "NOVE!"; }
        else if (handValue == 9) { handValue = 12; trucoShout = "DOZE!"; }
        checkBotTurn();
    }

    private void endTrick() {
        PlayedCard best = null;
        int highestPower = -1;
        boolean tie = false;

        for (PlayedCard pc : currentTrick) {
            int pow = pc.card().power(manilhaRank);
            if (pow > highestPower) {
                highestPower = pow;
                best = pc;
                tie = false;
            } else if (pow == highestPower) {
                tie = true;
            }
        }

        if (tie) {
            // Cangoou (empate na vira)
            team0Tricks++;
            team1Tricks++;
        } else if (best != null) {
            if (best.player().team == 0) team0Tricks++;
            else team1Tricks++;
            currentTurn = players.indexOf(best.player());
        }

        currentTrick.clear();

        // Check if hand is won (best of 3)
        if (team0Tricks >= 2 || (team0Tricks == 1 && team1Tricks == 0 && (team0Tricks + team1Tricks >= 2))) {
            awardHand(0);
        } else if (team1Tricks >= 2 || (team1Tricks == 1 && team0Tricks == 0 && (team0Tricks + team1Tricks >= 2))) {
            awardHand(1);
        } else if (players.get(0).hand.isEmpty()) {
            // 3rd round tied
            if (team0Tricks >= team1Tricks) awardHand(0);
            else awardHand(1);
        } else {
            checkBotTurn();
        }
    }

    private void awardHand(int winningTeam) {
        if (winningTeam == 0) team0Score += handValue;
        else team1Score += handValue;

        if (team0Score >= 12) {
            winnerMsg = "Seu time venceu a partida de Truco!";
        } else if (team1Score >= 12) {
            winnerMsg = "O time adversário venceu a partida de Truco!";
        } else {
            handStarter = (handStarter + 1) % players.size();
            startNewHand();
        }
    }

    private void advanceTurn() {
        if (players.isEmpty()) return;
        currentTurn = (currentTurn + 1) % players.size();
    }

    private void checkBotTurn() {
        if (!winnerMsg.isEmpty() || players.isEmpty()) return;
        TrucoPlayer bot = players.get(currentTurn);
        if (!bot.bot) return;

        if (!bot.hand.isEmpty()) {
            // Bot plays highest or lowest card
            playCard(bot.hand.size() - 1);
        }
    }

    public List<TrucoPlayer> players() { return players; }
    public Card vira() { return vira; }
    public int manilhaRank() { return manilhaRank; }
    public int team0Score() { return team0Score; }
    public int team1Score() { return team1Score; }
    public int handValue() { return handValue; }
    public int currentTurn() { return currentTurn; }
    public List<PlayedCard> currentTrick() { return currentTrick; }
    public String trucoShout() { return trucoShout; }
    public String winnerMsg() { return winnerMsg; }
}
