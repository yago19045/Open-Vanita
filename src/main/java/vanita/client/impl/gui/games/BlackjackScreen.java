package vanita.client.impl.gui.games;

import vanita.client.impl.gui.games.GameDraw.Box;
import com.mojang.blaze3d.platform.InputConstants;

/**
 * Blackjack screen: Você vs Dealer (jogo de 2), com pontuação contínua e rodadas infinitas.
 */
final class BlackjackScreen extends GameScreen {

    private final GameScores scores;
    private final BlackjackLogic logic = new BlackjackLogic();

    BlackjackScreen(GameScores scores) {
        this.scores = scores;
    }

    @Override String title() { return "Blackjack (21)"; }
    @Override String blurb() { return "Chegue a 21 sem estourar e acumule pontos!"; }
    @Override String status() { return logic.roundOver() ? "Rodada finalizada" : "Em andamento"; }
    @Override String best(GameScores scores) { return "Recorde: " + scores.best("blackjack.score") + " pts"; }
    @Override void reset() { logic.startNewRound(); }
    @Override void update(float dt) {}
    @Override boolean realtime() { return false; }
    @Override boolean pausable() { return false; }

    @Override
    void render(GameDraw d, Box area) {
        // Fundo estilo mesa de cassino verde escuro / feltro
        d.round(area.x(), area.y(), area.right(), area.bottom(), 12, d.argb(0x0f241d, 255));
        d.outline(area, d.argb(0x27ae60, 180));

        float topY = area.y() + 8;
        float centerX = area.x() + area.w() / 2f;

        // Top Bar: Placar contínuo e estatísticas
        String scoreTxt = "🏆 PONTOS: " + logic.score();
        d.write(scoreTxt, area.x() + 12, topY + 2, d.argb(0xf1c40f, 255));

        String roundInfo = "Rodada #" + logic.round() + (logic.streak() > 1 ? "  (🔥 " + logic.streak() + "x Seguidas)" : "");
        d.centered(roundInfo, centerX, topY + 2, d.argb(0xecf0f1, 255));

        String statsTxt = "V: " + logic.wins() + " | D: " + logic.losses() + " | E: " + logic.pushes();
        d.write(statsTxt, area.right() - d.width(statsTxt) - 12, topY + 2, d.muted());

        // Botão discreto para zerar placar se quiser
        d.button(new Box(area.right() - 82, area.y() + 24, 72, 14), "Zerar Placar", false, () -> {
            logic.resetScore();
            GameSound.click();
        });

        // Dealer Section (Top center)
        float dealerY = area.y() + 40;
        int dTotal = logic.roundOver() ? (logic.dealer().bust ? 0 : logic.dealer().total()) : -1;
        String dealerTitle = "DEALER " + (logic.roundOver() ? (logic.dealer().bust ? "(ESTOUROU!)" : "(" + dTotal + ")") : "");
        d.centered(dealerTitle, centerX, dealerY, d.argb(0xf39c12, 255));

        float cardW = 28;
        float cardH = 40;
        float dealerCardX = centerX - (logic.dealer().cards.size() * (cardW + 5)) / 2f;
        for (int i = 0; i < logic.dealer().cards.size(); i++) {
            Box cb = new Box(dealerCardX + i * (cardW + 5), dealerY + 12, cardW, cardH);
            if (i == 1 && !logic.roundOver()) {
                // Carta oculta virada para baixo (estilo verso clássico azul com padrão)
                d.round(cb.x(), cb.y() + 1, cb.right(), cb.bottom() + 1, 4, d.argb(0x000000, 80));
                d.round(cb.x(), cb.y(), cb.right(), cb.bottom(), 4, d.argb(0x1e3799, 255));
                d.outline(cb.inset(1), d.argb(0xffffff, 200));
                d.centered("?", cb.x() + cb.w() / 2, cb.y() + (cb.h() - d.fontH()) / 2f, d.argb(0xffffff, 255));
            } else {
                drawPlayingCard(d, cb, logic.dealer().cards.get(i));
            }
        }

        // Jogador (Você) Section (Bottom center)
        BlackjackLogic.Hand self = logic.player();
        float selfY = area.bottom() - 76;
        String playerTitle = "VOCÊ (" + self.total() + ")" + (self.bust ? " - ESTOUROU!" : "");
        d.centered(playerTitle, centerX, selfY, self.bust ? d.argb(0xe74c3c, 255) : d.text());

        float selfCardX = centerX - (self.cards.size() * (cardW + 5)) / 2f;
        for (int i = 0; i < self.cards.size(); i++) {
            Box cb = new Box(selfCardX + i * (cardW + 5), selfY + 12, cardW, cardH);
            drawPlayingCard(d, cb, self.cards.get(i));
        }

        // Botoes de Ação
        if (!logic.roundOver()) {
            float btnW = 75;
            float btnH = 16;
            float btnY = area.bottom() - 20;

            d.button(new Box(centerX - btnW - 6, btnY, btnW, btnH), "Pedir (+)", true, () -> {
                logic.hit();
                checkSaveScores();
                GameSound.click();
            });

            d.button(new Box(centerX + 6, btnY, btnW, btnH), "Parar", false, () -> {
                logic.stand();
                checkSaveScores();
                GameSound.tick();
            });
        } else {
            // Rodada Finalizada: Botão grande de Próxima Rodada (infinito)
            float nextW = 140;
            float nextH = 18;
            float nextY = area.bottom() - 22;

            d.button(new Box(centerX - nextW / 2f, nextY, nextW, nextH), "Próxima Rodada (Espaço)", true, () -> {
                logic.startNewRound();
                GameSound.click();
            });
        }

        // Banner de Resultado da Rodada
        if (!logic.resultMsg().isEmpty()) {
            d.banner(area, logic.resultMsg(), "Pressione [Espaço] para continuar acumulando pontos!");
        }
    }

    private void checkSaveScores() {
        if (logic.roundOver()) {
            scores.submit("blackjack.score", logic.score(), false);
            scores.set("blackjack.wins", logic.wins());
        }
    }

    private void drawPlayingCard(GameDraw d, Box b, BlackjackLogic.Card c) {
        // Sombra suave da carta
        d.round(b.x(), b.y() + 1, b.right(), b.bottom() + 1, 4, d.argb(0x000000, 70));
        // Corpo branco marfim
        d.round(b.x(), b.y(), b.right(), b.bottom(), 4, d.argb(0xffffff, 255));
        d.outline(b, d.argb(0x000000, 50));

        int color = c.isRed() ? d.argb(0xd63031, 255) : d.argb(0x2d3436, 255);
        // Canto superior esquerdo
        d.write(c.rankStr(), b.x() + 3, b.y() + 2, color);
        // Símbolo do naipe central em destaque
        d.centered(c.suitStr(), b.x() + b.w() / 2f, b.y() + (b.h() - d.fontH()) / 2f, color);
    }

    @Override
    void keyPressed(int key) {
        if (key == InputConstants.KEY_SPACE || key == InputConstants.KEY_RETURN) {
            if (logic.roundOver()) {
                logic.startNewRound();
                GameSound.click();
            } else {
                logic.hit();
                checkSaveScores();
                GameSound.click();
            }
        } else if (key == InputConstants.KEY_S) {
            if (!logic.roundOver()) {
                logic.stand();
                checkSaveScores();
                GameSound.tick();
            }
        } else if (key == InputConstants.KEY_H) {
            if (!logic.roundOver()) {
                logic.hit();
                checkSaveScores();
                GameSound.click();
            }
        }
    }
}
