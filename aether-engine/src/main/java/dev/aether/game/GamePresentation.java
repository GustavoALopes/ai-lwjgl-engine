package dev.aether.game;

import dev.aether.ecs.Entity;
import dev.aether.ecs.World;
import dev.aether.math.Vec3;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Immutable game-viewport overlay. Labels use normalized positions; prompts use entity anchors. Colors use 0xRRGGBBAA. */
public record GamePresentation(ViewMode viewMode, List<Label> labels, String controls, List<Stat> stats,
                               List<ProgressBar> progressBars, List<WorldPrompt> prompts) {
    public enum ViewMode { TWO_D, THREE_D }
    public enum Anchor { TOP_LEFT, TOP_CENTER, TOP_RIGHT }
    public enum Icon { NONE, CLOCK }

    /** Compatibility constructor for presentations containing only labels. */
    public GamePresentation(ViewMode viewMode, List<Label> labels, String controls) {
        this(viewMode, labels, controls, List.of());
    }

    public GamePresentation(ViewMode viewMode, List<Label> labels, String controls, List<Stat> stats) {
        this(viewMode, labels, controls, stats, List.of());
    }

    public GamePresentation(ViewMode viewMode, List<Label> labels, String controls, List<Stat> stats,
                            List<ProgressBar> progressBars) {
        this(viewMode, labels, controls, stats, progressBars, List.of());
    }

    public GamePresentation {
        Objects.requireNonNull(viewMode, "viewMode");
        labels = List.copyOf(Objects.requireNonNull(labels, "labels"));
        Objects.requireNonNull(controls, "controls");
        stats = List.copyOf(Objects.requireNonNull(stats, "stats"));
        progressBars = List.copyOf(Objects.requireNonNull(progressBars, "progressBars"));
        prompts = List.copyOf(Objects.requireNonNull(prompts, "prompts"));
    }

    /** Append visible scene prompts without mutating this presentation or advancing the simulation. */
    public GamePresentation withScenePrompts(World world) {
        Objects.requireNonNull(world, "world");
        var result = new ArrayList<>(prompts);
        for (var entry : world.view(Prompt.class).entrySet()) {
            var prompt = entry.getValue();
            double opacity = world.get(entry.getKey(), PromptOpacity.class).map(PromptOpacity::value).orElse(1.0);
            if (prompt.visible() && opacity > 0) prompt.anchor().firstPositioned(world).ifPresent(anchor ->
                    result.add(new WorldPrompt(anchor, prompt.offset(), prompt.text(), prompt.style(),
                            world.get(entry.getKey(), PromptIcons.class).map(PromptIcons::icons).orElse(List.of()), opacity)));
        }
        return new GamePresentation(viewMode, labels, controls, stats, progressBars, result);
    }

    public record WorldPrompt(Entity anchor, Vec3 offset, String text, Prompt.Style style,
                              List<PromptIcons.Icon> icons, double opacity) {
        public WorldPrompt(Entity anchor, Vec3 offset, String text) {
            this(anchor, offset, text, Prompt.Style.SPEECH);
        }
        public WorldPrompt(Entity anchor, Vec3 offset, String text, Prompt.Style style) {
            this(anchor, offset, text, style, List.of());
        }

        public WorldPrompt(Entity anchor, Vec3 offset, String text, Prompt.Style style, List<PromptIcons.Icon> icons) {
            this(anchor, offset, text, style, icons, 1);
        }

        public WorldPrompt {
            Objects.requireNonNull(anchor, "anchor");
            Objects.requireNonNull(offset, "offset");
            Objects.requireNonNull(style, "style");
            icons = List.copyOf(icons);
            if (!Double.isFinite(opacity) || opacity < 0 || opacity > 1)
                throw new IllegalArgumentException("Prompt opacity must be within [0, 1]");
            if (!Double.isFinite(offset.x()) || !Double.isFinite(offset.y()) || !Double.isFinite(offset.z()))
                throw new IllegalArgumentException("Prompt offset must be finite");
            if (text == null || text.isBlank()) throw new IllegalArgumentException("Prompt text must not be blank");
        }
    }

    public static GamePresentation empty() {
        return new GamePresentation(ViewMode.THREE_D, List.of(), "");
    }

    /** Bottom-left stack in list order, top to bottom. Fraction is within [0, 1]. */
    public record ProgressBar(String label, double fraction, int rgba) {
        public ProgressBar {
            Objects.requireNonNull(label, "label");
            if (label.isBlank()) throw new IllegalArgumentException("Progress label must not be blank");
            if (!Double.isFinite(fraction) || fraction < 0 || fraction > 1)
                throw new IllegalArgumentException("Progress fraction must be within [0, 1]");
        }
    }

    /** Display-only values. Simulation rules and mutations belong to the game. */
    public record Stat(Anchor anchor, String label, String value, Icon icon) {
        public Stat(Anchor anchor, String label, String value) {
            this(anchor, label, value, Icon.NONE);
        }

        public Stat {
            Objects.requireNonNull(anchor, "anchor");
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(value, "value");
            Objects.requireNonNull(icon, "icon");
            if (label.isBlank() || value.isBlank())
                throw new IllegalArgumentException("Stat label and value must not be blank");
        }
    }

    public record Label(double x, double y, String text, int rgba) {
        public Label {
            if (!Double.isFinite(x) || !Double.isFinite(y) || x < 0 || x > 1 || y < 0 || y > 1)
                throw new IllegalArgumentException("Label coordinates must be within [0, 1]");
            Objects.requireNonNull(text, "text");
        }
    }
}
