package vanita.client;
import net.minecraft.client.Camera;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Method;
public class TestCamera {
    @Test
    public void test() {
        for(Method m : Camera.class.getDeclaredMethods()) {
            System.out.println("METHOD: " + m.getName() + " " + m.getReturnType());
        }
    }
}
