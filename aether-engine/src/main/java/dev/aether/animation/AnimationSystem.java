package dev.aether.animation;

import dev.aether.ecs.*;

/** Registration-ordered CPU animation; only simulation delta time advances playback. */
public final class AnimationSystem implements WorldSystem {
    @Override public void update(World world, double dt) {
        if (!Double.isFinite(dt) || dt < 0) throw new IllegalArgumentException("Invalid delta time");
        for (var entry : world.view(Animator.class).entrySet()) {
            var animator = entry.getValue();
            var attached = world.get(entry.getKey(), AnimatedModel.class).orElseThrow(
                    () -> new IllegalStateException("Animator requires its AnimatedModel on the same entity"));
            if (attached != animator.model()) throw new IllegalStateException("Animator/model mismatch");
            animator.update(world, entry.getKey(), dt);
        }
    }
}
