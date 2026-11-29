package vanita.client.impl.modules.categories.player;

import org.junit.jupiter.api.Test;
import vanita.client.impl.modules.Profile;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SpeedmineProfileTest {
    @Test
    void theNcpSpeedmineIsNormalAndTheHachimiOneIsGrimV3() throws Exception {
        assertEquals(Profile.NORMAL, Speedmine.class.getMethod("getProfile").invoke(allocate(Speedmine.class)));
        assertEquals(Profile.GRIMV3, GrimSpeedmine.class.getMethod("getProfile").invoke(allocate(GrimSpeedmine.class)));
    }

    /** No constructor (settings need the client): only getProfile is called, which reads no field. */
    private static Object allocate(Class<?> type) throws Exception {
        java.lang.reflect.Field field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return ((sun.misc.Unsafe) field.get(null)).allocateInstance(type);
    }
}
