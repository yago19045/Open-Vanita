package vanita.client.impl.gui.games;

import vanita.client.impl.gui.games.GameDraw.Box;

import java.util.ArrayList;
import java.util.List;

/**
 * Truco Paulista screen with vira, manilhas, truco shouts, and multiplayer rooms.
 */
final class TrucoScreen extends GameScreen {

    private final GameScores scores;
    private final TrucoLogic logic = new TrucoLogic();
    private final RoomPicker roomPicker;

    TrucoScreen(GameScores scores) {
        this.scores = scores;
        this.roomPicker = new RoomPicker("truco", room -> {
            List<TrucoLogic.TrucoPlayer> list = new ArrayList<>();
            for (int i = 0; i < room.players().size(); i++) {
                GameRoom.RoomPlayer rp = room.players().get(i);
                list.add(new TrucoLogic.TrucoPlayer(rp.name(), rp.bot(), i % 2));
            }
            logic.resetGame(list);
        });
    }

    @Override String title() { return "Truco Paulista"; }
    @Override String blurb() { return "Zap, Copas, Espadilha, Picafumo! Chame Truco e vença!"; }
    @Override String status() { return "Placar: Nós " + logic.team0Score() + " x " + logic.team1Score() + " Eles (Vale " + logic.handValue() + ")"; }
    @Override String best(GameScores scores) { return "Vitórias: " + scores.best("truco.wins"); }
    @Override void reset() { logic.startNewHand(); }
    @Override void update(float dt) {}
    @Override boolean realtime() { return false; }
    @Override boolean pausable() { return false; }

    @Override
    void render(GameDraw d, Box area) {
        d.round(area.x(), area.y(), area.right(), area.bottom(), 12, d.argb(0x130f40, 255));
        d.outline(area, d.argb(d.accent(), 160));

        // Top bar
        float topY = area.y() + 6;
        d.button(new Box(area.x() + 8, topY, 80, 14), "Criar Sala", false, () -> {
            roomPicker.show();
            GameSound.click();
        });

        d.button(new Box(area.x() + 92, topY, 80, 14), "Nova Queda", false, () -> {
            logic.startNewHand();
            GameSound.tick();
        });

        // Center Table: Vira + Current Trick cards
        float centerX = area.x() + area.w() / 2;
        float centerY = area.y() + area.h() * 0.42f;

        float cardW = 24;
        float cardH = 34;

        // Vira card
        if (logic.vira() != null) {
            Box vb = new Box(centerX - 60, centerY - cardH / 2, cardW, cardH);
            drawCard(d, vb, logic.vira());
            d.centered("VIRA", vb.x() + vb.w() / 2, vb.bottom() + 3, d.muted());
        }

        // Played trick cards in center
        for (int i = 0; i < logic.currentTrick().size(); i++) {
            TrucoLogic.PlayedCard pc = logic.currentTrick().get(i);
            Box pb = new Box(centerX - 10 + i * (cardW + 6), centerY - cardH / 2, cardW, cardH);
            drawCard(d, pb, pc.card());
            d.centered(pc.player().name, pb.x() + pb.w() / 2, pb.bottom() + 3, d.text());
        }

        // Shouts
        if (!logic.trucoShout().isEmpty()) {
            d.centered(logic.trucoShout(), centerX, centerY - 28, d.argb(0xff7675, 255));
        }

        // Opponents at top
        float oppY = topY + 22;
        int drawn = 0;
        for (int i = 0; i < logic.players().size(); i++) {
            if (i == 0) continue;
            TrucoLogic.TrucoPlayer p = logic.players().get(i);
            Box ob = new Box(area.x() + 10 + drawn * 85, oppY, 80, 24);
            d.round(ob.x(), ob.y(), ob.right(), ob.bottom(), 3, i == logic.currentTurn() ? d.argb(d.accent(), 200) : d.argb(0x000000, 140));
            d.write(p.name, ob.x() + 4, ob.y() + 3, d.text());
            d.write(p.hand.size() + " cartas", ob.x() + 4, ob.y() + 13, d.muted());
            drawn++;
        }

        // Bottom: Self hand & Truco shouting buttons
        if (!logic.players().isEmpty()) {
            TrucoLogic.TrucoPlayer self = logic.players().get(0);
            float selfY = area.bottom() - 48;
            float handTotalW = self.hand.size() * (cardW + 8);
            float startHandX = centerX - handTotalW / 2 - 30;

            for (int i = 0; i < self.hand.size(); i++) {
                int pick = i;
                Box cb = new Box(startHandX + i * (cardW + 8), selfY, cardW, cardH);
                drawCard(d, cb, self.hand.get(i));
                d.hit(cb, () -> {
                    if (logic.currentTurn() == 0) {
                        logic.playCard(pick);
                        GameSound.click();
                    }
                });
            }

            // Truco action button
            String nextVal = logic.handValue() == 1 ? "TRUCO!" : (logic.handValue() == 3 ? "SEIS!" : (logic.handValue() == 6 ? "NOVE!" : "DOZE!"));
            d.button(new Box(area.right() - 85, selfY + 6, 75, 18), nextVal, true, () -> {
                logic.askTruco();
                GameSound.click();
            });
        }

        if (!logic.winnerMsg().isEmpty()) {
            d.banner(area, logic.winnerMsg(), "Clique em 'Nova Queda' para reiniciar");
        }

        roomPicker.render(d, area);
    }

    private void drawCard(GameDraw d, Box b, TrucoLogic.Card c) {
        d.round(b.x(), b.y(), b.right(), b.bottom(), 3, d.argb(0xffffff, 255));
        d.outline(b, d.argb(0x000000, 60));
        int color = c.isRed() ? d.argb(0xd63031, 255) : d.argb(0x2d3436, 255);
        d.write(c.rankStr(), b.x() + 3, b.y() + 2, color);
        d.centered(c.suitStr(), b.x() + b.w() / 2, b.y() + b.h() / 2, color);
    }

    @Override void keyPressed(int key) { roomPicker.keyPressed(key); }
    @Override void charTyped(char c) { roomPicker.charTyped(c); }
}
