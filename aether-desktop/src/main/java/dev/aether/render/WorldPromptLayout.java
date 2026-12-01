package dev.aether.render;

import dev.aether.ecs.World;
import dev.aether.game.GamePresentation;
import dev.aether.game.Prompt;
import dev.aether.game.PromptIcons;
import dev.aether.scene.Transform;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** CPU-only projection into logical viewport pixels, with top-left origin. */
public final class WorldPromptLayout {
    private WorldPromptLayout() { }
    public record Bubble(float x, float y, String text, Prompt.Style style, List<PromptIcons.Icon> icons, float opacity) {
        public Bubble(float x, float y, String text) { this(x, y, text, Prompt.Style.SPEECH); }
        public Bubble(float x, float y, String text, Prompt.Style style) { this(x, y, text, style, List.of(), 1); }
        public Bubble(float x, float y, String text, Prompt.Style style, List<PromptIcons.Icon> icons) {
            this(x, y, text, style, icons, 1);
        }
        public Bubble { icons = List.copyOf(icons); }
    }

    public static List<Bubble> project(World world, List<GamePresentation.WorldPrompt> prompts,
                                       Matrix4f projection, Matrix4f view, float width, float height) {
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(prompts, "prompts");
        if (!Float.isFinite(width) || !Float.isFinite(height) || width <= 0 || height <= 0)
            throw new IllegalArgumentException("Viewport dimensions must be positive and finite");
        Matrix4f matrix = new Matrix4f(Objects.requireNonNull(projection, "projection"))
                .mul(Objects.requireNonNull(view, "view"));
        var result = new ArrayList<Bubble>();
        for (var prompt : prompts) {
            if (prompt.opacity() == 0 || !world.exists(prompt.anchor())) continue;
            var transform = world.get(prompt.anchor(), Transform.class).orElse(null);
            if (transform == null) continue;
            var position = transform.position().add(prompt.offset());
            var clip = matrix.transform(new Vector4f((float) position.x(), (float) position.y(), (float) position.z(), 1));
            if (!Float.isFinite(clip.x) || !Float.isFinite(clip.y) || !Float.isFinite(clip.z)
                    || !Float.isFinite(clip.w) || clip.w <= 0
                    || Math.abs(clip.x) > clip.w || Math.abs(clip.y) > clip.w || Math.abs(clip.z) > clip.w) continue;
            result.add(new Bubble((clip.x / clip.w + 1) * width / 2, (1 - clip.y / clip.w) * height / 2,
                    prompt.text(), prompt.style(), prompt.icons(), (float) prompt.opacity()));
        }
        return List.copyOf(result);
    }
}
