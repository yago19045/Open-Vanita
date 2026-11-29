package vanita.client.impl.gui.games;

import vanita.client.impl.gui.games.ChessBoard.Move;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CancellationException;

/**
 * The computer player: an alpha-beta search to a fixed depth, then captures only until the position is quiet.
 * It weighs material and where pieces stand. It checks for interruption, so a search on another thread stops
 * when its future is cancelled.
 */
final class ChessAI {

    static final int MATE = 100_000;
    private static final int[] VALUE = {0, 100, 320, 330, 500, 900, 0};
    private static final int QUIET_DEPTH = 6;

    /** Bonus by square for white, a1 first; black reads it mirrored. Knights and bishops like the middle. */
    private static final int[] CENTER = {
            -20, -10, -10, -10, -10, -10, -10, -20,
            -10, 0, 0, 5, 5, 0, 0, -10,
            -10, 5, 10, 10, 10, 10, 5, -10,
            -10, 0, 10, 20, 20, 10, 0, -10,
            -10, 0, 10, 20, 20, 10, 0, -10,
            -10, 5, 10, 10, 10, 10, 5, -10,
            -10, 0, 0, 0, 0, 0, 0, -10,
            -20, -10, -10, -10, -10, -10, -10, -20};
    private static final int[] PAWN = {
            0, 0, 0, 0, 0, 0, 0, 0,
            5, 10, 10, -20, -20, 10, 10, 5,
            5, -5, -10, 0, 0, -10, -5, 5,
            0, 0, 0, 20, 20, 0, 0, 0,
            5, 5, 10, 25, 25, 10, 5, 5,
            10, 10, 20, 30, 30, 20, 10, 10,
            50, 50, 50, 50, 50, 50, 50, 50,
            0, 0, 0, 0, 0, 0, 0, 0};
    /** The king stays home behind its pawns until the endgame. */
    private static final int[] KING = {
            20, 30, 10, 0, 0, 10, 30, 20,
            20, 20, 0, 0, 0, 0, 20, 20,
            -10, -20, -20, -20, -20, -20, -20, -10,
            -20, -30, -30, -40, -40, -30, -30, -20,
            -30, -40, -40, -50, -50, -40, -40, -30,
            -30, -40, -40, -50, -50, -40, -40, -30,
            -30, -40, -40, -50, -50, -40, -40, -30,
            -30, -40, -40, -50, -50, -40, -40, -30};

    private ChessAI() {
    }

    /**
     * The move to play, searching {@code depth} plies; ties at the top are broken by {@code random}, so the
     * computer does not always play the same game.
     */
    static Move best(ChessBoard board, int depth, Random random) {
        List<Move> best = new ArrayList<>();
        int bestScore = -MATE * 2;
        int alpha = -MATE * 2;
        for (Move m : ordered(board, board.pseudoMoves(false))) {
            ChessBoard next = board.play(m);
            if (next.inCheck(board.side())) continue;
            // Searched one wider than alpha, so equally good moves still score exactly and can tie.
            int score = -search(next, depth - 1, -MATE * 2, -(alpha - 1), 1);
            if (score > bestScore) {
                bestScore = score;
                best.clear();
                best.add(m);
            } else if (score == bestScore) {
                best.add(m);
            }
            alpha = Math.max(alpha, score);
        }
        return best.isEmpty() ? null : best.get(random.nextInt(best.size()));
    }

    private static int search(ChessBoard board, int depth, int alpha, int beta, int ply) {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException();
        if (depth <= 0) return quiet(board, alpha, beta, QUIET_DEPTH);
        if (board.halfmoves() >= 100) return 0;
        boolean any = false;
        for (Move m : ordered(board, board.pseudoMoves(false))) {
            ChessBoard next = board.play(m);
            if (next.inCheck(board.side())) continue;
            any = true;
            int score = -search(next, depth - 1, -beta, -alpha, ply + 1);
            if (score >= beta) return beta;
            alpha = Math.max(alpha, score);
        }
        if (!any) return board.inCheck(board.side()) ? -MATE + ply : 0;
        return alpha;
    }

    /** Only captures and promotions, so the search never stops in the middle of an exchange. */
    private static int quiet(ChessBoard board, int alpha, int beta, int left) {
        int stand = evaluate(board);
        if (stand >= beta || left == 0) return stand >= beta ? beta : Math.max(alpha, stand);
        alpha = Math.max(alpha, stand);
        for (Move m : ordered(board, board.pseudoMoves(true))) {
            ChessBoard next = board.play(m);
            if (next.inCheck(board.side())) continue;
            int score = -quiet(next, -beta, -alpha, left - 1);
            if (score >= beta) return beta;
            alpha = Math.max(alpha, score);
        }
        return alpha;
    }

    /** Best captures first (most valuable victim, then cheapest attacker), which makes alpha-beta cut sooner. */
    private static List<Move> ordered(ChessBoard board, List<Move> moves) {
        moves.sort(Comparator.comparingInt(m -> -guess(board, m)));
        return moves;
    }

    private static int guess(ChessBoard board, Move m) {
        int victim = Math.abs(board.piece(m.to()));
        int attacker = Math.abs(board.piece(m.from()));
        int score = victim == 0 ? 0 : 10 * VALUE[victim] - VALUE[attacker];
        return score + VALUE[m.promo()];
    }

    /** The position's worth for the side to move. */
    static int evaluate(ChessBoard board) {
        int score = 0;
        for (int s = 0; s < 64; s++) {
            int p = board.piece(s);
            if (p == 0) continue;
            int type = Math.abs(p);
            int color = Integer.signum(p);
            // Black reads the tables from its own side of the board.
            int own = color == ChessBoard.WHITE ? s : s ^ 56;
            int worth = VALUE[type] + switch (type) {
                case ChessBoard.PAWN -> PAWN[own];
                case ChessBoard.KNIGHT -> CENTER[own] * 2;
                case ChessBoard.BISHOP, ChessBoard.QUEEN -> CENTER[own];
                case ChessBoard.KING -> KING[own];
                default -> 0;
            };
            score += worth * color;
        }
        return score * board.side();
    }
}
