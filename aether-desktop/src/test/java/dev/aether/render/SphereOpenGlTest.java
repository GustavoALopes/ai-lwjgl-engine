package dev.aether.render;

import dev.aether.ecs.World;
import dev.aether.math.Vec3;
import dev.aether.scene.Transform;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.opengl.GL;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.system.MemoryUtil.*;

@EnabledIfSystemProperty(named = "aether.test.opengl", matches = "true")
class SphereOpenGlTest {
    @Test void sphereHasRoundSilhouetteInsteadOfCubeFallback() {
        assertTrue(glfwInit());
        long window = 0;
        try {
            glfwDefaultWindowHints();
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 1);
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
            window = glfwCreateWindow(128, 128, "Sphere test", NULL, NULL);
            assertNotEquals(NULL, window);
            glfwMakeContextCurrent(window);
            GL.createCapabilities();
            try (var world = new World(); var renderer = new OpenGlRenderer(RenderSettings.productionDefaults())) {
                var cat = world.create("Cat");
                world.add(cat, Transform.identity());
                world.add(cat, new Material(new Vec3(1, 1, 0), 1));
                var projection = new Matrix4f().ortho(-2, 2, -2, 2, .1f, 10);
                var view = new Matrix4f().lookAt(0, 0, 4, 0, 0, 0, 0, 1, 0);
                int[] background = pixels(renderer.renderScene(world, 128, 128, projection, view));
                world.add(cat, new MeshRenderer("primitive/sphere", "cat"));
                int[] sphere = pixels(renderer.renderScene(world, 128, 128, projection, view));
                world.add(cat, new MeshRenderer("primitive/cube", "cat"));
                int[] cube = pixels(renderer.renderScene(world, 128, 128, projection, view));
                // (26,26) from center lies outside a radius-32 circle but inside the cube face.
                int corner = 90 * 128 + 90, center = 64 * 128 + 64;
                assertEquals(background[corner], sphere[corner], "Sphere corners must be background");
                assertNotEquals(background[corner], cube[corner], "Control cube must fill the same corner");
                assertNotEquals(background[center], sphere[center], "Sphere must actually draw");
                long area = java.util.stream.IntStream.range(0, sphere.length)
                        .filter(i -> sphere[i] != background[i]).count();
                assertEquals(Math.PI * 32 * 32, area, 100, "Projected sphere must fill a circular silhouette");
                assertEquals(GL_NO_ERROR, glGetError());
            }
        } finally {
            GL.setCapabilities(null);
            if (window != 0) glfwDestroyWindow(window);
            glfwTerminate();
        }
    }

    private int[] pixels(int texture) {
        var buffer = memAlloc(128 * 128 * 4);
        try {
            glBindTexture(GL_TEXTURE_2D, texture);
            glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, buffer);
            int[] result = new int[128 * 128];
            for (int i = 0; i < result.length; i++) result[i] = buffer.getInt(i * 4);
            return result;
        } finally { memFree(buffer); }
    }
}
