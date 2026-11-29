package vanita.client;

import net.minecraft.client.renderer.entity.LightningBoltRenderer;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Method;
import java.util.Arrays;

public class TestLightning {
    @Test
    public void test() {
        for (Method m : LightningBoltRenderer.class.getDeclaredMethods()) {
            if (m.getName().equals("submit")) {
                System.out.println("METHOD: submit " + Arrays.toString(m.getParameterTypes()));
            }
        }
    }
}
