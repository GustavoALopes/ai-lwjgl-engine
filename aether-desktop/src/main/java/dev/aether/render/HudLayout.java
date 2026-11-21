package dev.aether.render;

import dev.aether.game.GamePresentation.Anchor;
import java.util.Objects;

/** Pure viewport layout in logical pixels; independent of cameras and native code. */
public final class HudLayout {
    private HudLayout() { }

    public record Panel(float x, float y, float width, float height, float scale) { }

    /** Stacked cards ending at 48% of the viewport width, anchored above the bottom edge. */
    public static Panel progressPanel(float viewportWidth, float viewportHeight, int index, int count) {
        if (!Float.isFinite(viewportWidth) || !Float.isFinite(viewportHeight)
                || viewportWidth <= 0 || viewportHeight <= 0 || count < 1 || index < 0 || index >= count)
            throw new IllegalArgumentException("Invalid viewport or progress stack position");
        float scale = Math.min(1, Math.min(viewportWidth / 640, viewportHeight / (144f + count * 99f)));
        float x = 12 * scale, height = 87 * scale, gap = 12 * scale;
        float top = viewportHeight - 12 * scale - count * height - (count - 1) * gap;
        return new Panel(x, top + index * (height + gap), viewportWidth * .48f - x, height, scale);
    }

    public static Panel panel(Anchor anchor, float viewportWidth, float viewportHeight, float contentWidth) {
        Objects.requireNonNull(anchor, "anchor");
        if (!Float.isFinite(viewportWidth) || !Float.isFinite(viewportHeight)
                || !Float.isFinite(contentWidth) || viewportWidth <= 0 || viewportHeight <= 0 || contentWidth < 0)
            throw new IllegalArgumentException("Viewport must be positive and content width nonnegative and finite");
        float width = Math.max(anchor == Anchor.TOP_LEFT ? 75 : 125, contentWidth + 32);
        // Reserve three columns so the edge cards cannot overlap the centered score.
        float scale = Math.min(1, Math.min(viewportWidth / Math.max(423, width * 3 + 48), viewportHeight / 118));
        float x = switch (anchor) {
            case TOP_LEFT -> 12 * scale;
            case TOP_CENTER -> (viewportWidth - width * scale) / 2;
            case TOP_RIGHT -> viewportWidth - (width + 12) * scale;
        };
        return new Panel(x, 12 * scale, width * scale, 96 * scale, scale);
    }
}
