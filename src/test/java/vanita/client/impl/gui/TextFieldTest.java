package vanita.client.impl.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TextFieldTest {

    @Test
    void typesPastesAndStopsAtTheCap() {
        TextField field = new TextField(3);
        field.type('a');
        field.type('\n');
        field.paste("bcd");
        assertEquals("abc", field.text());
        field.backspace();
        assertEquals("ab", field.text());
        field.set("xy");
        assertEquals("xy", field.text());
        field.paste(null);
        assertEquals("xy", field.text());
    }
}
