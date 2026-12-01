package dev.aether.game;

import dev.aether.ecs.Component;
import java.util.List;
import java.util.Objects;

/** Optional PNG artwork for a prompt, in left-to-right display order. */
public record PromptIcons(List<Icon> icons) implements Component {
    public static final PromptIcons NONE = new PromptIcons(List.of());

    public PromptIcons { icons = List.copyOf(icons); }

    public record Icon(String name, String pngBase64) {
        public Icon {
            if (Objects.requireNonNull(name, "name").isBlank()
                    || Objects.requireNonNull(pngBase64, "pngBase64").isBlank())
                throw new IllegalArgumentException("Icon name and image must be provided");
        }
    }
}
