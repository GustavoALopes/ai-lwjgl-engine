package dev.aether;

import dev.aether.animation.AnimationStage;
import dev.aether.ecs.*;
import dev.aether.render.Opacity;
import dev.aether.state.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StateMachineTest {
    private AnimationStage loop() { return new AnimationStage(AnimationStage.Mode.LOOP, 1, 1, 1); }
    private StateGraph graph() {
        return new StateGraph("Free", List.of(
                new StateDefinition("Free", loop(), null, Map.of("Z", "Out")),
                new StateDefinition("Out", new AnimationStage(AnimationStage.Mode.TRANSITION, .25, 1, 0), "In", Map.of()),
                new StateDefinition("In", new AnimationStage(AnimationStage.Mode.TRANSITION, .25, 0, 1), "Study", Map.of()),
                new StateDefinition("Study", loop(), null, Map.of())));
    }

    @Test void allowedEventsAnimateAndCompleteExactlyOnceAndTerminalStateIgnoresInput() {
        try (var engine = Aether.createEngine()) {
            var world = engine.world(); var entity = world.create("Player");
            var machine = new StateMachine(graph()); world.add(entity, machine);
            var entered = new ArrayList<String>(); machine.onEntry((w, e, state) -> entered.add(state));
            assertFalse(machine.trigger(world, entity, "unknown"));
            assertTrue(machine.trigger(world, entity, "Z"));
            assertFalse(machine.trigger(world, entity, "Z"));
            world.update(.125);
            assertEquals(.5, world.get(entity, Opacity.class).orElseThrow().value(), 1e-12);
            world.update(.125);
            assertEquals("In", machine.current());
            assertEquals(0, world.get(entity, Opacity.class).orElseThrow().value());
            world.update(.25);
            assertEquals("Study", machine.current());
            assertEquals(1, world.get(entity, Opacity.class).orElseThrow().value());
            assertFalse(machine.trigger(world, entity, "Z"));
            world.update(10);
            assertEquals(List.of("Free", "Out", "In", "Study"), entered);
        }
    }

    @Test void oneLongTickAndSplitTicksProduceSamePlaybackAndEntryEvents() {
        try (var world = new World()) {
            var a = world.create("A"); var b = world.create("B");
            var first = new StateMachine(graph()); var second = new StateMachine(graph());
            var firstEvents = new ArrayList<String>(); var secondEvents = new ArrayList<String>();
            first.onEntry((w, e, s) -> firstEvents.add(s)); second.onEntry((w, e, s) -> secondEvents.add(s));
            first.trigger(world, a, "Z"); second.trigger(world, b, "Z");
            first.update(world, a, .625);
            for (int i = 0; i < 5; i++) second.update(world, b, .125);
            assertEquals(first.current(), second.current());
            assertEquals(first.elapsed(), second.elapsed(), 1e-12);
            assertEquals(firstEvents, secondEvents);
            assertEquals(world.get(a, Opacity.class), world.get(b, Opacity.class));
        }
    }

    @Test void loopRepeatsAndCompletedTransitionWithoutNextHoldsItsLastSample() {
        try (var world = new World()) {
            var entity = world.create("Loop");
            var machine = new StateMachine(new StateGraph("Loop", List.of(new StateDefinition("Loop",
                    new AnimationStage(AnimationStage.Mode.LOOP, 1, 0, 1), null, Map.of()))));
            machine.update(world, entity, 1.25);
            assertEquals(.25, world.get(entity, Opacity.class).orElseThrow().value());
            var other = world.create("Once");
            var once = new StateMachine(new StateGraph("Once", List.of(new StateDefinition("Once",
                    new AnimationStage(AnimationStage.Mode.TRANSITION, 1, 1, 0), null, Map.of()))));
            once.update(world, other, 100);
            once.update(world, other, 100);
            assertEquals(0, world.get(other, Opacity.class).orElseThrow().value());
        }
    }

    @Test void pauseFreezesPlaybackAndRemovedOrDestroyedEntitiesStopUpdating() {
        try (var engine = Aether.createEngine()) {
            var world = engine.world(); var entity = world.create("Player");
            var machine = new StateMachine(graph()); world.add(entity, machine);
            engine.start(); machine.trigger(world, entity, "Z"); engine.tick(.125);
            engine.pause(); assertThrows(IllegalStateException.class, () -> engine.tick(1));
            assertEquals(.125, machine.elapsed());
            engine.resume(); world.remove(entity, StateMachine.class); engine.tick(1);
            assertEquals(.125, machine.elapsed());
            world.add(entity, machine); world.destroy(entity); engine.tick(1);
            assertEquals(.125, machine.elapsed());
        }
    }

    @Test void graphAndPlaybackValidateArgumentsAndProtectSnapshotsAndOwnership() {
        var rules = new LinkedHashMap<String, String>(); rules.put("Z", "Idle");
        var idle = new StateDefinition("Idle", loop(), null, rules); rules.clear();
        var states = new ArrayList<>(List.of(idle)); var graph = new StateGraph("Idle", states); states.clear();
        assertEquals("Idle", graph.states().getFirst().transitions().get("Z"));
        assertThrows(UnsupportedOperationException.class, () -> graph.states().clear());
        assertThrows(UnsupportedOperationException.class, () -> idle.transitions().clear());
        assertThrows(IllegalArgumentException.class, () -> new StateGraph("Missing", List.of(idle)));
        assertThrows(IllegalArgumentException.class, () -> new StateGraph("Idle", List.of(idle, idle)));
        assertThrows(IllegalArgumentException.class, () -> new StateGraph("Idle", List.of(
                new StateDefinition("Idle", loop(), null, Map.of("Z", "Missing")))));
        var once = new AnimationStage(AnimationStage.Mode.TRANSITION, 1, 1, 0);
        assertThrows(IllegalArgumentException.class, () -> new StateGraph("A", List.of(
                new StateDefinition("A", once, "B", Map.of()), new StateDefinition("B", once, "A", Map.of()))));
        assertThrows(IllegalArgumentException.class, () -> new StateDefinition("Idle", loop(), "Idle", Map.of()));
        for (double invalid : new double[]{-1, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> new AnimationStage(AnimationStage.Mode.LOOP, invalid, 1, 1));
            assertThrows(IllegalArgumentException.class, () -> new Opacity(invalid));
        }
        assertThrows(IllegalArgumentException.class, () -> new Opacity(1.1));
        assertThrows(IllegalArgumentException.class, () -> new AnimationStage(AnimationStage.Mode.LOOP, 0, 1, 1));
        try (var world = new World()) {
            var first = world.create("First"); var second = world.create("Second");
            var machine = new StateMachine(graph);
            assertThrows(IllegalArgumentException.class, () -> machine.update(world, first, -1));
            machine.update(world, first, 0);
            assertThrows(IllegalStateException.class, () -> machine.update(world, second, 0));
        }
    }
}
