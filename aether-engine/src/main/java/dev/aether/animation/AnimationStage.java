package dev.aether.animation;

import java.util.Objects;

/** CPU-only opacity clip. Loop clips repeat; transition clips complete once. */
public record AnimationStage(Mode mode, double duration, double fromOpacity, double toOpacity) {
    public enum Mode { TRANSITION, LOOP }

    public AnimationStage {
        Objects.requireNonNull(mode, "mode");
        if (!Double.isFinite(duration) || duration <= 0)
            throw new IllegalArgumentException("Animation duration must be positive and finite");
        new dev.aether.render.Opacity(fromOpacity);
        new dev.aether.render.Opacity(toOpacity);
    }

    public double sample(double elapsed) {
        if (!Double.isFinite(elapsed) || elapsed < 0)
            throw new IllegalArgumentException("Elapsed time must be finite and non-negative");
        double progress = mode == Mode.LOOP ? (elapsed % duration) / duration : Math.min(1, elapsed / duration);
        return fromOpacity + (toOpacity - fromOpacity) * progress;
    }
}
