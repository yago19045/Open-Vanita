package vanita.client.impl.util.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerRotationsTest {
    @Test
    void aTeleportRepeatingASentRotationIsAnEcho() {
        ServerRotations rotations = new ServerRotations();
        rotations.record(1000, 37.89f, 85.0f);
        rotations.record(1050, 164.95f, 0f);
        assertTrue(rotations.echo(1200, 38.04f, 85.15f), "the pearl landing gives back the throw's rotation");
        assertTrue(rotations.echo(1200, 37.89f - 360f, 85.0f), "yaw compared around the circle");
        assertFalse(rotations.echo(1200, 90f, 45f), "a /tp to a new rotation turns the view");
    }

    @Test
    void oldRotationsAreForgottenButTheLatestStaysWithTheServer() {
        ServerRotations rotations = new ServerRotations();
        rotations.record(0, 90f, 0f);
        rotations.record(100, 10f, 80f);
        assertTrue(rotations.echo(ServerRotations.KEEP_MS, 90f, 0f));
        assertFalse(rotations.echo(ServerRotations.KEEP_MS + 1, 90f, 0f), "a glance long ago is not an echo");
        assertTrue(rotations.echo(60_000, 10f, 80f), "a silent aim held still is what the server gives back");
    }
}
