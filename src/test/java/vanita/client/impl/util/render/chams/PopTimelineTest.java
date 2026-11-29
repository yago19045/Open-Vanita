package vanita.client.impl.util.render.chams;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PopTimelineTest {

    private record Visit(String item, float progress, float alpha) {
    }

    private static List<Visit> visits(PopTimeline<String> timeline, long nowMs, double durationS) {
        List<Visit> out = new ArrayList<>();
        timeline.forEachAlive(nowMs, durationS, (item, progress, alpha) -> out.add(new Visit(item, progress, alpha)));
        return out;
    }

    @Test
    void keepsTheNewestTen() {
        PopTimeline<String> timeline = new PopTimeline<>();
        for (int i = 1; i <= 11; i++) timeline.add("g" + i, 0);
        assertEquals(PopTimeline.LIMIT, timeline.size());
        List<String> expected = new ArrayList<>();
        for (int i = 2; i <= 11; i++) expected.add("g" + i);
        assertEquals(expected, visits(timeline, 0, 1.0).stream().map(Visit::item).toList());
    }

    @Test
    void progressAndAlphaAreLinear() {
        PopTimeline<String> timeline = new PopTimeline<>();
        timeline.add("g", 1000);
        Visit half = visits(timeline, 1750, 1.5).getFirst();
        assertEquals(0.5f, half.progress(), 1e-6f);
        assertEquals(0.5f, half.alpha(), 1e-6f);
        Visit start = visits(timeline, 1000, 1.5).getFirst();
        assertEquals(0f, start.progress());
        assertEquals(1f, start.alpha());
    }

    @Test
    void expiresAfterTheDuration() {
        PopTimeline<String> timeline = new PopTimeline<>();
        timeline.add("g", 1000);
        assertEquals(1, visits(timeline, 2499, 1.5).size());
        assertEquals(0, visits(timeline, 2500, 1.5).size());
        assertTrue(timeline.isEmpty());
    }

    @Test
    void clockGoingBackClampsToTheStart() {
        PopTimeline<String> timeline = new PopTimeline<>();
        timeline.add("g", 1000);
        Visit visit = visits(timeline, 900, 1.5).getFirst();
        assertEquals(0f, visit.progress());
        assertEquals(1f, visit.alpha());
    }

    @Test
    void zeroDurationExpiresAtOnce() {
        PopTimeline<String> timeline = new PopTimeline<>();
        timeline.add("g", 1000);
        assertEquals(0, visits(timeline, 1000, 0.0).size());
        assertTrue(timeline.isEmpty());
    }

    @Test
    void clearEmptiesIt() {
        PopTimeline<String> timeline = new PopTimeline<>();
        timeline.add("a", 0);
        timeline.add("b", 0);
        timeline.clear();
        assertTrue(timeline.isEmpty());
        assertEquals(0, visits(timeline, 0, 1.0).size());
    }

    @Test
    void removeDropsOnlyThatItem() {
        PopTimeline<String> timeline = new PopTimeline<>();
        String a = "a";
        String b = "b";
        String c = "c";
        timeline.add(a, 0);
        timeline.add(b, 0);
        timeline.add(c, 0);
        timeline.remove(b);
        assertEquals(List.of("a", "c"), visits(timeline, 0, 1.0).stream().map(Visit::item).toList());
        assertEquals(2, timeline.size());
    }

    @Test
    void nanDurationExpiresEverything() {
        PopTimeline<String> timeline = new PopTimeline<>();
        timeline.add("g", 1000);
        assertEquals(0, visits(timeline, 1000, Double.NaN).size());
        assertTrue(timeline.isEmpty());
    }
}
