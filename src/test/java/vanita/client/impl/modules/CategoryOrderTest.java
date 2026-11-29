package vanita.client.impl.modules;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CategoryOrderTest {

    @Test
    void categoriesAreAlphabetical() {
        List<String> names = Arrays.stream(Module.Category.values()).map(Module.Category::getName).toList();

        assertEquals(names.stream().sorted(String.CASE_INSENSITIVE_ORDER).toList(), names);
    }
}
