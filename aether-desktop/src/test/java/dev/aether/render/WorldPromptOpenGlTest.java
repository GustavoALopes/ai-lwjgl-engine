package dev.aether.render;

import dev.aether.ecs.World;
import dev.aether.game.GamePresentation;
import dev.aether.game.Prompt;
import dev.aether.game.PromptIcons;
import dev.aether.game.PromptOpacity;
import dev.aether.math.Vec3;
import dev.aether.scene.EntitySelector;
import dev.aether.scene.Transform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import javax.imageio.ImageIO;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.opengl.GL;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.system.MemoryUtil.*;

@EnabledIfSystemProperty(named = "aether.test.opengl", matches = "true")
class WorldPromptOpenGlTest {
    @Test void promptOnlyOverlayFollowsVisibilityAndSurvivesHighDpiAndResize() throws Exception {
        assertTrue(glfwInit());
        long window = NULL;
        try {
            glfwDefaultWindowHints();
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 1);
            glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE);
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
            window = glfwCreateWindow(800, 600, "Prompt test", NULL, NULL);
            assertNotEquals(NULL, window);
            glfwMakeContextCurrent(window);
            GL.createCapabilities();
            try (var world = new World(); var renderer = new OpenGlRenderer(new RenderSettings(true, true, true, true, .25))) {
                var player = world.create("Player");
                world.add(player, new Transform(Vec3.ZERO, Vec3.ZERO, new Vec3(.18, .25, .18)));
                world.add(player, new MeshRenderer("primitive/cylinder", "player"));
                var entity = world.create("Prompt");
                var prompt = new Prompt(EntitySelector.named("Player"), new Vec3(0, .65, 0), "E", true);
                world.add(entity, prompt);
                var view = new Matrix4f().lookAt(0, 0, 5, 0, 0, 0, 0, 1, 0);
                for (int[] size : new int[][] {{800, 600, 1}, {1600, 1200, 2}, {640, 480, 1}}) {
                    int width = size[0], height = size[1], ratio = size[2];
                    var projection = new Matrix4f().ortho(-2, 2, -1.5f, 1.5f, .1f, 100);
                    var point = WorldPromptLayout.project(world, GamePresentation.empty().withScenePrompts(world).prompts(),
                            projection, view, width / (float) ratio, height / (float) ratio).getFirst();
                    int x = Math.round((point.x() - 18) * ratio), y = Math.round((point.y() - 54) * ratio);
                    int texture = renderer.renderScene(world, width, height, projection, view, GamePresentation.empty(), ratio);
                    var pixels = memAlloc(width * height * 4);
                    try {
                        glBindTexture(GL_TEXTURE_2D, texture);
                        glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
                        int sample = ((height - 1 - y) * width + x) * 4;
                        assertEquals(250, Byte.toUnsignedInt(pixels.get(sample)), 2, "Bubble must bypass tone mapping");
                        assertEquals(245, Byte.toUnsignedInt(pixels.get(sample + 1)), 2);
                        int glyphPixels = 0;
                        for (int py = Math.round((point.y() - 51) * ratio); py < Math.round((point.y() - 32) * ratio); py++)
                            for (int px = Math.round((point.x() - 9) * ratio); px < Math.round((point.x() + 9) * ratio); px++)
                                if (Byte.toUnsignedInt(pixels.get(((height - 1 - py) * width + px) * 4)) < 100) glyphPixels++;
                        assertTrue(glyphPixels > 20, "Key label must render visible glyphs");
                        if (ratio == 1 && width == 800) {
                            var preview = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
                            for (int py = 0; py < height; py++) for (int px = 0; px < width; px++) {
                                int offset = ((height - 1 - py) * width + px) * 4;
                                preview.setRGB(px, py, 0xFF000000 | Byte.toUnsignedInt(pixels.get(offset)) << 16
                                        | Byte.toUnsignedInt(pixels.get(offset + 1)) << 8 | Byte.toUnsignedInt(pixels.get(offset + 2)));
                            }
                            ImageIO.write(preview, "png", Path.of("target", "prompt-preview.png").toFile());
                        }
                        world.add(entity, prompt.withVisible(false));
                        texture = renderer.renderScene(world, width, height, projection, view, GamePresentation.empty(), ratio);
                        glBindTexture(GL_TEXTURE_2D, texture);
                        glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
                        assertTrue(Byte.toUnsignedInt(pixels.get(sample)) < 100, "Hidden prompt must leave no bubble");
                        world.add(entity, new Prompt(prompt.anchor(), prompt.offset(), "Food!", true, Prompt.Style.THOUGHT));
                        texture = renderer.renderScene(world, width, height, projection, view, GamePresentation.empty(), ratio);
                        glBindTexture(GL_TEXTURE_2D, texture);
                        glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
                        int dotX = Math.round((point.x() - 8) * ratio);
                        int dotY = Math.round((point.y() - 12) * ratio);
                        int dot = ((height - 1 - dotY) * width + dotX) * 4;
                        assertEquals(255, Byte.toUnsignedInt(pixels.get(dot + 2)), 2, "Thought trail dot must render");
                        int gapY = Math.round((point.y() - 5) * ratio);
                        int gap = ((height - 1 - gapY) * width + dotX) * 4;
                        assertTrue(Byte.toUnsignedInt(pixels.get(gap + 2)) < 100, "Thought dots must have a gap");
                        world.add(entity, new PromptIcons(List.of(icon("red", 0xFFFF0000), icon("green", 0xFF00FF00))));
                        texture = renderer.renderScene(world, width, height, projection, view, GamePresentation.empty(), ratio);
                        glBindTexture(GL_TEXTURE_2D, texture);
                        glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
                        int iconY = Math.round((point.y() - 45) * ratio);
                        int red = ((height - 1 - iconY) * width + Math.round((point.x() - 20) * ratio)) * 4;
                        int green = ((height - 1 - iconY) * width + Math.round((point.x() + 20) * ratio)) * 4;
                        assertEquals(255, Byte.toUnsignedInt(pixels.get(red)), 2);
                        assertEquals(0, Byte.toUnsignedInt(pixels.get(red + 1)), 2);
                        assertEquals(0, Byte.toUnsignedInt(pixels.get(green)), 2);
                        assertEquals(255, Byte.toUnsignedInt(pixels.get(green + 1)), 2);
                        world.add(entity, new PromptOpacity(.5));
                        texture = renderer.renderScene(world, width, height, projection, view, GamePresentation.empty(), ratio);
                        glBindTexture(GL_TEXTURE_2D, texture);
                        glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
                        int fadedDot = Byte.toUnsignedInt(pixels.get(dot + 2));
                        assertTrue(fadedDot > 100 && fadedDot < 220, "Trail fades with the bubble");
                        assertTrue(Byte.toUnsignedInt(pixels.get(green)) > 30, "The bubble shows through the faded icon");
                        world.remove(entity, PromptOpacity.class);
                        world.remove(entity, PromptIcons.class);
                        world.add(entity, prompt);
                        assertEquals(GL_NO_ERROR, glGetError());
                    } finally { memFree(pixels); }
                }
            }
            assertEquals(GL_NO_ERROR, glGetError());
        } finally {
            GL.setCapabilities(null);
            if (window != NULL) glfwDestroyWindow(window);
            glfwTerminate();
        }
    }

    private static PromptIcons.Icon icon(String name, int argb) throws Exception {
        var image = new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++) image.setRGB(x, y, argb);
        var png = new ByteArrayOutputStream();
        ImageIO.write(image, "png", png);
        return new PromptIcons.Icon(name, Base64.getEncoder().encodeToString(png.toByteArray()));
    }
}
