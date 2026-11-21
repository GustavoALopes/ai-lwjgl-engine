package dev.aether.render;

import dev.aether.game.GamePresentation;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Objects;
import java.util.Locale;
import org.lwjgl.nanovg.NVGColor;
import org.lwjgl.system.MemoryStack;
import static org.lwjgl.nanovg.NanoVG.*;
import static org.lwjgl.nanovg.NanoVGGL3.*;
import static org.lwjgl.system.MemoryUtil.*;

/** Desktop-only HUD adapter. Create, draw and close on the active render-context thread. */
final class NanoVgHudRenderer implements AutoCloseable {
    private long context;
    private ByteBuffer fontData;

    void render(GamePresentation presentation, float width, float height, float pixelRatio) {
        render(presentation, width, height, pixelRatio, java.util.List.of());
    }

    void render(GamePresentation presentation, float width, float height, float pixelRatio,
                java.util.List<WorldPromptLayout.Bubble> prompts) {
        Objects.requireNonNull(presentation, "presentation");
        if (presentation.stats().isEmpty() && presentation.progressBars().isEmpty() && prompts.isEmpty()) return;
        if (context == 0) init();
        nvgBeginFrame(context, width, height, pixelRatio);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            NVGColor color = NVGColor.malloc(stack);
            nvgFontFace(context, "hud");
            nvgTextAlign(context, NVG_ALIGN_CENTER | NVG_ALIGN_MIDDLE);
            for (var stat : presentation.stats()) {
                nvgFontSize(context, 36);
                float valueWidth = nvgTextBounds(context, 0, 0, stat.value(), (float[]) null);
                nvgFontSize(context, 12);
                float labelWidth = nvgTextBounds(context, 0, 0, stat.label(), (float[]) null);
                boolean clock = stat.icon() == GamePresentation.Icon.CLOCK;
                if (clock) labelWidth += 24;
                var panel = HudLayout.panel(stat.anchor(), width, height, Math.max(valueWidth, labelWidth));
                float scale = panel.scale(), center = panel.x() + panel.width() / 2;
                nvgBeginPath(context);
                nvgRoundedRect(context, panel.x(), panel.y(), panel.width(), panel.height(), 12 * scale);
                nvgFillColor(context, nvgRGBA((byte) 54, (byte) 69, (byte) 86, (byte) 255, color));
                nvgFill(context);
                nvgFontSize(context, 12 * scale);
                nvgFillColor(context, nvgRGBA((byte) 190, (byte) 203, (byte) 220, (byte) 255, color));
                float labelY = panel.y() + 22 * scale;
                if (clock) {
                    // Center the icon and label as one group; no symbol-font dependency.
                    float iconX = center - labelWidth * scale / 2 + 7 * scale;
                    nvgBeginPath(context);
                    nvgCircle(context, iconX, labelY, 7 * scale);
                    nvgStrokeWidth(context, 1.5f * scale);
                    nvgStrokeColor(context, color);
                    nvgStroke(context);
                    nvgBeginPath(context);
                    nvgMoveTo(context, iconX, labelY - 4 * scale);
                    nvgLineTo(context, iconX, labelY);
                    nvgLineTo(context, iconX + 3 * scale, labelY);
                    nvgStroke(context);
                }
                nvgText(context, center + (clock ? 12 * scale : 0), labelY, stat.label());
                nvgFontSize(context, 36 * scale);
                nvgFillColor(context, nvgRGBA((byte) 255, (byte) 255, (byte) 255, (byte) 255, color));
                nvgText(context, center, panel.y() + 65 * scale, stat.value());
            }
            for (int i = 0; i < presentation.progressBars().size(); i++) {
                var bar = presentation.progressBars().get(i);
                var panel = HudLayout.progressPanel(width, height, i, presentation.progressBars().size());
                float scale = panel.scale(), inset = 12 * scale;
                nvgBeginPath(context);
                nvgRoundedRect(context, panel.x(), panel.y(), panel.width(), panel.height(), 12 * scale);
                nvgFillColor(context, nvgRGBA((byte) 54, (byte) 69, (byte) 86, (byte) 255, color));
                nvgFill(context);
                nvgFontSize(context, 12 * scale);
                nvgTextAlign(context, NVG_ALIGN_LEFT | NVG_ALIGN_MIDDLE);
                nvgFillColor(context, nvgRGBA((byte) 255, (byte) 255, (byte) 255, (byte) 255, color));
                // Clip unusually long labels before the reserved percentage area.
                nvgSave(context);
                nvgScissor(context, panel.x() + inset, panel.y(), Math.max(0, panel.width() - 72 * scale), panel.height());
                nvgText(context, panel.x() + inset, panel.y() + 30 * scale, bar.label());
                nvgRestore(context);
                nvgTextAlign(context, NVG_ALIGN_RIGHT | NVG_ALIGN_MIDDLE);
                nvgFillColor(context, progressColor(bar.rgba(), color));
                nvgText(context, panel.x() + panel.width() - inset, panel.y() + 30 * scale,
                        String.format(Locale.ROOT, "%d%%", Math.round(bar.fraction() * 100)));
                float trackX = panel.x() + inset, trackY = panel.y() + 58 * scale;
                float trackWidth = panel.width() - 2 * inset, trackHeight = 17 * scale;
                nvgBeginPath(context);
                nvgRoundedRect(context, trackX, trackY, trackWidth, trackHeight, trackHeight / 2);
                nvgFillColor(context, nvgRGBA((byte) 23, (byte) 33, (byte) 44, (byte) 255, color));
                nvgFill(context);
                if (bar.fraction() > 0) {
                    nvgBeginPath(context);
                    nvgRoundedRect(context, trackX, trackY, trackWidth * (float) bar.fraction(), trackHeight, trackHeight / 2);
                    nvgFillColor(context, progressColor(bar.rgba(), color));
                    nvgFill(context);
                }
            }
            nvgTextAlign(context, NVG_ALIGN_CENTER | NVG_ALIGN_MIDDLE);
            for (var prompt : prompts) {
                nvgFontSize(context, 28);
                float bubbleWidth = Math.max(58, Math.min(width - 8, nvgTextBounds(context, 0, 0, prompt.text(), (float[]) null) + 30));
                float x = prompt.x() - bubbleWidth / 2, y = prompt.y() - 68;
                nvgBeginPath(context);
                nvgRoundedRect(context, x, y, bubbleWidth, 52, 14);
                nvgFillColor(context, nvgRGBA((byte) 250, (byte) 245, (byte) 229, (byte) 255, color));
                nvgFill(context);
                nvgStrokeWidth(context, 3);
                nvgStrokeColor(context, nvgRGBA((byte) 70, (byte) 65, (byte) 61, (byte) 255, color));
                nvgStroke(context);
                nvgBeginPath(context);
                nvgMoveTo(context, prompt.x() - 9, prompt.y() - 18);
                nvgLineTo(context, prompt.x(), prompt.y() - 3);
                nvgLineTo(context, prompt.x() + 9, prompt.y() - 18);
                nvgClosePath(context);
                nvgFillColor(context, nvgRGBA((byte) 250, (byte) 245, (byte) 229, (byte) 255, color));
                nvgFill(context);
                nvgBeginPath(context);
                nvgMoveTo(context, prompt.x() - 9, prompt.y() - 17);
                nvgLineTo(context, prompt.x(), prompt.y() - 2);
                nvgLineTo(context, prompt.x() + 9, prompt.y() - 17);
                nvgStroke(context);
                nvgSave(context);
                nvgScissor(context, x + 8, y + 3, Math.max(0, bubbleWidth - 16), 46);
                nvgFillColor(context, nvgRGBA((byte) 50, (byte) 46, (byte) 43, (byte) 255, color));
                nvgText(context, prompt.x(), y + 26, prompt.text());
                nvgRestore(context);
            }
            nvgEndFrame(context);
        } catch (RuntimeException | Error failure) {
            nvgCancelFrame(context);
            throw failure;
        }
    }

    private static NVGColor progressColor(int rgba, NVGColor color) {
        return nvgRGBA((byte) (rgba >>> 24), (byte) (rgba >>> 16), (byte) (rgba >>> 8), (byte) rgba, color);
    }

    private void init() {
        context = nvgCreate(NVG_ANTIALIAS | NVG_STENCIL_STROKES);
        if (context == NULL) throw new IllegalStateException("Unable to create NanoVG HUD context");
        try (var stream = NanoVgHudRenderer.class.getResourceAsStream("/fonts/NotoSans.ttf")) {
            if (stream == null) throw new IllegalStateException("Missing bundled HUD font");
            byte[] bytes = stream.readAllBytes();
            fontData = memAlloc(bytes.length).put(bytes).flip();
            if (nvgCreateFontMem(context, "hud", fontData, false) == -1)
                throw new IllegalStateException("Unable to load HUD font");
        } catch (IOException | RuntimeException | Error failure) {
            close();
            throw new IllegalStateException("Unable to initialize HUD", failure);
        }
    }

    @Override public void close() {
        if (context != NULL) nvgDelete(context);
        context = NULL;
        if (fontData != null) memFree(fontData);
        fontData = null;
    }
}
