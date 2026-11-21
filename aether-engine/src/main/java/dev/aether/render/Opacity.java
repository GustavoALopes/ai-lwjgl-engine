package dev.aether.render;

import dev.aether.ecs.Component;

/** Per-entity visibility, independent of its material. */
public record Opacity(double value) implements Component {
    public Opacity {
        if (!Double.isFinite(value) || value < 0 || value > 1)
            throw new IllegalArgumentException("Opacity must be between zero and one");
    }
}
