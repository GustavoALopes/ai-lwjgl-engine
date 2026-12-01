package dev.aether.game;

import dev.aether.ecs.Component;
import dev.aether.math.Vec3;
import dev.aether.scene.EntitySelector;
import java.util.Objects;

/** Independently visible 2D bubble anchored above an entity. Offset is in world axes/units. */
public record Prompt(EntitySelector anchor, Vec3 offset, String text, boolean visible, Style style) implements Component {
    public enum Style { SPEECH, THOUGHT }

    public Prompt(EntitySelector anchor, Vec3 offset, String text, boolean visible) {
        this(anchor, offset, text, visible, Style.SPEECH);
    }

    public Prompt {
        Objects.requireNonNull(anchor, "anchor");
        Objects.requireNonNull(offset, "offset");
        if (!Double.isFinite(offset.x()) || !Double.isFinite(offset.y()) || !Double.isFinite(offset.z()))
            throw new IllegalArgumentException("Prompt offset must be finite");
        if (text == null || text.isBlank()) throw new IllegalArgumentException("Prompt text must not be blank");
        // Existing scene files omit this field.
        if (style == null) style = Style.SPEECH;
    }

    public Prompt withVisible(boolean value) { return new Prompt(anchor, offset, text, value, style); }
    public Prompt withText(String value) { return new Prompt(anchor, offset, value, visible, style); }
}
