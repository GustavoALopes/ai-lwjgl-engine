package dev.aether.game;

import dev.aether.ecs.Component;

/** Optional runtime opacity for a prompt. Prompts without this component are opaque. */
public record PromptOpacity(double value) implements Component {
    public PromptOpacity {
        if (!Double.isFinite(value) || value < 0 || value > 1)
            throw new IllegalArgumentException("Prompt opacity must be within [0, 1]");
    }
}
