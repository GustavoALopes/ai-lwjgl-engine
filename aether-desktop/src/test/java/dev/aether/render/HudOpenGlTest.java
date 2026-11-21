package dev.aether.render;

import dev.aether.ecs.World;
import dev.aether.game.GamePresentation;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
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

/** Opt-in adapter test: mvn test -Daether.test.opengl=true. Normal tests remain headless. */
@EnabledIfSystemProperty(named = "aether.test.opengl", matches = "true")
class HudOpenGlTest {
    @Test void rendersStencilBackedHudAfterPostProcessingAndSurvivesResize() throws Exception {
        assertTrue(glfwInit());
        long window = 0;
        try {
            glfwDefaultWindowHints();
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 1);
            glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE);
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
            window = glfwCreateWindow(920, 600, "HUD test", NULL, NULL);
            assertNotEquals(NULL, window);
            glfwMakeContextCurrent(window);
            GL.createCapabilities();
            var presentation = new GamePresentation(GamePresentation.ViewMode.THREE_D, List.of(), "", List.of(
                    new GamePresentation.Stat(GamePresentation.Anchor.TOP_LEFT, "STAGE", "01"),
                    new GamePresentation.Stat(GamePresentation.Anchor.TOP_CENTER, "SCORE", "1,250"),
                    new GamePresentation.Stat(GamePresentation.Anchor.TOP_RIGHT, "TIME", "02:45", GamePresentation.Icon.CLOCK)),
                    List.of(new GamePresentation.ProgressBar("Study Progress", .65, 0x59C993FF),
                            new GamePresentation.ProgressBar("Neighbor Patience", .38, 0xF2916BFF)));
            // Lower scene exposure also proves that HUD colors bypass tone mapping.
            try (var world = new World(); var renderer = new OpenGlRenderer(new RenderSettings(true, true, true, true, .25))) {
                for (int width : new int[] { 920, 640, 920 }) {
                    int texture = renderer.renderScene(world, width, 600, new Matrix4f(), new Matrix4f(), presentation, 1);
                    var pixels = memAlloc(width * 600 * 4);
                    try {
                        glBindTexture(GL_TEXTURE_2D, texture);
                        glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
                        int corner = ((600 - 20) * width + 20) * 4;
                        assertEquals(54, Byte.toUnsignedInt(pixels.get(corner)), 1);
                        assertEquals(69, Byte.toUnsignedInt(pixels.get(corner + 1)), 1);
                        for (int i = 0; i < 2; i++) {
                            var panel = HudLayout.progressPanel(width, 600, i, 2);
                            int y = (int) (panel.y() + 66 * panel.scale());
                            int filled = ((599 - y) * width + (int) (panel.x() + 30 * panel.scale())) * 4;
                            int empty = ((599 - y) * width + (int) (panel.x() + panel.width() - 30 * panel.scale())) * 4;
                            assertEquals(i == 0 ? 89 : 242, Byte.toUnsignedInt(pixels.get(filled)), 1);
                            assertEquals(23, Byte.toUnsignedInt(pixels.get(empty)), 1);
                        }
                        int stageGlyphs = 0, scoreGlyphs = 0, timerGlyphs = 0, clockPixels = 0;
                        var image = new BufferedImage(width, 600, BufferedImage.TYPE_INT_ARGB);
                        for (int y = 0; y < 600; y++) for (int x = 0; x < width; x++) {
                            int offset = ((599 - y) * width + x) * 4;
                            int r = Byte.toUnsignedInt(pixels.get(offset));
                            int g = Byte.toUnsignedInt(pixels.get(offset + 1));
                            int b = Byte.toUnsignedInt(pixels.get(offset + 2));
                            image.setRGB(x, y, 0xFF000000 | r << 16 | g << 8 | b);
                            if (y < 108 && r > 230 && g > 230 && b > 230) {
                                if (x < 100) stageGlyphs++;
                                else if (x > width - 150) timerGlyphs++;
                                else scoreGlyphs++;
                            }
                            if (x > width - 110 && x < width - 85 && y > 23 && y < 44
                                    && r > 130 && g > 140 && b > 150) clockPixels++;
                        }
                        assertTrue(stageGlyphs > 100, "Stage must render visible glyphs");
                        assertTrue(scoreGlyphs > 100, "Score must render visible glyphs");
                        assertTrue(timerGlyphs > 100, "Timer must render visible glyphs");
                        assertTrue(clockPixels > 10, "Clock icon must render visible strokes");
                        ImageIO.write(image, "png", Path.of("target", "hud-preview.png").toFile());
                    } finally { memFree(pixels); }
                    assertEquals(GL_NO_ERROR, glGetError());
                    renderer.renderScene(world, width, 600, new Matrix4f(), new Matrix4f());
                    assertEquals(GL_NO_ERROR, glGetError());
                }
                int texture = renderer.renderScene(world, 1840, 1200, new Matrix4f(), new Matrix4f(), presentation, 2);
                var pixels = memAlloc(1840 * 1200 * 4);
                try {
                    glBindTexture(GL_TEXTURE_2D, texture);
                    glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
                    assertEquals(54, Byte.toUnsignedInt(pixels.get(((1200 - 40) * 1840 + 40) * 4)), 1);
                    assertEquals(54, Byte.toUnsignedInt(pixels.get(((1200 - 40) * 1840 + 920) * 4)), 1);
                    assertEquals(54, Byte.toUnsignedInt(pixels.get(((1200 - 40) * 1840 + 1800) * 4)), 1);
                    for (int i = 0; i < 2; i++) {
                        var panel = HudLayout.progressPanel(920, 600, i, 2);
                        int x = (int) ((panel.x() + 30 * panel.scale()) * 2);
                        int y = (int) ((panel.y() + 66 * panel.scale()) * 2);
                        assertEquals(i == 0 ? 89 : 242, Byte.toUnsignedInt(pixels.get(((1199 - y) * 1840 + x) * 4)), 1);
                    }
                    assertEquals(GL_NO_ERROR, glGetError());
                } finally { memFree(pixels); }
                var barsOnly = new GamePresentation(GamePresentation.ViewMode.THREE_D, List.of(), "", List.of(),
                        List.of(new GamePresentation.ProgressBar("Empty", 0, 0x59C993FF),
                                new GamePresentation.ProgressBar("Full", 1, 0xF2916BFF)));
                texture = renderer.renderScene(world, 920, 600, new Matrix4f(), new Matrix4f(), barsOnly, 1);
                pixels = memAlloc(920 * 600 * 4);
                try {
                    glBindTexture(GL_TEXTURE_2D, texture);
                    glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
                    for (int i = 0; i < 2; i++) {
                        var panel = HudLayout.progressPanel(920, 600, i, 2);
                        int y = (int) (panel.y() + 66 * panel.scale());
                        for (int x : new int[] { (int) (panel.x() + 30), (int) (panel.x() + panel.width() - 30) })
                            assertEquals(i == 0 ? 23 : 242, Byte.toUnsignedInt(pixels.get(((599 - y) * 920 + x) * 4)), 1);
                    }
                    assertEquals(GL_NO_ERROR, glGetError());
                } finally { memFree(pixels); }
                renderer.close();
                assertThrows(IllegalStateException.class, () -> renderer.renderScene(world, 920, 600,
                        new Matrix4f(), new Matrix4f(), presentation, 1));
            }
            assertEquals(GL_NO_ERROR, glGetError());
        } finally {
            GL.setCapabilities(null);
            if (window != NULL) glfwDestroyWindow(window);
            glfwTerminate();
        }
    }
}
