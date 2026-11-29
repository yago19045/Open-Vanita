package vanita.client.impl.gui.games;

import vanita.client.impl.gui.games.ChessBoard.Move;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A game of chess: the current position, the moves that led there (with the positions before each, so they can be
 * taken back), each move in algebraic notation, and how it ended.
 */
public final class ChessLogic {

    public enum Result {
        PLAYING(""), WHITE_WINS("Checkmate"), BLACK_WINS("Checkmate"), STALEMATE("Stalemate"),
        FIFTY_MOVES("Draw by the fifty-move rule"), REPETITION("Draw by repetition"),
        MATERIAL("Draw, not enough to mate");

        public final String text;

        Result(String text) {
            this.text = text;
        }
    }

    private final Map<String, Integer> seen = new HashMap<>();
    private final List<Move> moves = new ArrayList<>();
    private final List<ChessBoard> before = new ArrayList<>();
    private final List<String> notation = new ArrayList<>();
    /** The piece each move took, signed by colour, or 0. */
    private final List<Integer> taken = new ArrayList<>();
    private ChessBoard board;
    private List<Move> legal;
    private Result result;

    public ChessLogic() {
        reset(ChessBoard.start());
    }

    public void reset() {
        reset(ChessBoard.start());
    }

    void reset(ChessBoard from) {
        seen.clear();
        moves.clear();
        before.clear();
        notation.clear();
        taken.clear();
        board = from;
        seen.merge(board.key(), 1, Integer::sum);
        settle();
    }

    /** Plays {@code m} if it is legal now; returns whether it was. */
    public boolean play(Move m) {
        if (over() || !legal.contains(m)) return false;
        String san = san(board, m, legal);
        int p = board.piece(m.from());
        int took = board.piece(m.to());
        // En passant: a pawn moving sideways onto an empty square takes the pawn beside it.
        if (Math.abs(p) == ChessBoard.PAWN && took == 0 && (m.from() & 7) != (m.to() & 7)) took = -p;
        before.add(board);
        taken.add(took);
        board = board.play(m);
        moves.add(m);
        seen.merge(board.key(), 1, Integer::sum);
        settle();
        if (result == Result.WHITE_WINS || result == Result.BLACK_WINS) san += "#";
        else if (board.inCheck(board.side())) san += "+";
        notation.add(san);
        return true;
    }

    /** Takes back the last move, even out of a finished game; false when there is none. */
    public boolean undo() {
        if (moves.isEmpty()) return false;
        seen.merge(board.key(), -1, Integer::sum);
        int last = moves.size() - 1;
        board = before.remove(last);
        moves.remove(last);
        notation.remove(last);
        taken.remove(last);
        settle();
        return true;
    }

    /** {@code m} in standard algebraic notation, without the check mark; {@code legal} are the moves of {@code b}. */
    static String san(ChessBoard b, Move m, List<Move> legal) {
        int p = b.piece(m.from());
        int type = Math.abs(p);
        if (type == ChessBoard.KING && Math.abs(m.to() - m.from()) == 2) return m.to() > m.from() ? "O-O" : "O-O-O";
        boolean capture = b.piece(m.to()) != 0 || (type == ChessBoard.PAWN && (m.from() & 7) != (m.to() & 7));
        StringBuilder s = new StringBuilder();
        if (type == ChessBoard.PAWN) {
            if (capture) s.append(ChessBoard.name(m.from()).charAt(0));
        } else {
            s.append("NBRQK".charAt(type - ChessBoard.KNIGHT));
            // Another piece of the same kind reaching the same square needs its file, rank, or both.
            boolean clash = false;
            boolean sameFile = false;
            boolean sameRank = false;
            for (Move o : legal) {
                if (o.to() != m.to() || o.from() == m.from() || b.piece(o.from()) != p) continue;
                clash = true;
                sameFile |= (o.from() & 7) == (m.from() & 7);
                sameRank |= (o.from() >> 3) == (m.from() >> 3);
            }
            String from = ChessBoard.name(m.from());
            if (clash) s.append(!sameFile ? from.substring(0, 1) : !sameRank ? from.substring(1) : from);
        }
        if (capture) s.append('x');
        s.append(ChessBoard.name(m.to()));
        if (m.promo() != 0) s.append('=').append("NBRQ".charAt(m.promo() - ChessBoard.KNIGHT));
        return s.toString();
    }

    private void settle() {
        legal = board.legalMoves();
        int times = seen.getOrDefault(board.key(), 0);
        if (legal.isEmpty()) {
            if (!board.inCheck(board.side())) result = Result.STALEMATE;
            else result = board.side() == ChessBoard.WHITE ? Result.BLACK_WINS : Result.WHITE_WINS;
        } else if (board.halfmoves() >= 100) {
            result = Result.FIFTY_MOVES;
        } else if (times >= 3) {
            result = Result.REPETITION;
        } else if (board.insufficientMaterial()) {
            result = Result.MATERIAL;
        } else {
            result = Result.PLAYING;
        }
    }

    /** The legal moves of the piece on {@code from}. */
    public List<Move> movesFrom(int from) {
        List<Move> out = new ArrayList<>();
        for (Move m : legal) {
            if (m.from() == from) out.add(m);
        }
        return out;
    }

    public ChessBoard board() {
        return board;
    }

    public List<Move> legal() {
        return legal;
    }

    public Move lastMove() {
        return moves.isEmpty() ? null : moves.get(moves.size() - 1);
    }

    public int moveCount() {
        return moves.size();
    }

    /** Every move so far in algebraic notation, such as {@code Nf3} or {@code exd5+}. */
    public List<String> notation() {
        return notation;
    }

    /** The pieces taken so far, signed by colour: positive ones are white pieces black took. */
    public List<Integer> taken() {
        return taken;
    }

    public Result result() {
        return result;
    }

    public boolean over() {
        return result != Result.PLAYING;
    }
}
