package dev.aether.render;

import dev.aether.animation.*;
import dev.aether.demo.AnimationViewer;
import dev.aether.ecs.World;
import dev.aether.scene.Transform;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.Arrays;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.opengl.GL;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL30.*;
import static org.lwjgl.opengl.GL31.*;
import static org.lwjgl.system.MemoryUtil.*;

/** Real shader execution, per-instance palettes, static-path regression, and explicit GPU cleanup. */
@EnabledIfSystemProperty(named = "aether.test.opengl", matches = "true")
class SkinnedModelOpenGlTest {
    @TempDir Path directory;

    @Test void deformsVerticesWithoutAdvancingTimeAndReleasesSharedGeometryAndPalette() throws Exception {
        var model = AssimpModelLoader.load(AssimpModelLoaderTest.fixture(directory));
        assertTrue(glfwInit());
        long window = 0;
        try {
            glfwDefaultWindowHints(); glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4); glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 1);
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
            window = glfwCreateWindow(128,128,"Skinning test",NULL,NULL);
            assertNotEquals(NULL, window); glfwMakeContextCurrent(window); GL.createCapabilities();
            int palette;
            try (var world = new World(); var other = new World(); var renderer = new OpenGlRenderer(RenderSettings.productionDefaults())) {
                var entity = world.create("skin");
                var animator = new Animator(model); animator.play("Move", PlaybackMode.ONCE);
                world.add(entity, model); world.add(entity, animator); world.add(entity, Transform.identity());
                world.add(entity, new MeshRenderer("skin", "imported"));
                var projection = new Matrix4f(); var view = new Matrix4f();
                int texture = renderer.renderScene(world,128,128,projection,view);
                int weightBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
                palette = glGetInteger(GL_UNIFORM_BUFFER_BINDING);
                assertTrue(glIsBuffer(weightBuffer)); assertTrue(glIsBuffer(palette));
                byte[] bindPixels = pixels(texture);
                world.add(entity,new MeshTransform(Transform.identity().withPosition(new dev.aether.math.Vec3(.75,0,0))));
                byte[] offsetPixels = pixels(renderer.renderScene(world,128,128,projection,view));
                assertFalse(Arrays.equals(bindPixels,offsetPixels),"Local mesh placement must affect skinned geometry");
                assertEquals(Transform.identity(),world.get(entity,Transform.class).orElseThrow(),"Geometry fit cannot change the collision transform");
                assertEquals(0,animator.time());
                world.remove(entity,MeshTransform.class);
                animator.seek(.75);
                texture = renderer.renderScene(world,128,128,projection,view);
                assertEquals(.75, animator.time());
                byte[] movedPixels = pixels(texture);
                assertFalse(Arrays.equals(bindPixels, movedPixels), "The skinning shader must deform the triangle");
                int center = (64 * 128 + 64) * 4;
                assertTrue(Byte.toUnsignedInt(bindPixels[center]) > Byte.toUnsignedInt(movedPixels[center]) + 50);
                assertArrayEquals(movedPixels, pixels(renderer.renderScene(world,128,128,projection,view)), "Rendering cannot advance animation");

                var second = world.create("shared skin");
                world.add(second, model); world.add(second, Transform.identity());
                world.add(second, new MeshRenderer("skin", "imported")); // No Animator displays the bind pose.
                texture = renderer.renderScene(world,128,128,projection,view);
                assertTrue(Byte.toUnsignedInt(pixels(texture)[center]) > Byte.toUnsignedInt(movedPixels[center]) + 50,
                        "Shared geometry must receive each instance's own palette");
                world.destroy(entity); renderer.renderScene(world,128,128,projection,view);
                assertTrue(glIsBuffer(weightBuffer));
                world.destroy(second); renderer.renderScene(world,128,128,projection,view);
                assertFalse(glIsBuffer(weightBuffer), "Last instance deletion releases weights");

                var primitive = world.create("primitive"); world.add(primitive, Transform.identity());
                world.add(primitive, new MeshRenderer("primitive/cube", "pbr/metallic-blue"));
                renderer.renderScene(world,128,128,projection,view);
                assertEquals(GL_NO_ERROR, glGetError(), "Static geometry remains valid after skinning");
                world.add(primitive, model);
                renderer.renderScene(world,128,128,projection,view);
                weightBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
                renderer.renderScene(other,128,128,projection,view);
                assertFalse(glIsBuffer(weightBuffer), "World switch releases skin geometry");
                renderer.renderScene(world,128,128,projection,view);
                weightBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
                renderer.releaseImportedModels(); assertFalse(glIsBuffer(weightBuffer));
                assertEquals(GL_NO_ERROR, glGetError());
            }
            assertFalse(glIsBuffer(palette), "Renderer close releases the uniform buffer");
            assertEquals(GL_NO_ERROR, glGetError());
            Path asset = Path.of("../examples/my-devilish-cat/assets/animations/Meshy_AI_Stylized_Girl_Rigged_20261202_animate.glb");
            if (Files.isRegularFile(asset)) {
                var girl = AssimpModelLoader.load(asset);
                try (var world = AnimationViewer.createWorld(girl); var renderer = new OpenGlRenderer(RenderSettings.productionDefaults())) {
                    var animator = world.view(Animator.class).values().iterator().next();
                    var projection = new Matrix4f().perspective((float) Math.toRadians(45),1,.1f,100);
                    var view = new Matrix4f().lookAt(0,1.3f,4.5f, 0,1,0, 0,1,0);
                    for (String clip : girl.clips().keySet()) {
                        animator.play(clip, PlaybackMode.ONCE);
                        byte[] start = pixels(renderer.renderScene(world,128,128,projection,view));
                        animator.seek(girl.clips().get(clip).duration() * .5);
                        byte[] middle = pixels(renderer.renderScene(world,128,128,projection,view));
                        assertFalse(Arrays.equals(start,middle), clip + " must visibly animate in the viewer");
                        assertEquals(GL_NO_ERROR, glGetError(), clip);
                    }
                }
            }
        } finally {
            GL.setCapabilities(null); if (window != 0) glfwDestroyWindow(window); glfwTerminate();
        }
    }

    private static byte[] pixels(int texture) {
        var buffer = memAlloc(128 * 128 * 4);
        try {
            glBindTexture(GL_TEXTURE_2D, texture); glGetTexImage(GL_TEXTURE_2D,0,GL_RGBA,GL_UNSIGNED_BYTE,buffer);
            byte[] result = new byte[buffer.remaining()]; buffer.get(result); return result;
        } finally { memFree(buffer); }
    }
}
