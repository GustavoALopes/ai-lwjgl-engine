package dev.aether.editor;

import dev.aether.animation.AnimationStage;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StateControlsTest {
    @Test void modalDraftBuildsAllowedTransitionsAndLoopAndTransitionStages() {
        var idle = new StateControls.Row(StateControls.defaultGraph().states().getFirst());
        idle.events.set("Z=Fade");
        var fade = new StateControls.Row(StateControls.defaultGraph().states().getFirst());
        fade.name.set("Fade"); fade.loop = false; fade.duration[0] = .25f;
        fade.from[0] = 1; fade.to[0] = 0; fade.next.set("Idle");
        var graph = StateControls.graph("Idle", List.of(idle, fade));
        assertEquals("Fade", graph.states().getFirst().transitions().get("Z"));
        assertEquals(AnimationStage.Mode.TRANSITION, graph.states().getLast().animation().mode());
        assertEquals("Idle", graph.states().getLast().onComplete());
        assertEquals(graph, StateControls.graph("Idle", graph.states().stream().map(StateControls.Row::new).toList()));
    }

    @Test void modalRejectsInvalidRulesAndDanglingStatesBeforeApply() {
        var row = new StateControls.Row(StateControls.defaultGraph().states().getFirst());
        for (String bad : List.of("Z", "Z=", "=Idle", "Z=Idle,", "Z=Idle,Z=Idle", "Z=Missing")) {
            row.events.set(bad);
            assertThrows(IllegalArgumentException.class, () -> StateControls.graph("Idle", List.of(row)), bad);
        }
        row.events.set(""); row.duration[0] = 0;
        assertThrows(IllegalArgumentException.class, () -> StateControls.graph("Idle", List.of(row)));
        assertThrows(IllegalArgumentException.class, () -> StateControls.graph("Idle", List.of()));
    }
}
