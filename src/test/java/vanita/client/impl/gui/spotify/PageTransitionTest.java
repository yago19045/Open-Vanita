package vanita.client.impl.gui.spotify;

import org.junit.jupiter.api.Test;
import vanita.client.impl.gui.spotify.PageTransition.Page;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PageTransitionTest {

    private static final long OUT_MS = Math.round(PageTransition.OUT * PageTransition.DURATION_MS);

    private final AtomicLong now = new AtomicLong(10_000);
    private final PageTransition pages = new PageTransition(now::get);

    @Test
    void startsOnTheModulesStill() {
        assertEquals(Page.MODULES, pages.page());
        assertFalse(pages.moving());
        assertEquals(1f, pages.alpha(Page.MODULES), 1e-6);
        assertEquals(0f, pages.offset(Page.MODULES, 400), 1e-6);
        assertTrue(pages.visible(Page.MODULES));
        assertFalse(pages.visible(Page.SPOTIFY));
    }

    @Test
    void theOldPageLeavesBeforeTheNewOneComes() {
        pages.go(Page.SPOTIFY);
        assertTrue(pages.onSpotify());
        assertTrue(pages.moving());
        now.addAndGet(OUT_MS / 2);
        assertTrue(pages.visible(Page.MODULES));
        assertFalse(pages.visible(Page.SPOTIFY));
        // Spotify's tab is to the right: the modules slide left.
        assertTrue(pages.offset(Page.MODULES, 400) < 0f);
        now.addAndGet(OUT_MS);
        assertFalse(pages.visible(Page.MODULES));
        assertTrue(pages.visible(Page.SPOTIFY));
        assertTrue(pages.offset(Page.SPOTIFY, 400) > 0f);
        now.addAndGet(PageTransition.DURATION_MS);
        assertFalse(pages.moving());
        assertEquals(1f, pages.alpha(Page.SPOTIFY), 1e-6);
        assertEquals(0f, pages.offset(Page.SPOTIFY, 400), 1e-6);
    }

    @Test
    void aTabToTheLeftSlidesTheOtherWay() {
        pages.jump(Page.SEEDMAP);
        pages.go(Page.CONFIGS);
        now.addAndGet(OUT_MS / 2);
        assertTrue(pages.offset(Page.SEEDMAP, 400) > 0f);
        now.addAndGet(OUT_MS);
        assertTrue(pages.offset(Page.CONFIGS, 400) < 0f);
    }

    @Test
    void farTabsShowOnlyTheTwoPages() {
        pages.go(Page.SPOTIFY);
        for (int i = 0; i < 28; i++) {
            now.addAndGet(10);
            for (Page other : Page.values()) {
                if (other != Page.MODULES && other != Page.SPOTIFY) assertFalse(pages.visible(other), other.name());
            }
        }
    }

    @Test
    void changingMindMidwayDoesNotFlash() {
        pages.go(Page.GAMES);
        now.addAndGet(OUT_MS + 60);
        float games = pages.alpha(Page.GAMES);
        pages.go(Page.CONFIGS);
        assertEquals(games, pages.alpha(Page.GAMES), 0.02f);
        assertFalse(pages.visible(Page.CONFIGS));
        now.addAndGet(PageTransition.DURATION_MS);
        assertEquals(1f, pages.alpha(Page.CONFIGS), 1e-6);
    }

    @Test
    void goingBackToTheLeavingPageBringsItBack() {
        pages.go(Page.GAMES);
        now.addAndGet(OUT_MS / 2);
        float modules = pages.alpha(Page.MODULES);
        pages.go(Page.MODULES);
        assertEquals(modules, pages.alpha(Page.MODULES), 0.02f);
        now.addAndGet(PageTransition.DURATION_MS);
        assertEquals(1f, pages.alpha(Page.MODULES), 1e-6);
        assertFalse(pages.visible(Page.GAMES));
    }

    @Test
    void askingForThePageYouAreOnDoesNothing() {
        pages.go(Page.MODULES);
        assertFalse(pages.moving());
    }

    @Test
    void jumpingShowsThePageAtOnce() {
        pages.jump(Page.HUDEDITOR);
        assertFalse(pages.moving());
        assertEquals(1f, pages.alpha(Page.HUDEDITOR), 1e-6);
        assertFalse(pages.visible(Page.MODULES));
    }

    @Test
    void easeAndUneaseAreInverse() {
        for (float v = 0f; v <= 1f; v += 0.1f) assertEquals(v, PageTransition.ease(PageTransition.unease(v)), 1e-5);
    }
}
