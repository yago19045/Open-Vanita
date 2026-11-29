package vanita.client.impl.gui;

/** The text of a one-line box: typed characters, paste, backspace, a length cap. */
public final class TextField {

    private final int max;
    private String text = "";

    public TextField(int max) {
        this.max = max;
    }

    public String text() {
        return text;
    }

    public void set(String value) {
        text = "";
        paste(value);
    }

    public void type(char c) {
        if (c >= 32 && c != 127 && text.length() < max) text += c;
    }

    public void paste(String value) {
        if (value != null) for (char c : value.toCharArray()) type(c);
    }

    public void backspace() {
        if (!text.isEmpty()) text = text.substring(0, text.length() - 1);
    }
}
