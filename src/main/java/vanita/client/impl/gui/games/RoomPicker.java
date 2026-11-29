package vanita.client.impl.gui.games;

import vanita.client.impl.gui.games.GameDraw.Box;
import vanita.client.impl.irc.IrcClient;
import vanita.client.impl.modules.categories.client.IRC;

import java.util.function.Consumer;

/**
 * Modal dialog for creating, listing, and joining multiplayer minigame rooms.
 */
public final class RoomPicker {

    private static final float ROW_H = 15;
    private static final String[] GAMES = {"poker", "blackjack", "domino", "uno", "truco"};
    private static final String[] GAME_NAMES = {"Poker", "Blackjack", "Dominó", "Uno", "Truco"};

    private final String defaultGame;
    private final Consumer<GameRoom> onStart;
    private boolean open;
    private int selectedGame;
    private int maxPlayers = 4;
    private String inputCode = "";
    private boolean typingCode;

    public RoomPicker(String defaultGame, Consumer<GameRoom> onStart) {
        this.defaultGame = defaultGame;
        this.onStart = onStart;
        for (int i = 0; i < GAMES.length; i++) {
            if (GAMES[i].equalsIgnoreCase(defaultGame)) {
                selectedGame = i;
                break;
            }
        }
    }

    public boolean open() { return open; }
    public void show() { open = true; }
    public void hide() { open = false; }

    public void charTyped(char c) {
        if (!open || !typingCode) return;
        if (Character.isLetterOrDigit(c) && inputCode.length() < 6) {
            inputCode += Character.toUpperCase(c);
        }
    }

    public void keyPressed(int key) {
        if (!open || !typingCode) return;
        if (key == 259 && !inputCode.isEmpty()) { // Backspace
            inputCode = inputCode.substring(0, inputCode.length() - 1);
        }
    }

    public void render(GameDraw d, Box over) {
        if (!open) return;
        d.rect(over.x(), over.y(), over.right(), over.bottom(), d.argb(0x000000, 185));
        Box panel = new Box(over.x() + over.w() * 0.12f, over.y() + over.h() * 0.08f, over.w() * 0.76f, over.h() * 0.84f);
        d.card(panel);

        float x = panel.x() + 8;
        float y = panel.y() + 8;
        d.write("Salas & Multijogador", x, y, d.argb(d.accent(), 255));
        y += d.fontH() + 8;

        GameRoom room = GameRoom.current();
        if (room == null) {
            // Room creation / join view
            d.write("Selecione o Minigame:", x, y, d.text());
            y += d.fontH() + 4;
            float pillW = (panel.w() - 16 - 4 * (GAMES.length - 1)) / GAMES.length;
            for (int i = 0; i < GAMES.length; i++) {
                int pick = i;
                d.button(new Box(x + i * (pillW + 4), y, pillW, ROW_H), GAME_NAMES[i], selectedGame == i, () -> {
                    selectedGame = pick;
                    GameSound.tick();
                });
            }
            y += ROW_H + 8;

            d.write("Limite de Jogadores: " + maxPlayers + " jogadores", x, y, d.text());
            y += d.fontH() + 4;
            float maxW = (panel.w() - 16 - 8) / 3f;
            d.button(new Box(x, y, maxW, ROW_H), "2 Jogadores", maxPlayers == 2, () -> maxPlayers = 2);
            d.button(new Box(x + maxW + 4, y, maxW, ROW_H), "4 Jogadores", maxPlayers == 4, () -> maxPlayers = 4);
            d.button(new Box(x + (maxW + 4) * 2, y, maxW, ROW_H), "6 Jogadores", maxPlayers == 6, () -> maxPlayers = 6);
            y += ROW_H + 12;

            // Buttons: Criar Sala
            String myName = IrcClient.INSTANCE != null && IrcClient.INSTANCE.conta() != null ? IrcClient.INSTANCE.conta() : "Você";
            d.button(new Box(x, y, panel.w() - 16, ROW_H + 2), "Criar Nova Sala (" + GAME_NAMES[selectedGame] + ")", true, () -> {
                String code = GameRoom.generateCode();
                GameRoom created = new GameRoom(code, GAMES[selectedGame], maxPlayers, true, myName);
                GameRoom.setCurrent(created);
                GameSound.click();
            });
            y += ROW_H + 14;

            // Join by code
            d.write("Entrar em Sala Existente por Código:", x, y, d.text());
            y += d.fontH() + 4;
            Box codeBox = new Box(x, y, panel.w() * 0.6f, ROW_H + 2);
            d.card(codeBox);
            String displayCode = inputCode.isEmpty() ? (typingCode ? "_" : "Clique para digitar código...") : inputCode;
            d.write(displayCode, codeBox.x() + 4, codeBox.y() + 3, typingCode ? d.argb(d.accent(), 255) : d.muted());
            d.hit(codeBox, () -> typingCode = true);

            d.button(new Box(codeBox.right() + 4, y, panel.w() - 16 - codeBox.w() - 4, ROW_H + 2), "Entrar", false, () -> {
                if (!inputCode.trim().isEmpty()) {
                    GameRoom joined = new GameRoom(inputCode.trim().toUpperCase(), GAMES[selectedGame], maxPlayers, false, myName);
                    GameRoom.setCurrent(joined);
                    GameSound.click();
                }
            });
        } else {
            // Inside Room Lobby
            d.write("Sala: #" + room.code() + "  (" + room.gameType().toUpperCase() + ")", x, y, d.argb(d.accent(), 255));
            y += d.fontH() + 6;
            d.write("Jogadores na Sala (" + room.players().size() + "/" + room.maxPlayers() + "):", x, y, d.text());
            y += d.fontH() + 4;

            for (GameRoom.RoomPlayer p : room.players()) {
                String tag = (p.host() ? " [Host]" : "") + (p.bot() ? " (Bot)" : "");
                d.write("- " + p.name() + tag, x + 6, y, d.text());
                y += d.fontH() + 2;
            }
            y += 8;

            if (room.isHost() && room.players().size() < room.maxPlayers()) {
                d.button(new Box(x, y, 110, ROW_H), "+ Adicionar Bot", false, () -> {
                    room.addBot();
                    GameSound.tick();
                });
                y += ROW_H + 6;
            }

            if (room.isHost()) {
                d.button(new Box(x, y, panel.w() - 16, ROW_H + 2), "Iniciar Jogo Agora!", true, () -> {
                    room.start();
                    hide();
                    if (onStart != null) onStart.accept(room);
                    GameSound.click();
                });
            } else {
                d.write("Aguardando o Host iniciar a partida...", x, y, d.muted());
            }

            d.button(new Box(panel.x() + 8, panel.bottom() - 6 - ROW_H, 80, ROW_H), "Sair da Sala", false, () -> {
                GameRoom.setCurrent(null);
                GameSound.click();
            });
        }

        d.button(new Box(panel.right() - 8 - 50, panel.bottom() - 6 - ROW_H, 50, ROW_H), "Fechar", false, () -> {
            hide();
            GameSound.click();
        });
    }
}
