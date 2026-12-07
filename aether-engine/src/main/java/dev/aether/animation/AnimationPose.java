package dev.aether.animation;

import java.util.List;

/** Immutable per-mesh skinning palettes, column-major matrices in model-root space. */
public final class AnimationPose {
    private final List<float[]> palettes;

    AnimationPose(List<float[]> palettes) { this.palettes = palettes.stream().map(float[]::clone).toList(); }
    public int partCount() { return palettes.size(); }
    public float[] palette(int part) { return palettes.get(part).clone(); }
}
