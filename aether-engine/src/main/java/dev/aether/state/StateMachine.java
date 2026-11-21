package dev.aether.state;

import dev.aether.animation.AnimationStage;
import dev.aether.ecs.*;
import dev.aether.render.Opacity;
import java.util.*;

/** Attach one fresh instance per entity. Only authored events can change its state. */
public final class StateMachine implements Component {
    @FunctionalInterface public interface EntryListener {
        void entered(World world, Entity entity, String state);
    }
    private final StateGraph graph;
    private final Map<String, StateDefinition> definitions = new LinkedHashMap<>();
    private String current;
    private State behavior;
    private double elapsed;
    private World owner;
    private Entity entity;
    private boolean notifying;
    private EntryListener listener = (world, target, state) -> { };

    public StateMachine(StateGraph graph) {
        this.graph = Objects.requireNonNull(graph, "graph");
        graph.states().forEach(state -> definitions.put(state.name(), state));
        current = graph.initial();
        behavior = behavior(definitions.get(current));
    }

    public StateGraph graph() { return graph; }
    public String current() { return current; }
    public double elapsed() { return elapsed; }
    public boolean accepts(String event) {
        StateDefinition.requireName(event);
        return definitions.get(current).transitions().containsKey(event);
    }
    public void onEntry(EntryListener listener) { this.listener = Objects.requireNonNull(listener); }

    /** Returns false for disallowed events, including repeated interaction while studying. */
    public boolean trigger(World world, Entity entity, String event) {
        bind(world, entity);
        StateDefinition.requireName(event);
        if (notifying) throw new IllegalStateException("Cannot trigger an event from an entry listener");
        String next = definitions.get(current).transitions().get(event);
        if (next == null) return false;
        enter(next);
        return true;
    }

    public void update(World world, Entity entity, double dt) {
        if (!Double.isFinite(dt) || dt < 0) throw new IllegalArgumentException("dt must be finite and non-negative");
        bind(world, entity);
        double remaining = dt;
        // The validated completion graph is acyclic, so every tick has bounded work.
        while (true) {
            var definition = definitions.get(current);
            double before = elapsed;
            elapsed = behavior.advance(elapsed, remaining);
            sample();
            if (!behavior.completed(elapsed) || definition.onComplete() == null) return;
            remaining = Math.max(0, remaining - (elapsed - before));
            enter(definition.onComplete());
            if (remaining == 0) return;
        }
    }

    private void bind(World world, Entity entity) {
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(entity, "entity");
        if (!world.exists(entity)) throw new IllegalArgumentException("State owner must exist");
        if (owner != null && (owner != world || !this.entity.equals(entity)))
            throw new IllegalStateException("A state machine cannot be shared across entities or worlds");
        if (owner == null) {
            owner = world;
            this.entity = entity;
            notifyEntry();
        }
    }

    private void enter(String next) {
        current = next;
        elapsed = 0;
        behavior = behavior(definitions.get(next));
        sample();
        notifyEntry();
    }
    private void sample() { owner.add(entity, new Opacity(definitions.get(current).animation().sample(elapsed))); }
    private void notifyEntry() {
        notifying = true;
        try { listener.entered(owner, entity, current); }
        finally { notifying = false; }
    }
    private static State behavior(StateDefinition definition) {
        var animation = definition.animation();
        return animation.mode() == AnimationStage.Mode.LOOP
                ? new LoopState(animation.duration()) : new TransitionState(animation.duration());
    }
}
