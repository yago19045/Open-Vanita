package vanita.client.impl.modules.categories.client;

import com.google.auto.service.AutoService;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.sounds.SoundEvents;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.event.events.TickEvent;
import vanita.client.impl.gui.GUIScreen;
import vanita.client.impl.management.Manager;
import vanita.client.impl.management.teams.PartyClient;
import vanita.client.impl.management.teams.PartyClient.PartyInvite;
import vanita.client.impl.management.teams.PartyClient.PartyResponse;
import vanita.client.impl.management.teams.PartyClient.PartyRoom;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.ActionSetting;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.StringSetting;
import vanita.client.impl.util.chat.ChatUtil;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@AutoService(Module.class)
public class Teams extends Module {

    public static Teams INSTANCE;

    public enum Language {
        AUTO("Auto"),
        PT("Português"),
        EN("English");

        private final String display;
        Language(String display) { this.display = display; }
        @Override public String toString() { return display; }
    }

    public final BooleanSetting autoFriend = bool("AutoFriend", "Automatically friends all party members", true);
    public final BooleanSetting shareCoords = bool("ShareCoords", "Allow sharing coordinates with room members", false);
    public final EnumSetting<Language> language = enm("Language", "Language for safety alerts", Language.AUTO);
    public final StringSetting roomName = str("RoomName", "Current party room name", "");
    public final StringSetting roomPassword = str("RoomPassword", "Party password", "");
    public final ActionSetting openGui = action("Open Page", "Opens the dedicated Teams party page in the GUI", () -> {
        if (MC != null) {
            MC.schedule(() -> {
                GUIScreen screen = GUIScreen.getInstance();
                screen.showTeams();
                MC.gui.setScreen(screen);
            });
        }
    });

    private PartyRoom currentRoom = null;
    private PartyRoom pendingRoom = null;
    private boolean pendingCoordsConfirmation = false;

    private List<PartyInvite> pendingInvites = new ArrayList<>();
    private final Set<String> notifiedInvites = new HashSet<>();
    private int tickCount = 0;
    private boolean polling = false;

    public Teams() {
        super("Teams", "Party & Room system with auto-friend and anarchy coordinate safety confirmation", Category.CLIENT);
        INSTANCE = this;
        listen(PacketEvent.Send.class, this::onSendPacket);
        listen(TickEvent.class, this::onTick);
    }

    public boolean isPortuguese() {
        if (language.get() == Language.PT) return true;
        if (language.get() == Language.EN) return false;
        String lang = Locale.getDefault().getLanguage().toLowerCase(Locale.ROOT);
        return lang.startsWith("pt");
    }

    public PartyRoom getCurrentRoom() {
        return currentRoom;
    }

    public List<PartyInvite> getPendingInvites() {
        return pendingInvites;
    }

    public boolean isPendingConfirmation() {
        return pendingCoordsConfirmation;
    }

    private void onTick(TickEvent event) {
        tickCount++;
        // Poll every 50 ticks (~2.5 seconds)
        if (tickCount % 50 == 0) {
            pollServer();
        }
    }

    public void pollServer() {
        if (polling) return;
        polling = true;
        PartyClient.poll().thenAccept(res -> {
            if (MC != null) {
                MC.execute(() -> {
                    polling = false;
                    if (!res.success()) return;

                    if (res.inParty() && res.room() != null) {
                        this.currentRoom = res.room();
                        this.roomName.set(res.room().name());

                        // Auto-friend all members
                        if (autoFriend.get() && Manager.FRIEND != null) {
                            String self = PartyClient.getSelfNick();
                            for (String m : res.room().members()) {
                                if (!m.equalsIgnoreCase(self)) {
                                    Manager.FRIEND.add(m);
                                }
                            }
                        }
                    } else if (currentRoom != null) {
                        if (isPortuguese()) {
                            ChatUtil.sendMessage("§e§l[Teams]§r §eA sala foi encerrada ou você não é mais membro.");
                        } else {
                            ChatUtil.sendMessage("§e§l[Teams]§r §eThe party room ended or you are no longer a member.");
                        }
                        this.currentRoom = null;
                        this.roomName.set("");
                    }

                    // Check for new incoming invites
                    List<PartyInvite> newInvites = res.invites();
                    this.pendingInvites = newInvites;
                    for (PartyInvite inv : newInvites) {
                        String key = inv.roomName() + ":" + inv.from();
                        if (notifiedInvites.add(key)) {
                            try {
                                if (MC.player != null) {
                                    MC.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
                                }
                            } catch (Throwable ignored) {}

                            if (isPortuguese()) {
                                ChatUtil.sendMessage(String.format("§a§l[Teams]§r §e§l%s§r §aconvidou você para a sala §e%s§a! Abra o menu Teams ou digite §b.team accept %s§a para entrar.",
                                        inv.from(), inv.roomName(), inv.roomName()));
                            } else {
                                ChatUtil.sendMessage(String.format("§a§l[Teams]§r §e§l%s§r §ainvited you to party §e%s§a! Open Teams GUI or type §b.team accept %s§a to join.",
                                        inv.from(), inv.roomName(), inv.roomName()));
                            }
                        }
                    }
                });
            } else {
                polling = false;
            }
        });
    }

    public void createRoom(String name, String password, boolean allowCoords) {
        createRoom(name, password, allowCoords, null);
    }

    public void createRoom(String name, String password, boolean allowCoords, Consumer<PartyResponse> callback) {
        PartyClient.createRoom(name, password, allowCoords).thenAccept(res -> {
            if (MC != null) {
                MC.execute(() -> {
                    if (res.success() && res.room() != null) {
                        if (allowCoords) {
                            promptConfirmation(res.room());
                        } else {
                            finalizeJoin(res.room());
                        }
                    }
                    if (callback != null) callback.accept(res);
                });
            }
        });
    }

    public void joinRoom(String name, String password, boolean roomSharesCoords) {
        if (roomSharesCoords) {
            promptConfirmation(new PartyRoom(name, "Leader", true, password != null && !password.isEmpty(), List.of(PartyClient.getSelfNick()), System.currentTimeMillis()));
        } else {
            joinRoom(name, password);
        }
    }

    public void joinRoom(String name, String password) {
        joinRoom(name, password, null);
    }

    public void joinRoom(String name, String password, Consumer<PartyResponse> callback) {
        PartyClient.joinRoom(name, password).thenAccept(res -> {
            if (MC != null) {
                MC.execute(() -> {
                    if (res.success() && res.room() != null) {
                        if (res.room().allowCoords()) {
                            promptConfirmation(res.room());
                        } else {
                            finalizeJoin(res.room());
                        }
                    }
                    if (callback != null) callback.accept(res);
                });
            }
        });
    }

    public void invitePlayer(String target) {
        invitePlayer(target, null);
    }

    public void invitePlayer(String target, Consumer<PartyResponse> callback) {
        if (currentRoom == null) {
            if (callback != null) callback.accept(new PartyResponse(false, "Você não está em nenhuma sala!", null));
            return;
        }
        PartyClient.invitePlayer(currentRoom.name(), target).thenAccept(res -> {
            if (MC != null) {
                MC.execute(() -> {
                    if (callback != null) callback.accept(res);
                });
            }
        });
    }

    public void acceptInvite(String roomName, Consumer<PartyResponse> callback) {
        PartyClient.acceptInvite(roomName).thenAccept(res -> {
            if (MC != null) {
                MC.execute(() -> {
                    if (res.success() && res.room() != null) {
                        if (res.room().allowCoords()) {
                            promptConfirmation(res.room());
                        } else {
                            finalizeJoin(res.room());
                        }
                    }
                    if (callback != null) callback.accept(res);
                });
            }
        });
    }

    public void declineInvite(String roomName, Consumer<PartyResponse> callback) {
        PartyClient.declineInvite(roomName).thenAccept(res -> {
            if (MC != null) {
                MC.execute(() -> {
                    pendingInvites.removeIf(inv -> inv.roomName().equalsIgnoreCase(roomName));
                    if (callback != null) callback.accept(res);
                });
            }
        });
    }

    public void kickPlayer(String target, Consumer<PartyResponse> callback) {
        if (currentRoom == null) return;
        PartyClient.kickPlayer(currentRoom.name(), target).thenAccept(res -> {
            if (MC != null) {
                MC.execute(() -> {
                    if (res.success() && res.room() != null) {
                        this.currentRoom = res.room();
                    }
                    if (callback != null) callback.accept(res);
                });
            }
        });
    }

    public void leaveRoom() {
        leaveRoom(null);
    }

    public void leaveRoom(Consumer<PartyResponse> callback) {
        currentRoom = null;
        pendingRoom = null;
        pendingCoordsConfirmation = false;
        roomName.set("");
        roomPassword.set("");
        PartyClient.leaveRoom().thenAccept(res -> {
            if (MC != null) {
                MC.execute(() -> {
                    if (isPortuguese()) {
                        ChatUtil.sendMessage("§e[Teams] Você saiu da sala/party.");
                    } else {
                        ChatUtil.sendMessage("§e[Teams] You left the room/party.");
                    }
                    if (callback != null) callback.accept(res);
                });
            } else if (callback != null) {
                callback.accept(res);
            }
        });
    }

    private void promptConfirmation(PartyRoom room) {
        this.pendingRoom = room;
        this.pendingCoordsConfirmation = true;

        if (MC != null && MC.player != null && MC.gui != null && MC.gui.hud != null) {
            if (isPortuguese()) {
                ChatUtil.sendMessage("§c§l[Teams - Anarquia] AVISO DE SEGURANÇA:§r §eEsta sala sincroniza coordenadas em tempo real!");
                ChatUtil.sendMessage("§ePara evitar emboscadas ou vazamento de base em servidores de anarquia, digite §a§lENTENDO§r §eno chat para confirmar.");
            } else {
                ChatUtil.sendMessage("§c§l[Teams - Anarchy] SAFETY WARNING:§r §eThis room syncs real-time coordinates!");
                ChatUtil.sendMessage("§eTo prevent base leaks or ambushes on anarchy servers, type §a§lUNDERSTAND§r §ein chat to confirm.");
            }
        }
    }

    private void finalizeJoin(PartyRoom room) {
        this.currentRoom = room;
        this.pendingRoom = null;
        this.pendingCoordsConfirmation = false;
        this.roomName.set(room.name());

        if (autoFriend.get() && Manager.FRIEND != null) {
            String self = PartyClient.getSelfNick();
            for (String member : room.members()) {
                if (!member.equalsIgnoreCase(self)) {
                    Manager.FRIEND.add(member);
                }
            }
        }

        if (MC != null && MC.player != null && MC.gui != null && MC.gui.hud != null) {
            if (isPortuguese()) {
                ChatUtil.sendMessage(String.format("§a§l[Teams]§r §aConectado à sala §e%s§a! (Dono: %s, Membros: %d)",
                        room.name(), room.owner(), room.members().size()));
            } else {
                ChatUtil.sendMessage(String.format("§a§l[Teams]§r §aConnected to room §e%s§a! (Owner: %s, Members: %d)",
                        room.name(), room.owner(), room.members().size()));
            }
        }
    }

    public void confirmSafety() {
        if (!pendingCoordsConfirmation || pendingRoom == null) return;
        PartyRoom room = pendingRoom;
        finalizeJoin(room);
        if (MC != null && MC.player != null && MC.gui != null && MC.gui.hud != null) {
            if (isPortuguese()) {
                ChatUtil.sendMessage("§a§l[Teams]§r §aConfirmação aceita! Sincronização de coordenadas ativada com segurança.");
            } else {
                ChatUtil.sendMessage("§a§l[Teams]§r §aConfirmation accepted! Coordinate sync securely enabled.");
            }
        }
    }

    private void onSendPacket(PacketEvent.Send event) {
        if (!pendingCoordsConfirmation || pendingRoom == null) return;

        if (event.packet() instanceof ServerboundChatPacket chat) {
            String msg = chat.message().trim();
            if (msg.equalsIgnoreCase("ENTENDO") || msg.equalsIgnoreCase("UNDERSTAND")) {
                event.cancel(); // Prevent exposing confirmation to public server chat!
                confirmSafety();
            }
        }
    }
}
