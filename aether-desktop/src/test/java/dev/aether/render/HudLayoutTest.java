package dev.aether.render;

import dev.aether.game.GamePresentation.Anchor;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HudLayoutTest {
    @Test void stacksProgressCardsAtBottomLeftBeforeTheMidpoint() {
        for (float width : new float[] { 100, 640, 920, 1920 }) {
            for (float height : new float[] { 40, 600, 1080 }) {
                var study = HudLayout.progressPanel(width, height, 0, 2);
                var patience = HudLayout.progressPanel(width, height, 1, 2);
                assertEquals(study.x(), patience.x());
                assertEquals(study.width(), patience.width());
                assertTrue(study.y() >= 0);
                assertTrue(study.y() + study.height() < patience.y());
                assertTrue(study.x() > 0);
                assertTrue(study.width() > 0);
                assertEquals(width * .48f, study.x() + study.width(), .001);
                assertEquals(height - 12 * patience.scale(), patience.y() + patience.height(), .001);
            }
        }
        assertThrows(IllegalArgumentException.class, () -> HudLayout.progressPanel(920, 600, -1, 2));
        assertThrows(IllegalArgumentException.class, () -> HudLayout.progressPanel(920, 600, 2, 2));
        assertThrows(IllegalArgumentException.class, () -> HudLayout.progressPanel(920, 600, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> HudLayout.progressPanel(Float.NaN, 600, 0, 2));
    }

    @Test void anchorsCardsToViewportAndFitsNarrowAndShortViews() {
        for (float width : new float[] { 100, 340, 920, 1920 }) {
            for (float height : new float[] { 40, 600 }) {
                var stage = HudLayout.panel(Anchor.TOP_LEFT, width, height, 42);
                var score = HudLayout.panel(Anchor.TOP_CENTER, width, height, 90);
                var time = HudLayout.panel(Anchor.TOP_RIGHT, width, height, 96);
                assertEquals(width / 2, score.x() + score.width() / 2, .001);
                assertTrue(stage.x() >= 0);
                assertTrue(stage.x() + stage.width() < score.x());
                assertTrue(score.x() + score.width() <= width);
                assertTrue(score.x() + score.width() < time.x());
                assertEquals(width - 12 * time.scale(), time.x() + time.width(), .001);
                assertTrue(score.y() + score.height() <= height);
            }
        }
    }

    @Test void accommodatesLongScoresAndRejectsInvalidDimensions() {
        var score = HudLayout.panel(Anchor.TOP_CENTER, 920, 600, 450);
        assertTrue(score.width() >= 450 * score.scale());
        assertThrows(IllegalArgumentException.class, () -> HudLayout.panel(Anchor.TOP_LEFT, 0, 100, 10));
        assertThrows(IllegalArgumentException.class, () -> HudLayout.panel(Anchor.TOP_LEFT, 100, Float.NaN, 10));
        assertThrows(IllegalArgumentException.class, () -> HudLayout.panel(Anchor.TOP_LEFT, 100, 100, -1));
        assertThrows(NullPointerException.class, () -> HudLayout.panel(null, 100, 100, 10));
    }
}
