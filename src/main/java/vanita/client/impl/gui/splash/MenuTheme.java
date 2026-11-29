package vanita.client.impl.gui.splash;

import vanita.client.impl.gui.splash.MenuPalette.Skin;
import vanita.client.impl.setting.Displayable;

/** The looks Minecraft's own screens (title screen, alt manager, menus) can wear. */
public enum MenuTheme implements Displayable {
    FOREST("Forest", "A night forest under the Vanita moon", new MenuPalette(
            new Skin(0xE0101C42, 0xE6070D24, 0xFF22397E, 0x30A8C4FF),
            new Skin(0xF01A2E6A, 0xF20E1A44, 0xFF6F98FF, 0x55C8DAFF),
            new Skin(0xA00A1230, 0xA8060A1C, 0xC0182650, 0x14A8C4FF),
            0xFF4F7DFF, 0xFFFFFFFF, 0xFFA8B4D8,
            0xFF4F7DFF, 0xFF8FB0FF,
            0xE0040817, 0xFF22397E, 0xFF6F98FF,
            0xD00B1433, 0xFF4F7DFF,
            0x30223A80, 0xC05A86FF,
            0x50040A1E, 0x704F7DFF,
            0x5A203A88, 0xFF5A86FF,
            0xB0040816, 0xD0081430, 0x38020510,
            0xFF03050F, 0xFF0B1636, 0x4F7DFF)),
    HORIZON("Horizon", "A dusk sky over the sea, clouds and shooting stars", new MenuPalette(
            new Skin(0x5A1B2A44, 0x6A101A30, 0x80FFFFFF, 0x40FFFFFF),
            new Skin(0x80283E5E, 0x90182840, 0xFFFFD39A, 0x60FFFFFF),
            new Skin(0x40101826, 0x48101826, 0x50FFFFFF, 0x18FFFFFF),
            0xFFFFB86B, 0xFFFFFFFF, 0xFFE6D8CC,
            0xFFFFB86B, 0xFFFFD39A,
            0xB0101828, 0x80FFFFFF, 0xFFFFD39A,
            0x90101828, 0xFFFFB86B,
            0x30FFFFFF, 0xC0FFC890,
            0x40101828, 0x70FFD39A,
            0x50FFB86B, 0xFFFFD39A,
            0xA0141E36, 0xC0402A30, 0x30101828,
            0xFF1E4A66, 0xFFE89A5A, 0xFFC890)),
    ARCANE("Arcane", "Ancient ruins around a violet portal", new MenuPalette(
            new Skin(0xD8140C26, 0xE00A0618, 0xFF4A2A8A, 0x30C8A8FF),
            new Skin(0xF0281650, 0xF2160C30, 0xFFB07CFF, 0x55E0CCFF),
            new Skin(0x900E0A1C, 0x98080612, 0xA0281A48, 0x14C8A8FF),
            0xFFA46BFF, 0xFFFFFFFF, 0xFFC4B4DC,
            0xFFA46BFF, 0xFFCFA8FF,
            0xE00A0614, 0xFF4A2A8A, 0xFFB07CFF,
            0xD0140C26, 0xFFA46BFF,
            0x30402A80, 0xC0A46BFF,
            0x500A0614, 0x70A46BFF,
            0x5A3A1C78, 0xFFB07CFF,
            0xB00A0614, 0xD0180A30, 0x40060310,
            0xFF07040F, 0xFF1C0E33, 0xA46BFF)),
    GLASS("Glass", "Quiet dark glass that glows around the cursor", new MenuPalette(
            new Skin(0x40141820, 0x40101418, 0x60FFFFFF, 0x10FFFFFF),
            new Skin(0x3A5A88FF, 0x3A5A88FF, 0xFFA8C8FF, 0x20FFFFFF),
            new Skin(0x200C0E12, 0x200C0E12, 0x30FFFFFF, 0x08FFFFFF),
            0xFF7AA8FF, 0xFFFFFFFF, 0xFFB0B8C8,
            0xFF7AA8FF, 0xFFC0D6FF,
            0xC0080A0E, 0x60FFFFFF, 0xFFA8C8FF,
            0xA0080A0E, 0xFF7AA8FF,
            0x20FFFFFF, 0xA0FFFFFF,
            0x40080A0E, 0x40FFFFFF,
            0x407AA8FF, 0xFFA8C8FF,
            0xB0080A0E, 0xD00C1016, 0x30000000,
            0xFF07080C, 0xFF10141C, 0x7AA8FF));

    private final String name, description;
    private final MenuPalette palette;

    MenuTheme(String name, String description, MenuPalette palette) {
        this.name = name;
        this.description = description;
        this.palette = palette;
    }

    @Override
    public String getDisplayName() {
        return name;
    }

    /** One line for the theme wheel. */
    public String description() {
        return description;
    }

    public MenuPalette palette() {
        return palette;
    }

    /** The next theme, wrapping past the last. */
    public MenuTheme next() {
        MenuTheme[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    /** The previous theme, wrapping past the first. */
    public MenuTheme previous() {
        MenuTheme[] all = values();
        return all[(ordinal() + all.length - 1) % all.length];
    }
}
