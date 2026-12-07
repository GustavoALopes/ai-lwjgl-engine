package dev.aether.render;

import java.util.Objects;

/** Immutable decoded image and sampler. Color space is determined by the material slot. */
public record TextureMap(TexturePixels pixels, Wrap wrapU, Wrap wrapV, Filter minFilter, Filter magFilter) {
    public enum Wrap { REPEAT, CLAMP_TO_EDGE, MIRRORED_REPEAT }
    public enum Filter { NEAREST, LINEAR, NEAREST_MIPMAP_NEAREST, LINEAR_MIPMAP_NEAREST, NEAREST_MIPMAP_LINEAR, LINEAR_MIPMAP_LINEAR }
    public TextureMap {
        Objects.requireNonNull(pixels,"pixels"); Objects.requireNonNull(wrapU,"wrapU"); Objects.requireNonNull(wrapV,"wrapV");
        Objects.requireNonNull(minFilter,"minFilter"); Objects.requireNonNull(magFilter,"magFilter");
        if (magFilter != Filter.NEAREST && magFilter != Filter.LINEAR)
            throw new IllegalArgumentException("Magnification filter cannot use mipmaps");
    }
    public TextureMap(TexturePixels pixels) {
        this(pixels,Wrap.REPEAT,Wrap.REPEAT,Filter.LINEAR_MIPMAP_LINEAR,Filter.LINEAR);
    }
}
