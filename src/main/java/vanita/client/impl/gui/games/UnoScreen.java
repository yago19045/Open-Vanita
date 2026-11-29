package vanita.client.impl.gui.games;

import vanita.client.impl.gui.games.GameDraw.Box;

import java.util.ArrayList;
import java.util.List;

/**
 * Uno screen com cartas autênticas do UNO: borda branca, oval central e símbolos reais.
 */
final class UnoScreen extends GameScreen {

    private final GameScores scores;
    private final UnoLogic logic = new UnoLogic();
    private final RoomPicker roomPicker;
    private int wildPendingCard = -1;

    UnoScreen(GameScores scores) {
        this.scores = scores;
        this.roomPicker = new RoomPicker("uno", room -> {
            List<UnoLogic.UnoPlayer> list = new ArrayList<>();
            for (GameRoom.RoomPlayer rp : room.players()) {
                list.add(new UnoLogic.UnoPlayer(rp.name(), rp.bot()));
            }
            logic.resetGame(list);
        });
    }

    @Override String title() { return "Uno"; }
    @Override String blurb() { return "Combine cores e números para zerar a mão"; }
    @Override String status() { return logic.winnerMsg().isEmpty() ? "Vez de: " + (logic.players().isEmpty() ? "" : logic.players().get(logic.currentTurn()).name) : "Fim de jogo"; }
    @Override String best(GameScores scores) { return "Vitórias: " + scores.best("uno.wins"); }
    @Override void reset() { logic.startNewGame(); wildPendingCard = -1; }
    @Override void update(float dt) {}
    @Override boolean realtime() { return false; }
    @Override boolean pausable() { return false; }

    @Override
    void render(GameDraw d, Box area) {
        // Mesa clássica azul escuro / roxo
        d.round(area.x(), area.y(), area.right(), area.bottom(), 12, d.argb(0x131924, 255));
        d.outline(area, d.argb(d.accent(), 160));

        // Top bar
        float topY = area.y() + 6;
        d.button(new Box(area.x() + 8, topY, 80, 14), "Criar Sala", false, () -> {
            roomPicker.show();
            GameSound.click();
        });

        d.button(new Box(area.x() + 92, topY, 80, 14), "Novo Jogo", false, () -> {
            logic.startNewGame();
            wildPendingCard = -1;
            GameSound.tick();
        });

        // Outros jogadores (Oponentes no topo)
        float oppY = topY + 20;
        int drawn = 0;
        for (int i = 0; i < logic.players().size(); i++) {
            if (i == 0) continue;
            UnoLogic.UnoPlayer p = logic.players().get(i);
            Box ob = new Box(area.x() + 10 + drawn * 95, oppY, 90, 26);
            d.round(ob.x(), ob.y(), ob.right(), ob.bottom(), 4, i == logic.currentTurn() ? d.argb(d.accent(), 220) : d.argb(0x000000, 140));
            d.write(p.name, ob.x() + 5, ob.y() + 3, d.text());
            d.write(p.hand.size() + " cartas", ob.x() + 5, ob.y() + 14, d.muted());
            drawn++;
        }

        // Centro: Monte de Descarte & Monte de Compra
        float centerX = area.x() + area.w() / 2f;
        float centerY = area.y() + area.h() * 0.42f;

        float cardW = 32;
        float cardH = 46;

        // Monte de Descarte (Top Card)
        UnoLogic.UnoCard top = logic.topCard();
        Box topBox = new Box(centerX - cardW - 8, centerY - cardH / 2f, cardW, cardH);
        drawRealUnoCard(d, topBox, top);

        // Monte de Compra (Verso clássico preto/vermelho do UNO)
        Box drawBox = new Box(centerX + 8, centerY - cardH / 2f, cardW, cardH);
        drawUnoDeckBack(d, drawBox);
        d.hit(drawBox, () -> {
            if (logic.currentTurn() == 0 && wildPendingCard == -1) {
                logic.draw();
                checkSave();
                GameSound.click();
            }
        });

        // Se jogou carta Wild e precisa escolher a cor:
        if (wildPendingCard >= 0) {
            float pickerY = centerY + cardH / 2f + 8;
            float pSize = 18;
            float startPickerX = centerX - 2 * pSize - 6;

            d.centered("Escolha a cor:", centerX, pickerY - d.fontH() - 2, d.text());

            UnoLogic.UnoColor[] colors = { UnoLogic.UnoColor.RED, UnoLogic.UnoColor.BLUE, UnoLogic.UnoColor.GREEN, UnoLogic.UnoColor.YELLOW };
            int[] rgbs = { 0xd63031, 0x0984e3, 0x00b894, 0xf1c40f };

            for (int c = 0; c < 4; c++) {
                UnoLogic.UnoColor chosen = colors[c];
                Box pb = new Box(startPickerX + c * (pSize + 4), pickerY, pSize, pSize);
                d.round(pb.x(), pb.y(), pb.right(), pb.bottom(), 3, d.argb(rgbs[c], 255));
                d.outline(pb, d.argb(0xffffff, 200));
                d.hit(pb, () -> {
                    logic.playCard(wildPendingCard, chosen);
                    wildPendingCard = -1;
                    checkSave();
                    GameSound.click();
                });
            }
        }

        // Bottom: Mão do jogador (Você)
        if (!logic.players().isEmpty()) {
            UnoLogic.UnoPlayer self = logic.players().get(0);
            float selfY = area.bottom() - 56;
            float totalHandW = self.hand.size() * (cardW + 4);
            float startHandX = Math.max(area.x() + 10, centerX - totalHandW / 2f);

            for (int i = 0; i < self.hand.size(); i++) {
                int pick = i;
                UnoLogic.UnoCard card = self.hand.get(i);
                Box cb = new Box(startHandX + i * (cardW + 4), selfY, cardW, cardH);
                drawRealUnoCard(d, cb, card);

                d.hit(cb, () -> {
                    if (logic.currentTurn() == 0 && wildPendingCard == -1) {
                        if (card.color() == UnoLogic.UnoColor.WILD) {
                            wildPendingCard = pick;
                            GameSound.tick();
                        } else {
                            logic.playCard(pick, UnoLogic.UnoColor.BLUE);
                            checkSave();
                            GameSound.click();
                        }
                    }
                });
            }
        }

        if (!logic.winnerMsg().isEmpty()) {
            d.banner(area, logic.winnerMsg(), "Clique em 'Novo Jogo' para jogar novamente");
        }

        roomPicker.render(d, area);
    }

    private void checkSave() {
        if (!logic.winnerMsg().isEmpty()) {
            scores.set("uno.wins", scores.best("uno.wins") + 1);
        }
    }

    /**
     * Desenha a carta autêntica do UNO com:
     * - Borda externa branca arredondada
     * - Fundo colorido vibrante
     * - Oval branco no centro
     * - Símbolo central grande na cor da carta
     * - Índices menores nos cantos
     */
    private void drawRealUnoCard(GameDraw d, Box b, UnoLogic.UnoCard c) {
        // Sombra suave
        d.round(b.x(), b.y() + 1.5f, b.right(), b.bottom() + 1.5f, 4, d.argb(0x000000, 70));
        // Borda externa branca característica do UNO
        d.round(b.x(), b.y(), b.right(), b.bottom(), 4, d.argb(0xffffff, 255));
        d.outline(b, d.argb(0x000000, 40));

        // Área interna colorida (inset de 2px)
        Box inner = b.inset(2);
        int cardRgb = getUnoColor(c.color());
        d.round(inner.x(), inner.y(), inner.right(), inner.bottom(), 3, d.argb(cardRgb, 255));

        // Oval branco icônico inclinado no centro do UNO
        float ovalW = inner.w() * 0.72f;
        float ovalH = inner.h() * 0.52f;
        float cx = inner.x() + inner.w() / 2f;
        float cy = inner.y() + inner.h() / 2f;
        d.round(cx - ovalW / 2f, cy - ovalH / 2f, cx + ovalW / 2f, cy + ovalH / 2f, 6, d.argb(0xffffff, 255));

        // Símbolo / Número Central
        String centerSymbol = getDisplaySymbol(c.value());
        int textColor = c.color() == UnoLogic.UnoColor.WILD ? d.argb(0x2d3436, 255) : d.argb(cardRgb, 255);
        d.centered(centerSymbol, cx, cy - d.fontH() / 2f + 1, textColor);

        // Índices nos cantos (mini valor em branco)
        String cornerText = getCornerSymbol(c.value());
        d.write(cornerText, inner.x() + 2, inner.y() + 2, d.argb(0xffffff, 255));
        d.write(cornerText, inner.right() - d.width(cornerText) - 2, inner.bottom() - d.fontH() - 1, d.argb(0xffffff, 255));
    }

    /** Verso clássico da carta UNO: fundo preto, borda vermelha e logo UNO amarelo/vermelho. */
    private void drawUnoDeckBack(GameDraw d, Box b) {
        d.round(b.x(), b.y() + 1.5f, b.right(), b.bottom() + 1.5f, 4, d.argb(0x000000, 70));
        d.round(b.x(), b.y(), b.right(), b.bottom(), 4, d.argb(0xffffff, 255));

        Box inner = b.inset(2);
        d.round(inner.x(), inner.y(), inner.right(), inner.bottom(), 3, d.argb(0x1e272e, 255)); // preto

        // Oval vermelho inclinado central
        float ovalW = inner.w() * 0.75f;
        float ovalH = inner.h() * 0.52f;
        float cx = inner.x() + inner.w() / 2f;
        float cy = inner.y() + inner.h() / 2f;
        d.round(cx - ovalW / 2f, cy - ovalH / 2f, cx + ovalW / 2f, cy + ovalH / 2f, 6, d.argb(0xd63031, 255));

        // Logo UNO em amarelo
        d.centered("UNO", cx, cy - d.fontH() / 2f + 1, d.argb(0xf1c40f, 255));
    }

    private int getUnoColor(UnoLogic.UnoColor c) {
        return switch (c) {
            case RED -> 0xd63031;
            case BLUE -> 0x0984e3;
            case GREEN -> 0x00b894;
            case YELLOW -> 0xf1c40f;
            case WILD -> 0x2d3436;
        };
    }

    private String getDisplaySymbol(String val) {
        return switch (val) {
            case "Skip" -> "⊘";
            case "Rev" -> "⇄";
            case "Wild" -> "UNO";
            default -> val;
        };
    }

    private String getCornerSymbol(String val) {
        return switch (val) {
            case "Skip" -> "⊘";
            case "Rev" -> "⇄";
            case "Wild" -> "W";
            default -> val;
        };
    }

    @Override void keyPressed(int key) { roomPicker.keyPressed(key); }
    @Override void charTyped(char c) { roomPicker.charTyped(c); }
}
