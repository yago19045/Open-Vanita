package vanita.client.impl.gui.games;

import vanita.client.impl.gui.games.GameDraw.Box;

import java.util.ArrayList;
import java.util.List;

/**
 * Double-Six Dominoes com pedras realistas de marfim e pontinhos clássicos.
 */
final class DominoScreen extends GameScreen {

    private final GameScores scores;
    private final DominoLogic logic = new DominoLogic();
    private final RoomPicker roomPicker;
    private int selectedTile = -1;

    DominoScreen(GameScores scores) {
        this.scores = scores;
        this.roomPicker = new RoomPicker("domino", room -> {
            List<DominoLogic.DominoPlayer> list = new ArrayList<>();
            for (GameRoom.RoomPlayer rp : room.players()) {
                list.add(new DominoLogic.DominoPlayer(rp.name(), rp.bot()));
            }
            logic.resetGame(list);
        });
    }

    @Override String title() { return "Dominó Clássico"; }
    @Override String blurb() { return "Encaixe as pontas e esvazie suas pedras"; }
    @Override String status() { return logic.winnerMsg().isEmpty() ? "Pontas: [" + logic.leftEnd() + " | " + logic.rightEnd() + "]" : "Fim de jogo"; }
    @Override String best(GameScores scores) { return "Vitórias: " + scores.best("domino.wins"); }
    @Override void reset() { logic.startNewGame(); selectedTile = -1; }
    @Override void update(float dt) {}
    @Override boolean realtime() { return false; }
    @Override boolean pausable() { return false; }

    @Override
    void render(GameDraw d, Box area) {
        // Mesa de feltro azul/cinza escuro
        d.round(area.x(), area.y(), area.right(), area.bottom(), 12, d.argb(0x182026, 255));
        d.outline(area, d.argb(d.accent(), 160));

        // Top bar
        float topY = area.y() + 6;
        d.button(new Box(area.x() + 8, topY, 80, 14), "Criar Sala", false, () -> {
            roomPicker.show();
            GameSound.click();
        });

        d.button(new Box(area.x() + 92, topY, 80, 14), "Novo Jogo", false, () -> {
            logic.startNewGame();
            selectedTile = -1;
            GameSound.tick();
        });

        // Other players
        float oppY = topY + 20;
        int drawn = 0;
        for (int i = 0; i < logic.players().size(); i++) {
            if (i == 0) continue;
            DominoLogic.DominoPlayer p = logic.players().get(i);
            Box ob = new Box(area.x() + 10 + drawn * 90, oppY, 85, 24);
            d.round(ob.x(), ob.y(), ob.right(), ob.bottom(), 4, i == logic.currentTurn() ? d.argb(d.accent(), 200) : d.argb(0x000000, 140));
            d.write(p.name, ob.x() + 5, ob.y() + 3, d.text());
            d.write(p.hand.size() + " pedras", ob.x() + 5, ob.y() + 13, d.muted());
            drawn++;
        }

        // Center: Tabuleiro de pedras jogadas
        float centerY = area.y() + area.h() * 0.44f;
        float tileW = 34;
        float tileH = 18;
        int maxShown = Math.min(9, logic.board().size());
        int startIdx = Math.max(0, logic.board().size() - maxShown);
        float totalTrainW = maxShown * (tileW + 3);
        float startTrainX = area.x() + (area.w() - totalTrainW) / 2f;

        for (int i = 0; i < maxShown; i++) {
            DominoLogic.Tile t = logic.board().get(startIdx + i);
            Box tb = new Box(startTrainX + i * (tileW + 3), centerY - tileH / 2f, tileW, tileH);
            drawDominoStone(d, tb, t, false);
        }

        // Opções de jogar na ponta Esquerda ou Direita
        if (selectedTile >= 0 && logic.currentTurn() == 0 && !logic.players().isEmpty()) {
            DominoLogic.Tile t = logic.players().get(0).hand.get(selectedTile);
            float btnW = 95;
            float btnH = 16;
            float btnY = centerY + tileH / 2f + 10;
            if (t.matches(logic.leftEnd())) {
                d.button(new Box(area.x() + area.w() / 2f - btnW - 4, btnY, btnW, btnH), "Jogar na Esquerda", true, () -> {
                    logic.playTile(selectedTile, true);
                    selectedTile = -1;
                    checkSave();
                    GameSound.click();
                });
            }
            if (t.matches(logic.rightEnd())) {
                d.button(new Box(area.x() + area.w() / 2f + 4, btnY, btnW, btnH), "Jogar na Direita", true, () -> {
                    logic.playTile(selectedTile, false);
                    selectedTile = -1;
                    checkSave();
                    GameSound.click();
                });
            }
        }

        // Bottom: Mão do jogador e botão Comprar/Passar
        if (!logic.players().isEmpty()) {
            DominoLogic.DominoPlayer self = logic.players().get(0);
            float selfY = area.bottom() - 48;
            float handTotalW = self.hand.size() * (tileW + 5);
            float startHandX = Math.max(area.x() + 10, area.x() + (area.w() - handTotalW) / 2f - 40);

            for (int i = 0; i < self.hand.size(); i++) {
                int pick = i;
                Box tb = new Box(startHandX + i * (tileW + 5), selfY, tileW, tileH);
                drawDominoStone(d, tb, self.hand.get(i), i == selectedTile);
                d.hit(tb, () -> {
                    if (logic.currentTurn() == 0) {
                        selectedTile = pick;
                        GameSound.tick();
                    }
                });
            }

            // Botão Comprar / Passar Vez
            String action = logic.boneyard().isEmpty() ? "Passar Vez" : "Comprar (" + logic.boneyard().size() + ")";
            d.button(new Box(area.right() - 95, selfY, 85, tileH + 2), action, false, () -> {
                if (logic.currentTurn() == 0) {
                    logic.passOrDraw();
                    selectedTile = -1;
                    checkSave();
                    GameSound.click();
                }
            });
        }

        if (!logic.winnerMsg().isEmpty()) {
            d.banner(area, logic.winnerMsg(), "Clique em 'Novo Jogo' para reiniciar");
        }

        roomPicker.render(d, area);
    }

    private void checkSave() {
        if (!logic.winnerMsg().isEmpty()) {
            scores.set("domino.wins", scores.best("domino.wins") + 1);
        }
    }

    private void drawDominoStone(GameDraw d, Box b, DominoLogic.Tile t, boolean selected) {
        // Sombra da pedra
        d.round(b.x(), b.y() + 1.5f, b.right(), b.bottom() + 1.5f, 3, d.argb(0x000000, 80));
        // Corpo marfim/osso polido
        int stoneBg = selected ? d.argb(0xffffff, 255) : d.argb(0xf5f6fa, 255);
        d.round(b.x(), b.y(), b.right(), b.bottom(), 3, stoneBg);
        d.outline(b, selected ? d.argb(d.accent(), 255) : d.argb(0x2f3640, 180));

        // Linha divisória metálica central
        float midX = b.x() + b.w() / 2f;
        d.line(midX, b.y() + 2, midX, b.bottom() - 2, 1, d.argb(0x718093, 220));
        // Rebite/pino metálico dourado clássico no centro da divisória
        d.circle(midX, b.y() + b.h() / 2f, 1.2f, d.argb(0xe1b12c, 255));

        // Pontinhos (pips) das duas metades
        float halfW = b.w() / 2f;
        float halfH = b.h();
        drawPips(d, b.x(), b.y(), halfW, halfH, t.left());
        drawPips(d, midX, b.y(), halfW, halfH, t.right());
    }

    private void drawPips(GameDraw d, float hx, float hy, float hw, float hh, int count) {
        if (count <= 0) return;
        float cx = hx + hw / 2f;
        float cy = hy + hh / 2f;
        float dotR = 1.25f;
        int color = d.argb(0x1e272e, 255); // preto carvão dos pontinhos

        float dx = hw * 0.25f;
        float dy = hh * 0.25f;

        switch (count) {
            case 1 -> d.circle(cx, cy, dotR, color);
            case 2 -> {
                d.circle(cx - dx, cy - dy, dotR, color);
                d.circle(cx + dx, cy + dy, dotR, color);
            }
            case 3 -> {
                d.circle(cx - dx, cy - dy, dotR, color);
                d.circle(cx, cy, dotR, color);
                d.circle(cx + dx, cy + dy, dotR, color);
            }
            case 4 -> {
                d.circle(cx - dx, cy - dy, dotR, color);
                d.circle(cx + dx, cy - dy, dotR, color);
                d.circle(cx - dx, cy + dy, dotR, color);
                d.circle(cx + dx, cy + dy, dotR, color);
            }
            case 5 -> {
                d.circle(cx - dx, cy - dy, dotR, color);
                d.circle(cx + dx, cy - dy, dotR, color);
                d.circle(cx, cy, dotR, color);
                d.circle(cx - dx, cy + dy, dotR, color);
                d.circle(cx + dx, cy + dy, dotR, color);
            }
            case 6 -> {
                d.circle(cx - dx, cy - dy, dotR, color);
                d.circle(cx - dx, cy, dotR, color);
                d.circle(cx - dx, cy + dy, dotR, color);
                d.circle(cx + dx, cy - dy, dotR, color);
                d.circle(cx + dx, cy, dotR, color);
                d.circle(cx + dx, cy + dy, dotR, color);
            }
        }
    }

    @Override void keyPressed(int key) { roomPicker.keyPressed(key); }
    @Override void charTyped(char c) { roomPicker.charTyped(c); }
}
