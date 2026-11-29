package vanita.client.impl.gui.games;

import vanita.client.impl.gui.games.GameDraw.Box;

import java.util.ArrayList;
import java.util.List;

/**
 * Texas Hold'em Poker screen with lobby / room creation and multiplayer support.
 */
final class PokerScreen extends GameScreen {

    private final GameScores scores;
    private final PokerLogic logic = new PokerLogic();
    private final RoomPicker roomPicker;

    PokerScreen(GameScores scores) {
        this.scores = scores;
        this.roomPicker = new RoomPicker("poker", room -> {
            List<PokerLogic.PlayerState> list = new ArrayList<>();
            for (GameRoom.RoomPlayer rp : room.players()) {
                list.add(new PokerLogic.PlayerState(rp.name(), rp.bot()));
            }
            logic.resetGame(list);
        });
    }

    @Override String title() { return "Texas Hold'em Poker"; }
    @Override String blurb() { return "Aposte, blefe e vença a mesa"; }
    @Override String status() { return "Pote: " + logic.pot() + " fichas"; }
    @Override String best(GameScores scores) { return "Fichas: " + scores.best("poker.chips"); }
    @Override void reset() { logic.startNewHand(); }
    @Override void update(float dt) {}
    @Override boolean realtime() { return false; }
    @Override boolean pausable() { return false; }

    @Override
    void render(GameDraw d, Box area) {
        // Felt table background
        d.round(area.x(), area.y(), area.right(), area.bottom(), 12, d.argb(0x0e3a1f, 255));
        d.outline(area, d.argb(d.accent(), 160));

        // Top bar buttons
        float topY = area.y() + 6;
        d.button(new Box(area.x() + 8, topY, 80, 14), "Criar Sala", false, () -> {
            roomPicker.show();
            GameSound.click();
        });

        d.button(new Box(area.x() + 92, topY, 80, 14), "Nova Mão", false, () -> {
            logic.startNewHand();
            GameSound.tick();
        });

        // Center: Community Cards & Pot
        float centerX = area.x() + area.w() / 2;
        float centerY = area.y() + area.h() * 0.42f;

        d.centered("POTE: " + logic.pot() + " FICHAS  (" + logic.phase() + ")", centerX, centerY - 28, d.argb(0xf1c40f, 255));

        // Draw community cards
        float cardW = 22;
        float cardH = 32;
        float commTotalW = 5 * (cardW + 4);
        float commStartX = centerX - commTotalW / 2;

        for (int i = 0; i < 5; i++) {
            Box cb = new Box(commStartX + i * (cardW + 4), centerY - cardH / 2, cardW, cardH);
            if (i < logic.community().size()) {
                drawCard(d, cb, logic.community().get(i));
            } else {
                d.round(cb.x(), cb.y(), cb.right(), cb.bottom(), 3, d.argb(0x1b4d2e, 220));
                d.outline(cb, d.argb(0x27ae60, 120));
            }
        }

        // Other Players (Bots/Opponents)
        float oppY = topY + 22;
        float oppW = 75;
        float oppH = 38;
        int drawn = 0;
        for (int i = 0; i < logic.players().size(); i++) {
            PokerLogic.PlayerState p = logic.players().get(i);
            if (i == 0) continue; // Player 0 is self at bottom
            Box opBox = new Box(area.x() + 10 + drawn * (oppW + 8), oppY, oppW, oppH);
            drawPlayerBadge(d, opBox, p, i == logic.activePlayerIndex());
            drawn++;
        }

        // Bottom: Self Hand & Actions
        if (!logic.players().isEmpty()) {
            PokerLogic.PlayerState self = logic.players().get(0);
            float selfY = area.bottom() - 56;
            Box selfBox = new Box(area.x() + 10, selfY, 110, 48);
            drawPlayerBadge(d, selfBox, self, logic.activePlayerIndex() == 0);

            // Self hole cards
            float selfCardX = selfBox.right() + 8;
            for (int i = 0; i < self.hand.size(); i++) {
                Box sc = new Box(selfCardX + i * (cardW + 4), selfY + 6, cardW, cardH);
                drawCard(d, sc, self.hand.get(i));
            }

            // Action buttons (Fold, Check, Call, Raise)
            if (logic.phase() != PokerLogic.Phase.SHOWDOWN && logic.activePlayerIndex() == 0 && !self.folded) {
                float btnX = selfCardX + 2 * (cardW + 4) + 12;
                float btnW = 55;
                float btnH = 16;
                d.button(new Box(btnX, selfY + 6, btnW, btnH), "Fold", false, () -> {
                    logic.playerAction("fold");
                    GameSound.tick();
                });

                boolean canCheck = self.currentBet == logic.currentHighestBet();
                d.button(new Box(btnX + btnW + 4, selfY + 6, btnW, btnH), canCheck ? "Check" : "Call", true, () -> {
                    logic.playerAction(canCheck ? "check" : "call");
                    GameSound.click();
                });

                d.button(new Box(btnX + (btnW + 4) * 2, selfY + 6, btnW, btnH), "Raise +40", false, () -> {
                    logic.playerAction("raise");
                    GameSound.click();
                });
            }
        }

        // Showdown Winner message
        if (!logic.winnerMsg().isEmpty()) {
            d.banner(area, logic.winnerMsg(), "Clique em 'Nova Mão' para jogar novamente");
        }

        // Modal room picker
        roomPicker.render(d, area);
    }

    private void drawCard(GameDraw d, Box b, PokerLogic.Card c) {
        d.round(b.x(), b.y(), b.right(), b.bottom(), 3, d.argb(0xffffff, 255));
        d.outline(b, d.argb(0x000000, 60));
        int color = c.isRed() ? d.argb(0xd63031, 255) : d.argb(0x2d3436, 255);
        d.write(c.rankStr(), b.x() + 3, b.y() + 2, color);
        d.centered(c.suitStr(), b.x() + b.w() / 2, b.y() + b.h() / 2, color);
    }

    private void drawPlayerBadge(GameDraw d, Box b, PokerLogic.PlayerState p, boolean active) {
        d.round(b.x(), b.y(), b.right(), b.bottom(), 4, active ? d.argb(d.accent(), 180) : d.argb(0x000000, 140));
        d.outline(b, active ? d.argb(0xffffff, 240) : d.argb(d.accent(), 100));
        d.write(p.name + (p.folded ? " (Fold)" : ""), b.x() + 4, b.y() + 4, d.text());
        d.write("$" + p.chips, b.x() + 4, b.y() + 16, d.argb(0xf1c40f, 255));
        if (p.currentBet > 0) d.write("Aposta: " + p.currentBet, b.x() + 4, b.y() + 26, d.muted());
    }

    @Override void keyPressed(int key) { roomPicker.keyPressed(key); }
    @Override void charTyped(char c) { roomPicker.charTyped(c); }
}
