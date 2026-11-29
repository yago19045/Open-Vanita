package vanita.client.impl.gui.games;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import vanita.client.impl.gui.games.ChessBoard.Move;
import vanita.client.impl.gui.games.ChessLogic.Result;
import vanita.client.impl.gui.games.GameDraw.Box;
import vanita.client.impl.modules.categories.client.IRC;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Chess against the computer, which thinks on its own thread so the menu never stalls; or, while there is one, the
 * online match against another player ({@link ChessOnline}), with a fixed side and no computer or undo.
 */
final class ChessScreen extends GameScreen {

    private static final String WINS = "chess.wins";
    private static final String[] LEVELS = {"Easy", "Normal", "Hard"};
    private static final int[] DEPTHS = {1, 2, 3};
    private static final String[] SIDES = {"White", "Black"};
    private static final float PILL_H = 14;
    /** The computer never answers quicker than this, so its move can be seen. */
    private static final float MIN_THINK = 0.5f;
    /** Seconds a piece takes to slide to its square. */
    private static final float SLIDE = 0.18f;
    private static final int[] PROMOTIONS = {ChessBoard.QUEEN, ChessBoard.ROOK, ChessBoard.BISHOP, ChessBoard.KNIGHT};
    /** What each piece type is worth, for the material count beside the captures. */
    private static final int[] VALUES = {0, 1, 3, 3, 5, 9, 0};
    private static final ExecutorService ENGINE = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "Vanita chess");
        thread.setDaemon(true);
        return thread;
    });

    private final GameScores scores;
    /** The game against the computer. */
    private final ChessLogic local = new ChessLogic();
    private final ChallengePicker picker = new ChallengePicker("chess");
    private final OnlineHud hud = new OnlineHud();
    private final Random random = new Random();
    private int level = 1;
    /** The side the player has, {@link ChessBoard#WHITE} or {@link ChessBoard#BLACK}; the board turns for black. */
    private int player = ChessBoard.WHITE;
    private int selected = -1;
    /** The promotion moves waiting for a piece to be picked. */
    private List<Move> promoting = List.of();
    private CompletableFuture<Move> thinking;
    private float thought;
    private boolean recorded;
    /** Moves already animated, so the opponent's moves (applied off screen) slide in too. */
    private int shownMoves;
    private Box board;
    private float cell;
    /** The last move's piece sliding from one square to the other, done once {@code slide} reaches {@link #SLIDE}. */
    private int slideFrom = -1;
    private int slideTo = -1;
    private int slidePiece;
    private float slide = SLIDE;

    ChessScreen(GameScores scores) {
        this.scores = scores;
    }

    @Override
    String title() {
        return "Chess";
    }

    @Override
    String blurb() {
        return "Outplay the computer";
    }

    @Override
    boolean realtime() {
        return false;
    }

    @Override
    String best(GameScores scores) {
        return "Wins " + scores.best(WINS);
    }

    /** The online match while there is one, else null. */
    private static ChessOnline online() {
        return ChessOnline.current();
    }

    private ChessLogic chess() {
        ChessOnline match = online();
        return match != null ? match.chess() : local;
    }

    /** The player's side: the online match's, else the one picked. */
    private int side() {
        ChessOnline match = online();
        return match != null ? match.mySide() : player;
    }

    /** Whether the game shown is over: on the board, or for an online match also by clock, leave or desync. */
    private boolean over() {
        ChessOnline match = online();
        return match != null ? match.ending() != ChessOnline.Ending.NONE : local.over();
    }

    @Override
    void reset() {
        ChessOnline match = online();
        if (match != null) {
            // a match going on is not started over (opening the card resets); an ended one gives way to the local game
            if (match.ending() == ChessOnline.Ending.NONE) return;
            ChessOnline.clear();
        }
        stopThinking();
        local.reset();
        shownMoves = 0;
        selected = -1;
        promoting = List.of();
        recorded = false;
        slide = SLIDE;
    }

    @Override
    void closed() {
        picker.hide();
        ChessOnline match = online();
        if (match == null) return;
        OnlineHud.close(match);
        shownMoves = local.moveCount();
        selected = -1;
        promoting = List.of();
        slide = SLIDE;
    }

    @Override
    boolean pausable() {
        return online() == null;
    }

    @Override
    String onlineGame() {
        return "chess";
    }

    private void stopThinking() {
        if (thinking != null) thinking.cancel(true);
        thinking = null;
    }

    /** Not the player's move: the computer's, or the online opponent's. */
    private boolean theirTurn() {
        ChessOnline match = online();
        if (match != null) return !match.myTurn();
        return !local.over() && local.board().side() != player;
    }

    private boolean playerWon() {
        return local.result() == (player == ChessBoard.WHITE ? Result.WHITE_WINS : Result.BLACK_WINS);
    }

    private boolean computerWon() {
        return local.result() == (player == ChessBoard.WHITE ? Result.BLACK_WINS : Result.WHITE_WINS);
    }

    /** Plays {@code m}, sliding the piece there with a sound for what it did; online it also goes to the opponent. */
    private void play(Move m) {
        ChessLogic game = chess();
        int piece = game.board().piece(m.from());
        int taken = game.taken().size();
        ChessOnline match = online();
        if (match != null) {
            JsonObject data = match.move(m, System.currentTimeMillis());
            if (data == null) return;
            if (IRC.INSTANCE != null) {
                IRC.INSTANCE.sendGame(data);
                // the board ended it: free the match on the hub
                if (match.ending() != ChessOnline.Ending.NONE) IRC.INSTANCE.finishMatch();
            }
        } else if (!game.play(m)) {
            return;
        }
        shownMoves = game.moveCount();
        slideFrom = m.from();
        slideTo = m.to();
        slidePiece = m.promo() != 0 ? m.promo() * Integer.signum(piece) : piece;
        slide = 0;
        selected = -1;
        boolean capture = game.taken().size() > taken && game.taken().get(taken) != 0;
        if (game.over()) return;
        if (game.board().inCheck(game.board().side())) GameSound.chime();
        else if (capture) GameSound.hit(0.9f);
        else GameSound.place();
    }

    @Override
    void update(float dt) {
        slide = Math.min(SLIDE, slide + dt);
        ChessOnline match = online();
        if (match != null) {
            // the clock runs here too; the result sounds once; the computer never plays in an online match
            OnlineHud.pump();
            hud.sound(match);
            return;
        }
        if (local.over()) {
            if (!recorded) {
                recorded = true;
                if (playerWon()) {
                    scores.increment(WINS);
                    GameSound.win();
                } else if (computerWon()) {
                    GameSound.lose();
                } else {
                    GameSound.chime();
                }
            }
            return;
        }
        // The computer waits for the player's piece to land before it starts.
        if (!theirTurn() || slide < SLIDE) return;
        if (thinking == null) {
            ChessBoard position = local.board();
            int depth = DEPTHS[level];
            thinking = CompletableFuture.supplyAsync(() -> ChessAI.best(position, depth, random), ENGINE);
            thought = 0;
        }
        thought += dt;
        if (!thinking.isDone() || thought < MIN_THINK) return;
        Move move = thinking.isCompletedExceptionally() ? null : thinking.join();
        thinking = null;
        // Should the search ever fail, any legal move keeps the game going.
        if (move == null || !local.legal().contains(move)) move = local.legal().get(random.nextInt(local.legal().size()));
        play(move);
    }

    @Override
    void keyPressed(int key) {
        if ((key == InputConstants.KEY_SPACE || key == InputConstants.KEY_RETURN) && over()) reset();
        if (key == InputConstants.KEY_U && online() == null) undo();
    }

    /** Takes back moves until it is the player's turn again: their last move and the computer's answer to it. */
    private void undo() {
        boolean won = local.over() && playerWon();
        stopThinking();
        if (!local.undo()) return;
        if (local.board().side() != player && local.moveCount() > 0) local.undo();
        // A win already counted stays counted, so taking it back and winning again does not count twice.
        if (!won) recorded = false;
        shownMoves = local.moveCount();
        selected = -1;
        promoting = List.of();
        slide = SLIDE;
        GameSound.click();
    }

    @Override
    void mouseClicked(double x, double y, int button) {
        // the picker's own buttons already took the click (GamesPage runs the drawn buttons first)
        if (picker.open()) return;
        if (board == null) return;
        if (over()) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT && board.contains(x, y)) reset();
            return;
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT) {
            selected = -1;
            promoting = List.of();
            return;
        }
        if (!promoting.isEmpty()) {
            pickPromotion(x, y);
            return;
        }
        if (!board.contains(x, y) || theirTurn()) return;
        ChessLogic game = chess();
        int s = squareAt(x, y);
        for (Move m : game.movesFrom(selected)) {
            if (m.to() != s) continue;
            if (m.promo() != 0) {
                promoting = game.movesFrom(selected).stream().filter(p -> p.to() == s).toList();
                return;
            }
            play(m);
            return;
        }
        selected = game.board().piece(s) * side() > 0 && s != selected ? s : -1;
        if (selected >= 0) GameSound.tick();
    }

    private void pickPromotion(double x, double y) {
        Box[] boxes = promotionBoxes();
        for (int i = 0; i < boxes.length; i++) {
            if (!boxes[i].contains(x, y)) continue;
            int type = PROMOTIONS[i];
            promoting.stream().filter(m -> m.promo() == type).findFirst().ifPresent(this::play);
            break;
        }
        promoting = List.of();
        selected = -1;
    }

    private boolean flipped() {
        return side() == ChessBoard.BLACK;
    }

    private int squareAt(double x, double y) {
        int file = (int) ((x - board.x()) / cell);
        int row = (int) ((y - board.y()) / cell);
        // The player's side is always at the bottom: white sees rank 8 on top, black sees rank 1.
        return flipped() ? row * 8 + 7 - file : (7 - row) * 8 + file;
    }

    private float squareX(int s) {
        return board.x() + (flipped() ? 7 - (s & 7) : s & 7) * cell;
    }

    private float squareY(int s) {
        return board.y() + (flipped() ? s >> 3 : 7 - (s >> 3)) * cell;
    }

    private Box[] promotionBoxes() {
        Box[] boxes = new Box[PROMOTIONS.length];
        float size = cell * 1.1f;
        float x = board.x() + (board.w() - size * boxes.length) / 2;
        float y = board.y() + (board.h() - size) / 2;
        for (int i = 0; i < boxes.length; i++) boxes[i] = new Box(x + i * size, y, size, size);
        return boxes;
    }

    @Override
    String status() {
        ChessOnline match = online();
        if (match != null) {
            String turn = !match.myTurn() ? match.opponent() + "'s move"
                    : match.chess().board().inCheck(match.mySide()) ? "Check! Your move" : "Your move";
            return OnlineHud.status(match, turn + "   Move " + match.chess().board().fullmoves());
        }
        if (local.over()) return local.result().text + "   U: undo";
        String turn = theirTurn() ? "Thinking..." : local.board().inCheck(player) ? "Check! Your move" : "Your move";
        return turn + "   Move " + local.board().fullmoves() + "   U: undo";
    }

    @Override
    void render(GameDraw d, Box area) {
        // a match that starts while the picker is up takes the board
        if (online() != null) picker.hide();
        ChessLogic game = chess();
        // the opponent's moves land off screen: slide in what has not been shown yet
        if (game.moveCount() != shownMoves) {
            Move last = game.lastMove();
            if (last != null && game.moveCount() > shownMoves) {
                slideFrom = last.from();
                slideTo = last.to();
                slidePiece = game.board().piece(last.to());
                slide = 0;
                selected = -1;
                promoting = List.of();
                if (!d.preview()) GameSound.place();
            }
            shownMoves = game.moveCount();
        }

        ChessOnline match = online();
        if (match != null) onlinePills(d, area, match);
        else pills(d, area);

        Box space = new Box(area.x(), area.y() + PILL_H + 6, area.w(), area.h() - PILL_H - 6);
        float panelW = Math.max(70, Math.min(120, space.w() * 0.26f));
        cell = (float) Math.floor(Math.min((space.w() - panelW - 8) / 8, space.h() / 8));
        float total = cell * 8 + 8 + panelW;
        board = new Box(space.x() + (space.w() - total) / 2, space.y() + (space.h() - cell * 8) / 2, cell * 8, cell * 8);
        d.card(board.inset(-2));

        ChessBoard position = game.board();
        Move last = game.lastMove();
        int checked = position.inCheck(position.side()) ? position.king(position.side()) : -1;
        List<Integer> targets = new ArrayList<>();
        for (Move m : game.movesFrom(selected)) targets.add(m.to());
        boolean sliding = slide < SLIDE && slideTo >= 0;

        for (int s = 0; s < 64; s++) {
            float x = squareX(s);
            float y = squareY(s);
            boolean light = ((s & 7) + (s >> 3)) % 2 == 1;
            d.rect(x, y, x + cell, y + cell, d.argb(light ? 0xC9D1DC : 0x5B6B82, 255));
            if (last != null && (s == last.from() || s == last.to())) d.rect(x, y, x + cell, y + cell, d.argb(0xF5D547, 90));
            if (s == selected) d.rect(x, y, x + cell, y + cell, d.argb(d.accent(), 150));
            if (s == checked) {
                float pulse = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 150.0);
                d.rect(x, y, x + cell, y + cell, d.argb(0xE03C3C, (int) (120 + 80 * pulse)));
            }
        }
        coordinates(d);
        for (int s = 0; s < 64; s++) {
            int p = position.piece(s);
            if (p == 0 || (sliding && s == slideTo)) continue;
            piece(d, Math.abs(p), p > 0, squareX(s) + cell / 2, squareY(s) + cell / 2, cell);
        }
        for (int t : targets) {
            float cx = squareX(t) + cell / 2;
            float cy = squareY(t) + cell / 2;
            if (position.piece(t) != 0) d.outline(new Box(squareX(t) + 1, squareY(t) + 1, cell - 2, cell - 2), d.argb(d.accent(), 230));
            else d.circle(cx, cy, cell * 0.14f, d.argb(d.accent(), 200));
        }
        if (sliding) {
            // Eased, so the piece settles into its square.
            float t = slide / SLIDE;
            t = 1 - (1 - t) * (1 - t);
            float x = squareX(slideFrom) + (squareX(slideTo) - squareX(slideFrom)) * t;
            float y = squareY(slideFrom) + (squareY(slideTo) - squareY(slideFrom)) * t;
            piece(d, Math.abs(slidePiece), slidePiece > 0, x + cell / 2, y + cell / 2, cell);
        }
        if (!over() && !theirTurn() && promoting.isEmpty() && !picker.open()) {
            Box hover = null;
            if (board.contains(d.mouseX(), d.mouseY())) {
                int s = squareAt(d.mouseX(), d.mouseY());
                if (position.piece(s) * side() > 0 || targets.contains(s)) hover = new Box(squareX(s), squareY(s), cell, cell);
            }
            if (hover != null) d.outline(hover, d.argb(0xFFFFFF, 140));
        }

        if (!promoting.isEmpty()) {
            d.rect(board.x(), board.y(), board.right(), board.bottom(), d.argb(0x000000, 140));
            Box[] boxes = promotionBoxes();
            for (int i = 0; i < boxes.length; i++) {
                Box b = boxes[i];
                d.round(b.x() + 1, b.y() + 1, b.right() - 1, b.bottom() - 1, 4, d.argb(d.hover(b) ? d.accent() : 0x2A2F3A, 240));
                piece(d, PROMOTIONS[i], side() == ChessBoard.WHITE, b.x() + b.w() / 2, b.y() + b.h() / 2, b.w());
            }
            d.centered("Promote to", board.x() + board.w() / 2, boxes[0].y() - d.fontH() - 3, d.text());
        }

        panel(d, new Box(board.right() + 8, board.y(), panelW, board.h()));

        if (match != null) {
            OnlineHud.banner(d, board, match);
        } else if (local.over()) {
            Result result = local.result();
            String title = playerWon() ? "You win!" : computerWon() ? "The computer wins" : "Draw";
            d.banner(board, title, result.text + " - click or Space");
        }

        if (picker.open() && !d.preview()) picker.render(d, board);
    }

    /**
     * The level and side pills; changing either starts a new game, so no game is won on an easier setting halfway.
     * Then the button that challenges an online player.
     */
    private void pills(GameDraw d, Box area) {
        float gap = 4;
        float split = 10;
        int count = LEVELS.length + SIDES.length + 1;
        // three groups: gaps inside them, a split between them
        float pillW = Math.min(54, (area.w() - split * 2 - gap * (count - 3)) / count);
        float width = count * pillW + gap * (count - 3) + split * 2;
        float x = area.x() + (area.w() - width) / 2;
        for (int i = 0; i < LEVELS.length; i++) {
            int pick = i;
            d.button(new Box(x, area.y(), pillW, PILL_H), LEVELS[i], level == i, () -> {
                if (level == pick) return;
                level = pick;
                reset();
            });
            x += pillW + gap;
        }
        x += split - gap;
        for (int i = 0; i < SIDES.length; i++) {
            int side = i == 0 ? ChessBoard.WHITE : ChessBoard.BLACK;
            d.button(new Box(x, area.y(), pillW, PILL_H), SIDES[i], player == side, () -> {
                if (player == side) return;
                player = side;
                reset();
            });
            x += pillW + gap;
        }
        x += split - gap;
        d.button(new Box(x, area.y(), pillW, PILL_H), "Challenge", picker.open(), () -> {
            if (picker.open()) picker.hide();
            else picker.show();
            GameSound.click();
        });
    }

    /** Online, instead of level and side: who is played, both clocks (the running one lit) and Resign. */
    private void onlinePills(GameDraw d, Box area, ChessOnline match) {
        long now = System.currentTimeMillis();
        float textY = area.y() + (PILL_H - d.fontH()) / 2 + 1;
        d.write("vs " + match.opponent(), area.x(), textY, d.text());
        ChessClock clock = match.clock();
        if (clock != null) {
            String theirs = match.opponent() + " " + time(clock.left(-match.mySide(), now));
            String gap = "    ";
            String mine = "You " + time(clock.left(match.mySide(), now));
            boolean going = match.ending() == ChessOnline.Ending.NONE;
            float x = area.x() + area.w() / 2 - d.width(theirs + gap + mine) / 2f;
            int lit = d.argb(d.accent(), 255);
            d.write(theirs, x, textY, going && !match.myTurn() ? lit : d.text());
            d.write(mine, x + d.width(theirs + gap), textY, going && match.myTurn() ? lit : d.text());
        }
        if (match.ending() == ChessOnline.Ending.NONE) {
            d.button(new Box(area.right() - 54, area.y(), 54, PILL_H), "Resign", false, () -> {
                if (IRC.INSTANCE != null) IRC.INSTANCE.leaveMatch();
            });
        }
    }

    /** {@code m:ss}, rounded up so 0:00 shows only once the time is out. */
    private static String time(long ms) {
        long s = (Math.max(0, ms) + 999) / 1000;
        return s / 60 + ":" + String.format("%02d", s % 60);
    }

    /** File letters along the bottom row and rank numbers down the left, in the corner of each square. */
    private void coordinates(GameDraw d) {
        if (cell < d.fontH() * 1.6f) return;
        for (int i = 0; i < 8; i++) {
            int file = flipped() ? 7 - i : i;
            int rank = flipped() ? i : 7 - i;
            int bottom = (flipped() ? 7 : 0) * 8 + file;
            int left = rank * 8 + (flipped() ? 7 : 0);
            boolean bottomLight = ((bottom & 7) + (bottom >> 3)) % 2 == 1;
            boolean leftLight = ((left & 7) + (left >> 3)) % 2 == 1;
            d.write(String.valueOf((char) ('a' + file)), squareX(bottom) + cell - d.width("a") - 1, squareY(bottom) + cell - d.fontH(),
                    d.argb(bottomLight ? 0x5B6B82 : 0xC9D1DC, 220));
            d.write(String.valueOf(rank + 1), squareX(left) + 1, squareY(left) + 1, d.argb(leftLight ? 0x5B6B82 : 0xC9D1DC, 220));
        }
    }

    /** The side panel: what each side has taken, and the moves so far, two to a line. */
    private void panel(GameDraw d, Box panel) {
        d.card(panel);
        float pad = 4;
        float size = Math.min(cell * 0.6f, (panel.w() - pad * 2) / 8);
        // Pieces the computer took from the player along the top, the player's captures along the bottom.
        List<Integer> lost = new ArrayList<>();
        List<Integer> won = new ArrayList<>();
        int balance = 0;
        for (int p : chess().taken()) {
            if (p == 0) continue;
            if (p * side() > 0) {
                lost.add(Math.abs(p));
                balance -= VALUES[Math.abs(p)];
            } else {
                won.add(Math.abs(p));
                balance += VALUES[Math.abs(p)];
            }
        }
        lost.sort(null);
        won.sort(null);
        float top = captures(d, lost, side() == ChessBoard.WHITE, panel.x() + pad, panel.y() + pad, size, panel.w() - pad * 2);
        if (balance < 0) d.write("+" + -balance, panel.right() - pad - d.width("+" + -balance), panel.y() + pad, d.muted());
        float bottomRows = (float) Math.max(1, Math.ceil(won.size() / 8.0));
        float bottomY = panel.bottom() - pad - bottomRows * size;
        captures(d, won, side() != ChessBoard.WHITE, panel.x() + pad, bottomY, size, panel.w() - pad * 2);
        if (balance > 0) d.write("+" + balance, panel.right() - pad - d.width("+" + balance), bottomY - d.fontH() - 1, d.text());

        float y = top + 4;
        d.rect(panel.x() + pad, y, panel.right() - pad, y + 1, d.argb(0xFFFFFF, 30));
        y += 4;
        d.write("Moves", panel.x() + pad, y, d.muted());
        y += d.fontH() + 3;
        List<String> moves = chess().notation();
        int lines = (moves.size() + 1) / 2;
        float rowH = d.fontH() + 2;
        int fit = Math.max(0, (int) ((bottomY - d.fontH() - 6 - y) / rowH));
        float column = (panel.w() - pad * 2) * 0.42f;
        for (int line = Math.max(0, lines - fit); line < lines; line++) {
            d.write((line + 1) + ".", panel.x() + pad, y, d.muted());
            for (int half = 0; half < 2; half++) {
                int i = line * 2 + half;
                if (i >= moves.size()) break;
                boolean latest = i == moves.size() - 1;
                d.write(moves.get(i), panel.x() + pad + d.width("00. ") + half * column, y, latest ? d.argb(d.accent(), 255) : d.text());
            }
            y += rowH;
        }
    }

    /** A row (wrapping after eight) of small pieces; returns where it ends. */
    private static float captures(GameDraw d, List<Integer> types, boolean white, float x, float y, float size, float width) {
        int perRow = Math.max(1, (int) (width / size));
        for (int i = 0; i < types.size(); i++) {
            float px = x + (i % perRow) * size + size / 2;
            float py = y + (i / perRow) * size + size / 2;
            piece(d, types.get(i), white, px, py, size * 1.2f);
        }
        return y + Math.max(1, (int) Math.ceil(types.size() / (double) perRow)) * size;
    }

    /**
     * A piece drawn from simple shapes: first a little larger in the outline colour, then in its own, so both sides
     * stand out on either square.
     */
    private static void piece(GameDraw d, int type, boolean white, float cx, float cy, float size) {
        int fill = d.argb(white ? 0xF4F1E8 : 0x24262E, 255);
        int edge = d.argb(white ? 0x1A1C22 : 0xE6E6E6, 255);
        float grow = size * 0.045f;
        shape(d, type, cx, cy, size, grow, edge);
        shape(d, type, cx, cy, size, 0, fill);
    }

    private static void shape(GameDraw d, int type, float cx, float cy, float u, float g, int c) {
        // Every piece stands on the same base.
        box(d, cx, cy, u, -0.30f, 0.20f, 0.30f, 0.34f, g, c);
        switch (type) {
            case ChessBoard.PAWN -> {
                box(d, cx, cy, u, -0.16f, 0.10f, 0.16f, 0.22f, g, c);
                box(d, cx, cy, u, -0.09f, -0.04f, 0.09f, 0.12f, g, c);
                d.circle(cx, cy - 0.12f * u, 0.12f * u + g, c);
            }
            case ChessBoard.ROOK -> {
                box(d, cx, cy, u, -0.17f, -0.14f, 0.17f, 0.22f, g, c);
                box(d, cx, cy, u, -0.24f, -0.22f, 0.24f, -0.10f, g, c);
                for (float x = -0.24f; x < 0.2f; x += 0.18f) box(d, cx, cy, u, x, -0.34f, x + 0.12f, -0.20f, g, c);
            }
            case ChessBoard.KNIGHT -> {
                box(d, cx, cy, u, -0.17f, 0.02f, 0.17f, 0.22f, g, c);
                d.line(cx, cy + 0.08f * u, cx + 0.04f * u, cy - 0.24f * u, 0.24f * u + g * 2, c);
                d.line(cx + 0.02f * u, cy - 0.22f * u, cx - 0.26f * u, cy - 0.08f * u, 0.15f * u + g * 2, c);
                d.circle(cx + 0.08f * u, cy - 0.33f * u, 0.06f * u + g, c);
            }
            case ChessBoard.BISHOP -> {
                box(d, cx, cy, u, -0.15f, 0.08f, 0.15f, 0.22f, g, c);
                box(d, cx, cy, u, -0.08f, -0.04f, 0.08f, 0.10f, g, c);
                d.circle(cx, cy - 0.13f * u, 0.14f * u + g, c);
                d.circle(cx, cy - 0.31f * u, 0.05f * u + g, c);
            }
            case ChessBoard.QUEEN -> {
                box(d, cx, cy, u, -0.18f, 0.04f, 0.18f, 0.22f, g, c);
                box(d, cx, cy, u, -0.11f, -0.14f, 0.11f, 0.06f, g, c);
                box(d, cx, cy, u, -0.22f, -0.22f, 0.22f, -0.12f, g, c);
                for (int i = -2; i <= 2; i++) d.circle(cx + i * 0.11f * u, cy - 0.27f * u, 0.05f * u + g, c);
            }
            default -> {
                box(d, cx, cy, u, -0.18f, 0.04f, 0.18f, 0.22f, g, c);
                box(d, cx, cy, u, -0.11f, -0.14f, 0.11f, 0.06f, g, c);
                box(d, cx, cy, u, -0.20f, -0.22f, 0.20f, -0.12f, g, c);
                box(d, cx, cy, u, -0.035f, -0.42f, 0.035f, -0.20f, g, c);
                box(d, cx, cy, u, -0.11f, -0.35f, 0.11f, -0.28f, g, c);
            }
        }
    }

    /** A rectangle in piece units (the square is 1 wide, centred), grown by {@code g} pixels on every side. */
    private static void box(GameDraw d, float cx, float cy, float u, float x1, float y1, float x2, float y2, float g, int c) {
        d.rect(cx + x1 * u - g, cy + y1 * u - g, cx + x2 * u + g, cy + y2 * u + g, c);
    }
}
