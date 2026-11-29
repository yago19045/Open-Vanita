package vanita.client.impl.modules.categories.hud;

import com.google.auto.service.AutoService;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.gui.hud.Hud;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.modules.categories.client.HUD;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.awt.Color;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@AutoService(Module.class)
public class Packets extends Hud {

    private int inCount;
    private int outCount;
    private int inPerSec;
    private int outPerSec;
    private long lastUpdate = System.currentTimeMillis();

    public Packets() {
        super("Packets", "Displays the incoming and outgoing packets", 200, 275);

        listen(PacketEvent.Receive.class, e -> inCount++);
        listen(PacketEvent.Send.class, e -> outCount++);
    }

    @Override
    public void onEnable() {
        inCount = 0;
        outCount = 0;
        inPerSec = 0;
        outPerSec = 0;
        lastUpdate = System.currentTimeMillis();
    }

    @Override
    public void render(GuiGraphicsExtractor context) {
        super.render(context);
        if (MC.player == null || MC.level == null) return;

        long now = System.currentTimeMillis();
        if (now - lastUpdate >= 1000L) {
            inPerSec = inCount;
            outPerSec = outCount;
            inCount = 0;
            outCount = 0;
            lastUpdate = now;
        }

        float x = getX();
        float y = getY();

        String out = String.valueOf(outPerSec);
        String rest = "<-" + inPerSec;
        String formattedRest = ChatFormatting.WHITE + rest;
        String[] segments = new String[out.length() + 1];

        float cursorX = x;
        for (int i = 0; i < out.length(); i++) {
            String ch = String.valueOf(out.charAt(i));
            segments[i] = ch;
            HUD editor = HUD.getInstance();
            Color charColor = editor != null ? editor.getColor(i) : (GUI.INSTANCE != null ? GUI.INSTANCE.theme.get() : new Color(0xA387FF));
            int argb = 0xFF000000 | (charColor.getRGB() & 0x00FFFFFF);
            drawText(context, ch, cursorX, y, argb);
            cursorX += textWidth(ch);
        }

        drawText(context, formattedRest, cursorX, y, 0xFFFFFFFF);
        segments[out.length()] = formattedRest;

        setWidth(segmentedTextWidth(segments));
        setHeight(textHeight());
    }
}
