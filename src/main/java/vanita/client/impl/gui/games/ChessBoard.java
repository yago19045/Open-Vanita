package vanita.client.impl.gui.games;

import java.util.ArrayList;
import java.util.List;

/**
 * One chess position, never changed once made: {@link #play} returns the next one. Squares run 0-63 from a1 to h8
 * (file = {@code s & 7}, rank = {@code s >> 3}); pieces are {@link #PAWN}..{@link #KING}, positive for white and
 * negative for black.
 */
public final class ChessBoard {

    public static final int PAWN = 1;
    public static final int KNIGHT = 2;
    public static final int BISHOP = 3;
    public static final int ROOK = 4;
    public static final int QUEEN = 5;
    public static final int KING = 6;
    public static final int WHITE = 1;
    public static final int BLACK = -1;
    public static final String START = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

    static final int WHITE_SHORT = 1;
    static final int WHITE_LONG = 2;
    static final int BLACK_SHORT = 4;
    static final int BLACK_LONG = 8;

    private static final int[][] KNIGHT_STEPS = {{1, 2}, {2, 1}, {2, -1}, {1, -2}, {-1, -2}, {-2, -1}, {-2, 1}, {-1, 2}};
    private static final int[][] KING_STEPS = {{1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};
    private static final int[][] STRAIGHT = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int[][] DIAGONAL = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
    private static final int[] PROMOTIONS = {QUEEN, ROOK, BISHOP, KNIGHT};

    /** {@code promo} is the piece type a pawn becomes, or 0. */
    public record Move(int from, int to, int promo) {

        public Move(int from, int to) {
            this(from, to, 0);
        }

        @Override
        public String toString() {
            String s = name(from) + name(to);
            return promo == 0 ? s : s + "nbrq".charAt(promo - KNIGHT);
        }
    }

    private final int[] squares = new int[64];
    private int side = WHITE;
    private int castling;
    private int enPassant = -1;
    private int halfmoves;
    private int fullmoves = 1;

    private ChessBoard() {
    }

    public static ChessBoard start() {
        return fen(START);
    }

    /** Reads a position in Forsyth-Edwards notation. */
    public static ChessBoard fen(String fen) {
        String[] parts = fen.trim().split("\\s+");
        ChessBoard b = new ChessBoard();
        int rank = 7;
        int file = 0;
        for (char c : parts[0].toCharArray()) {
            if (c == '/') {
                rank--;
                file = 0;
            } else if (Character.isDigit(c)) {
                file += c - '0';
            } else {
                int type = "pnbrqk".indexOf(Character.toLowerCase(c)) + 1;
                b.squares[rank * 8 + file++] = Character.isUpperCase(c) ? type : -type;
            }
        }
        b.side = parts.length > 1 && parts[1].equals("b") ? BLACK : WHITE;
        if (parts.length > 2) {
            for (char c : parts[2].toCharArray()) {
                b.castling |= switch (c) {
                    case 'K' -> WHITE_SHORT;
                    case 'Q' -> WHITE_LONG;
                    case 'k' -> BLACK_SHORT;
                    case 'q' -> BLACK_LONG;
                    default -> 0;
                };
            }
        }
        if (parts.length > 3 && !parts[3].equals("-")) b.enPassant = square(parts[3]);
        if (parts.length > 4) b.halfmoves = Integer.parseInt(parts[4]);
        if (parts.length > 5) b.fullmoves = Integer.parseInt(parts[5]);
        return b;
    }

    public static String name(int s) {
        return "" + (char) ('a' + (s & 7)) + (char) ('1' + (s >> 3));
    }

    public static int square(String name) {
        return (name.charAt(1) - '1') * 8 + name.charAt(0) - 'a';
    }

    private static int at(int file, int rank) {
        return file < 0 || file > 7 || rank < 0 || rank > 7 ? -1 : rank * 8 + file;
    }

    public int piece(int s) {
        return squares[s];
    }

    public int side() {
        return side;
    }

    public int halfmoves() {
        return halfmoves;
    }

    public int fullmoves() {
        return fullmoves;
    }

    /** Every legal move for the side to move. */
    public List<Move> legalMoves() {
        List<Move> legal = new ArrayList<>();
        for (Move m : pseudoMoves(false)) {
            if (!play(m).inCheck(side)) legal.add(m);
        }
        return legal;
    }

    /**
     * Moves that follow the pieces' rules but may leave the own king in check; {@code capturesOnly} keeps captures
     * and promotions, for the engine's quiet search.
     */
    List<Move> pseudoMoves(boolean capturesOnly) {
        List<Move> moves = new ArrayList<>(48);
        for (int s = 0; s < 64; s++) {
            int p = squares[s];
            if (p == 0 || Integer.signum(p) != side) continue;
            int file = s & 7;
            int rank = s >> 3;
            switch (Math.abs(p)) {
                case PAWN -> pawnMoves(s, file, rank, capturesOnly, moves);
                case KNIGHT -> steps(s, file, rank, KNIGHT_STEPS, capturesOnly, moves);
                case BISHOP -> slides(s, file, rank, DIAGONAL, capturesOnly, moves);
                case ROOK -> slides(s, file, rank, STRAIGHT, capturesOnly, moves);
                case QUEEN -> {
                    slides(s, file, rank, STRAIGHT, capturesOnly, moves);
                    slides(s, file, rank, DIAGONAL, capturesOnly, moves);
                }
                default -> {
                    steps(s, file, rank, KING_STEPS, capturesOnly, moves);
                    if (!capturesOnly) castles(s, moves);
                }
            }
        }
        return moves;
    }

    private void pawnMoves(int s, int file, int rank, boolean capturesOnly, List<Move> moves) {
        int dir = side == WHITE ? 1 : -1;
        int one = at(file, rank + dir);
        if (one < 0) return;
        boolean promoting = rank + dir == (side == WHITE ? 7 : 0);
        if (squares[one] == 0 && (!capturesOnly || promoting)) {
            pawnTo(s, one, promoting, moves);
            int home = side == WHITE ? 1 : 6;
            int two = at(file, rank + 2 * dir);
            if (rank == home && !capturesOnly && squares[two] == 0) moves.add(new Move(s, two));
        }
        for (int df = -1; df <= 1; df += 2) {
            int t = at(file + df, rank + dir);
            if (t < 0) continue;
            if (squares[t] * side < 0 || t == enPassant) pawnTo(s, t, promoting, moves);
        }
    }

    private static void pawnTo(int from, int to, boolean promoting, List<Move> moves) {
        if (!promoting) {
            moves.add(new Move(from, to));
            return;
        }
        for (int promo : PROMOTIONS) moves.add(new Move(from, to, promo));
    }

    private void steps(int s, int file, int rank, int[][] steps, boolean capturesOnly, List<Move> moves) {
        for (int[] step : steps) {
            int t = at(file + step[0], rank + step[1]);
            if (t < 0 || squares[t] * side > 0) continue;
            if (!capturesOnly || squares[t] != 0) moves.add(new Move(s, t));
        }
    }

    private void slides(int s, int file, int rank, int[][] dirs, boolean capturesOnly, List<Move> moves) {
        for (int[] dir : dirs) {
            for (int f = file + dir[0], r = rank + dir[1]; ; f += dir[0], r += dir[1]) {
                int t = at(f, r);
                if (t < 0 || squares[t] * side > 0) break;
                if (squares[t] != 0) {
                    moves.add(new Move(s, t));
                    break;
                }
                if (!capturesOnly) moves.add(new Move(s, t));
            }
        }
    }

    private void castles(int king, List<Move> moves) {
        int base = side == WHITE ? 0 : 56;
        if (king != base + 4 || inCheck(side)) return;
        int shortRight = side == WHITE ? WHITE_SHORT : BLACK_SHORT;
        int longRight = side == WHITE ? WHITE_LONG : BLACK_LONG;
        if ((castling & shortRight) != 0 && squares[base + 5] == 0 && squares[base + 6] == 0
                && !attacked(base + 5, -side) && !attacked(base + 6, -side)) {
            moves.add(new Move(king, base + 6));
        }
        if ((castling & longRight) != 0 && squares[base + 3] == 0 && squares[base + 2] == 0 && squares[base + 1] == 0
                && !attacked(base + 3, -side) && !attacked(base + 2, -side)) {
            moves.add(new Move(king, base + 2));
        }
    }

    /** The position after {@code m}, which must come from {@link #pseudoMoves} or {@link #legalMoves}. */
    public ChessBoard play(Move m) {
        ChessBoard next = new ChessBoard();
        System.arraycopy(squares, 0, next.squares, 0, 64);
        int p = squares[m.from()];
        int type = Math.abs(p);
        boolean capture = squares[m.to()] != 0;
        next.squares[m.from()] = 0;
        next.squares[m.to()] = m.promo() != 0 ? m.promo() * side : p;
        if (type == PAWN && m.to() == enPassant) {
            // The pawn taken en passant sits beside the one that took it.
            next.squares[m.to() - 8 * side] = 0;
            capture = true;
        }
        if (type == KING && Math.abs(m.to() - m.from()) == 2) {
            boolean kingSide = m.to() > m.from();
            int rookFrom = kingSide ? m.from() + 3 : m.from() - 4;
            int rookTo = kingSide ? m.from() + 1 : m.from() - 1;
            next.squares[rookTo] = next.squares[rookFrom];
            next.squares[rookFrom] = 0;
        }
        next.castling = castling & ~(lostRights(m.from()) | lostRights(m.to()));
        next.enPassant = type == PAWN && Math.abs(m.to() - m.from()) == 16 ? (m.from() + m.to()) / 2 : -1;
        next.halfmoves = type == PAWN || capture ? 0 : halfmoves + 1;
        next.fullmoves = side == BLACK ? fullmoves + 1 : fullmoves;
        next.side = -side;
        return next;
    }

    /** Castling rights lost when a piece leaves or lands on {@code s}. */
    private static int lostRights(int s) {
        return switch (s) {
            case 4 -> WHITE_SHORT | WHITE_LONG;
            case 0 -> WHITE_LONG;
            case 7 -> WHITE_SHORT;
            case 60 -> BLACK_SHORT | BLACK_LONG;
            case 56 -> BLACK_LONG;
            case 63 -> BLACK_SHORT;
            default -> 0;
        };
    }

    public boolean inCheck(int color) {
        int king = king(color);
        return king >= 0 && attacked(king, -color);
    }

    /** Where the {@code color} king stands, or -1. */
    public int king(int color) {
        for (int s = 0; s < 64; s++) {
            if (squares[s] == KING * color) return s;
        }
        return -1;
    }

    /** Whether any {@code by} piece attacks {@code s}. */
    public boolean attacked(int s, int by) {
        int file = s & 7;
        int rank = s >> 3;
        // A pawn attacks from one rank behind, as seen from its own side.
        for (int df = -1; df <= 1; df += 2) {
            int t = at(file + df, rank - by);
            if (t >= 0 && squares[t] == PAWN * by) return true;
        }
        for (int[] step : KNIGHT_STEPS) {
            int t = at(file + step[0], rank + step[1]);
            if (t >= 0 && squares[t] == KNIGHT * by) return true;
        }
        for (int[] step : KING_STEPS) {
            int t = at(file + step[0], rank + step[1]);
            if (t >= 0 && squares[t] == KING * by) return true;
        }
        return ray(file, rank, STRAIGHT, ROOK * by, by) || ray(file, rank, DIAGONAL, BISHOP * by, by);
    }

    /** Whether a {@code slider} or a queen of {@code by} sees the square along one of {@code dirs}. */
    private boolean ray(int file, int rank, int[][] dirs, int slider, int by) {
        for (int[] dir : dirs) {
            for (int f = file + dir[0], r = rank + dir[1]; ; f += dir[0], r += dir[1]) {
                int t = at(f, r);
                if (t < 0) break;
                int p = squares[t];
                if (p == 0) continue;
                if (p == slider || p == QUEEN * by) return true;
                break;
            }
        }
        return false;
    }

    /** Neither side can ever mate: kings with at most one minor piece, or bishops all on one colour. */
    public boolean insufficientMaterial() {
        int minors = 0;
        int bishopColors = 0;
        boolean knight = false;
        for (int s = 0; s < 64; s++) {
            int type = Math.abs(squares[s]);
            if (type == PAWN || type == ROOK || type == QUEEN) return false;
            if (type == KNIGHT) {
                minors++;
                knight = true;
            } else if (type == BISHOP) {
                minors++;
                bishopColors |= 1 << (((s & 7) + (s >> 3)) & 1);
            }
        }
        return minors <= 1 || !knight && bishopColors != 3;
    }

    /**
     * What makes two positions the same for repetition: pieces, side, castling rights and an en passant square
     * only when a pawn could really take there.
     */
    public String key() {
        StringBuilder key = new StringBuilder(72);
        for (int p : squares) key.append((char) ('g' + p));
        key.append(side == WHITE ? 'w' : 'b').append((char) ('A' + castling));
        if (enPassant >= 0) {
            int file = enPassant & 7;
            int pawnRank = (enPassant >> 3) - side;
            for (int df = -1; df <= 1; df += 2) {
                int t = at(file + df, pawnRank);
                if (t >= 0 && squares[t] == PAWN * side) {
                    key.append(name(enPassant));
                    break;
                }
            }
        }
        return key.toString();
    }
}
