package dev.aether.state;

import java.util.*;

/** Immutable authoring configuration; contains no entity references or playback progress. */
public record StateGraph(String initial, List<StateDefinition> states) {
    public StateGraph {
        StateDefinition.requireName(initial);
        states = List.copyOf(states);
        var names = new HashSet<String>();
        for (var state : states)
            if (!names.add(state.name())) throw new IllegalArgumentException("Duplicate state: " + state.name());
        if (!names.contains(initial)) throw new IllegalArgumentException("Unknown initial state: " + initial);
        for (var state : states) {
            if (state.onComplete() != null && !names.contains(state.onComplete()))
                throw new IllegalArgumentException("Unknown completion state: " + state.onComplete());
            for (var target : state.transitions().values())
                if (!names.contains(target)) throw new IllegalArgumentException("Unknown transition state: " + target);
        }
        var byName = new LinkedHashMap<String, StateDefinition>();
        states.forEach(state -> byName.put(state.name(), state));
        for (var state : states) {
            var visited = new HashSet<String>();
            for (String next = state.name(); next != null; next = byName.get(next).onComplete())
                if (!visited.add(next))
                    throw new IllegalArgumentException("Automatic completion cycle: use a loop animation instead");
        }
    }
}
