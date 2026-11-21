package dev.aether.state;

import dev.aether.animation.AnimationStage;
import java.util.*;

/** Authored state, its entry/loop animation, and allowed event-to-state transitions. */
public record StateDefinition(String name, AnimationStage animation, String onComplete,
                              Map<String, String> transitions) {
    public StateDefinition {
        requireName(name);
        Objects.requireNonNull(animation, "animation");
        if (onComplete != null) requireName(onComplete);
        if (animation.mode() == AnimationStage.Mode.LOOP && onComplete != null)
            throw new IllegalArgumentException("A looping state cannot have an automatic completion transition");
        transitions = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(transitions)));
        transitions.forEach((event, target) -> { requireName(event); requireName(target); });
    }

    static void requireName(String name) {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("State and event names must not be blank");
    }
}
