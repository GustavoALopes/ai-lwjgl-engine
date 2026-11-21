package dev.aether;

import dev.aether.game.*;
import dev.aether.math.Vec3;
import dev.aether.render.Material;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GameApiTest {
    @Test void progressBarsValidateFractionsAndRemainImmutableSnapshots() {
        var bars = new ArrayList<GamePresentation.ProgressBar>();
        bars.add(new GamePresentation.ProgressBar("Study Progress", .65, 0x59C993FF));
        var snapshot = new GamePresentation(GamePresentation.ViewMode.THREE_D, java.util.List.of(), "",
                java.util.List.of(), bars);
        bars.clear();
        assertEquals(.65, snapshot.progressBars().getFirst().fraction());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.progressBars().clear());
        assertTrue(GamePresentation.empty().progressBars().isEmpty());
        for (double invalid : new double[] { -.01, 1.01, Double.NaN, Double.POSITIVE_INFINITY })
            assertThrows(IllegalArgumentException.class, () -> new GamePresentation.ProgressBar("Study", invalid, 0));
        assertThrows(NullPointerException.class, () -> new GamePresentation.ProgressBar(null, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new GamePresentation.ProgressBar(" ", 0, 0));
        assertEquals(0, new GamePresentation.ProgressBar("Empty", 0, 0).fraction());
        assertEquals(1, new GamePresentation.ProgressBar("Full", 1, 0).fraction());
    }

    @Test void inputSnapshotsAreDefensiveAndRejectImpossiblePressedStates() {
        var keys = new HashSet<>(Set.of(GameKey.LEFT));
        var input = new GameInput(keys, keys);
        keys.clear();
        assertEquals(Set.of(GameKey.LEFT), input.held());
        assertThrows(UnsupportedOperationException.class, () -> input.pressed().clear());
        assertThrows(IllegalArgumentException.class, () -> new GameInput(Set.of(), Set.of(GameKey.SPACE)));
        assertTrue(GameInput.empty().pressed().isEmpty());
        assertEquals(java.util.List.of(GameKey.LEFT, GameKey.A, GameKey.Z),
                new ArrayList<>(new GameInput(Set.of(GameKey.Z, GameKey.A, GameKey.LEFT), Set.of()).held()));
    }

    @Test void hudSnapshotsAreImmutableAndValidateNormalizedCoordinates() {
        var labels = new ArrayList<GamePresentation.Label>();
        labels.add(new GamePresentation.Label(.5, .5, "Score", 0xFFFFFFFF));
        var presentation = new GamePresentation(GamePresentation.ViewMode.TWO_D, labels, "Space");
        labels.clear();
        assertEquals(1, presentation.labels().size());
        assertThrows(UnsupportedOperationException.class, () -> presentation.labels().clear());
        assertThrows(IllegalArgumentException.class,
                () -> new GamePresentation.Label(Double.NaN, 0, "bad", 0));
        assertThrows(IllegalArgumentException.class, () -> new GamePresentation.Label(1.1, 0, "bad", 0));
        assertThrows(NullPointerException.class, () -> new GamePresentation.Label(0, 0, null, 0));
    }

    @Test void materialsSupportHdrAndRejectInvalidValues() {
        assertEquals(6, new Material(new Vec3(1.4, .2, .1), 6).emissive());
        assertThrows(IllegalArgumentException.class, () -> new Material(new Vec3(-1, 0, 0), 0));
        assertThrows(IllegalArgumentException.class, () -> new Material(new Vec3(0, Double.NaN, 0), 0));
        assertThrows(IllegalArgumentException.class, () -> new Material(Vec3.ZERO, Double.POSITIVE_INFINITY));
    }

    @Test void statSnapshotsAreDefensiveAndOldPresentationsRemainSupported() {
        var stats = new ArrayList<GamePresentation.Stat>();
        stats.add(new GamePresentation.Stat(GamePresentation.Anchor.TOP_LEFT, "STAGE", "01"));
        var presentation = new GamePresentation(GamePresentation.ViewMode.THREE_D, java.util.List.of(), "", stats);
        stats.clear();
        assertEquals(1, presentation.stats().size());
        assertEquals(GamePresentation.Icon.NONE, presentation.stats().getFirst().icon());
        assertThrows(NullPointerException.class,
                () -> new GamePresentation.Stat(GamePresentation.Anchor.TOP_RIGHT, "TIME", "00:00", null));
        assertThrows(UnsupportedOperationException.class, () -> presentation.stats().clear());
        assertTrue(GamePresentation.empty().stats().isEmpty());
        assertTrue(new GamePresentation(GamePresentation.ViewMode.TWO_D, java.util.List.of(), "").stats().isEmpty());
        assertThrows(NullPointerException.class, () -> new GamePresentation.Stat(null, "STAGE", "01"));
        assertThrows(NullPointerException.class, () -> new GamePresentation.Stat(GamePresentation.Anchor.TOP_LEFT, null, "01"));
        assertThrows(IllegalArgumentException.class, () -> new GamePresentation.Stat(GamePresentation.Anchor.TOP_LEFT, " ", "01"));
        assertThrows(IllegalArgumentException.class, () -> new GamePresentation.Stat(GamePresentation.Anchor.TOP_LEFT, "STAGE", ""));
    }
}
