package vanita.client.impl.spotify.meter;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AudioCaptureTest {

    @Test
    void picksTheLoopbackDevice() {
        assertEquals("Mixagem estéreo (Realtek(R) Audio)",
                AudioCapture.loopback(List.of("Microfone (Realtek(R) Audio)", "Mixagem estéreo (Realtek(R) Audio)")));
        assertEquals("Stereo Mix (Realtek High Definition Audio)",
                AudioCapture.loopback(List.of("Auto", "Stereo Mix (Realtek High Definition Audio)")));
        assertEquals("What U Hear (Sound Blaster)", AudioCapture.loopback(List.of("What U Hear (Sound Blaster)")));
    }

    @Test
    void noLoopbackDeviceGivesEmpty() {
        assertEquals("", AudioCapture.loopback(List.of("Microphone (USB)")));
        assertEquals("", AudioCapture.loopback(List.of()));
    }
}
