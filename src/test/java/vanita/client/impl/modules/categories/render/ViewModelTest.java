package vanita.client.impl.modules.categories.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ViewModelTest {

    @Test
    void aStaticSwingStaysAtTheAmount() {
        assertEquals(0.4f, ViewModel.swingOverride(0.9f, true, 0.4f));
        assertEquals(0.0f, ViewModel.swingOverride(0.9f, true, 0.0f));
    }

    @Test
    void aMovingSwingNeverGoesBelowTheAmount() {
        assertEquals(0.9f, ViewModel.swingOverride(0.9f, false, 0.4f));
        assertEquals(0.4f, ViewModel.swingOverride(0.1f, false, 0.4f));
    }

    @Test
    void degreesWrapIntoTheSliderRange() {
        assertEquals(10.0f, ViewModel.wrapDegrees(370.0f));
        assertEquals(350.0f, ViewModel.wrapDegrees(-10.0f));
        assertEquals(0.0f, ViewModel.wrapDegrees(360.0f));
    }
}
