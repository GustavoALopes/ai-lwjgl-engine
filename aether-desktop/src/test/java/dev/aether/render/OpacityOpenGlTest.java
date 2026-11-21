package dev.aether.render;

import dev.aether.ecs.World;
import dev.aether.math.Vec3;
import dev.aether.scene.Transform;
import java.util.List;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.lwjgl.opengl.GL;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.system.MemoryUtil.*;

@EnabledIfSystemProperty(named = "aether.test.opengl", matches = "true")
class OpacityOpenGlTest {
    @Test void primitiveAndImportedMeshesFadeAndRestoreDepthAndBlendState() {
        assertTrue(glfwInit());
        long window = 0;
        try {
            glfwDefaultWindowHints();
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4); glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 1);
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
            window = glfwCreateWindow(128, 128, "Opacity test", NULL, NULL);
            assertNotEquals(NULL, window);
            glfwMakeContextCurrent(window); GL.createCapabilities();
            try (var world = new World(); var renderer = new OpenGlRenderer(RenderSettings.productionDefaults())) {
                var entity = world.create("Player");
                world.add(entity, Transform.identity());
                world.add(entity, new MeshRenderer("primitive/cylinder", "test"));
                world.add(entity, new Material(new Vec3(1, 0, 0), 0));
                var projection = new Matrix4f().perspective((float) Math.toRadians(55), 1, .1f, 100);
                var view = new Matrix4f().lookAt(0, 0, 4, 0, 0, 0, 0, 1, 0);
                for (boolean imported : new boolean[]{false, true}) {
                    if (imported) world.add(entity, new ModelMesh(List.of(new ModelMesh.Part(new float[]{
                            -1,-1,0, 0,0, 0,0,1, 1,-1,0, 0,0, 0,0,1, 0,1,0, 0,0, 0,0,1
                    }, new Vec3(1, 0, 0)))));
                    world.add(entity, new Opacity(1));
                    int solid = red(renderer.renderScene(world, 128, 128, projection, view));
                    world.add(entity, new Opacity(.5));
                    int halfway = red(renderer.renderScene(world, 128, 128, projection, view));
                    assertFalse(glIsEnabled(GL_BLEND)); assertTrue(glGetBoolean(GL_DEPTH_WRITEMASK));
                    world.add(entity, new Opacity(0));
                    int hidden = red(renderer.renderScene(world, 128, 128, projection, view));
                    assertTrue(solid > halfway && halfway > hidden,
                            "Fade must blend progressively: imported=" + imported + ", solid=" + solid + ", halfway=" + halfway + ", hidden=" + hidden);
                    world.remove(entity, Opacity.class);
                    assertEquals(solid, red(renderer.renderScene(world, 128, 128, projection, view)));
                }
                assertEquals(GL_NO_ERROR, glGetError());
            }
            verifyOrderingAndOcclusion();
        } finally {
            GL.setCapabilities(null);
            if (window != 0) glfwDestroyWindow(window);
            glfwTerminate();
        }
    }

    private void verifyOrderingAndOcclusion() {
        try (var world = new World(); var renderer = new OpenGlRenderer(RenderSettings.productionDefaults())) {
            var near = world.create("Near red (registered first)");
            var far = world.create("Far blue (registered second)");
            var triangle = new ModelMesh(List.of(new ModelMesh.Part(new float[]{
                    -2,-2,0, 0,0, 0,0,1, 2,-2,0, 0,0, 0,0,1, 0,2,0, 0,0, 0,0,1
            }, new Vec3(1, 1, 1))));
            for (var entity : List.of(near, far)) {
                world.add(entity, new MeshRenderer("triangle", "test"));
                world.add(entity, triangle); world.add(entity, new Opacity(.5));
            }
            world.add(near, Transform.identity().withPosition(new Vec3(0, 0, 1)));
            world.add(near, new Material(new Vec3(1, 0, 0), 1));
            world.add(far, Transform.identity());
            world.add(far, new Material(new Vec3(0, 0, 1), 1));
            var projection = new Matrix4f().perspective((float) Math.toRadians(55), 1, .1f, 100);
            var view = new Matrix4f().lookAt(0, 0, 4, 0, 0, 0, 0, 1, 0);
            int forward = red(renderer.renderScene(world, 128, 128, projection, view));
            // Swap depths and colors, keeping the visible scene identical while
            // reversing its registration order. Transparent ordering must match.
            world.add(near, Transform.identity()); world.add(near, new Material(new Vec3(0, 0, 1), 1));
            world.add(far, Transform.identity().withPosition(new Vec3(0, 0, 1)));
            world.add(far, new Material(new Vec3(1, 0, 0), 1));
            assertEquals(forward, red(renderer.renderScene(world, 128, 128, projection, view)));
            // Opaque foreground depth must hide the translucent object behind it.
            world.add(far, new Opacity(1));
            int occluded = red(renderer.renderScene(world, 128, 128, projection, view));
            world.add(near, new Opacity(0));
            assertEquals(occluded, red(renderer.renderScene(world, 128, 128, projection, view)));
            assertEquals(GL_NO_ERROR, glGetError());
        }
    }

    private int red(int texture) {
        var pixels = memAlloc(128 * 128 * 4);
        try {
            glBindTexture(GL_TEXTURE_2D, texture);
            glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
            return Byte.toUnsignedInt(pixels.get((64 * 128 + 64) * 4));
        } finally { memFree(pixels); }
    }
}
