package dev.aether.render;

import dev.aether.animation.*;
import dev.aether.demo.AnimationViewer;
import dev.aether.ecs.World;
import dev.aether.math.Vec3;
import dev.aether.scene.Transform;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.opengl.GL;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL21.GL_SRGB8_ALPHA8;
import static org.lwjgl.system.MemoryUtil.*;

@EnabledIfSystemProperty(named="aether.test.opengl",matches="true")
class ModelTextureOpenGlTest {
    @TempDir Path directory;
    @Test void shadesMapsWithCorrectUvAndColorSpaceAndReleasesSharedTextures() throws Exception {
        var model = AssimpModelLoader.load(ModelTextureImportTest.fixture(directory,true));
        assertTrue(glfwInit()); long window = 0;
        try {
            glfwDefaultWindowHints(); glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,4); glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,1);
            glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE);
            window = glfwCreateWindow(128,128,"Texture test",NULL,NULL);
            assertNotEquals(NULL,window); glfwMakeContextCurrent(window); GL.createCapabilities();
            int oversized = glGetInteger(GL_MAX_TEXTURE_SIZE) + 1;
            var tooWide = new TextureMap(new TexturePixels(oversized,1,new byte[oversized*4]));
            assertThrows(IllegalArgumentException.class,() -> Texture2D.fromPixels(tooWide,false));
            try (var color = Texture2D.fromPixels(model.parts().getFirst().textures().baseColor(),true);
                 var linear = Texture2D.fromPixels(model.parts().getFirst().textures().normal(),false)) {
                glBindTexture(GL_TEXTURE_2D,color.id()); assertEquals(GL_SRGB8_ALPHA8,glGetTexLevelParameteri(GL_TEXTURE_2D,0,GL_TEXTURE_INTERNAL_FORMAT));
                glBindTexture(GL_TEXTURE_2D,linear.id()); assertEquals(GL_RGBA8,glGetTexLevelParameteri(GL_TEXTURE_2D,0,GL_TEXTURE_INTERNAL_FORMAT));
                int id = linear.id(); linear.close(); linear.close(); assertFalse(glIsTexture(id));
                assertThrows(IllegalStateException.class,linear::id);
            }
            Set<Integer> finalTextures;
            try (var world = new World(); var other = new World();
                 var renderer = new OpenGlRenderer(new RenderSettings(true,false,false,false,1))) {
                var entity = world.create("textured"); world.add(entity,model); world.add(entity,Transform.identity());
                world.add(entity,new MeshRenderer("skin","imported"));
                byte[] original = draw(renderer,world);
                dominant(original,43,42,0); dominant(original,76,42,1); dominant(original,62,83,2);
                var maps = model.parts().getFirst().textures();
                var normal = new TextureMap(new TexturePixels(1,1,new byte[] {(byte) 255,(byte) 128,(byte) 128,(byte) 255}));
                world.add(entity,withMaps(model,new ModelTextures(maps.baseColor(),normal,maps.metallicRoughness(),maps.metallicFactor(),maps.roughnessFactor(),1)));
                assertFalse(Arrays.equals(original,draw(renderer,world)),"Normal map must affect surface lighting");
                var packed = new TextureMap(new TexturePixels(1,1,new byte[] {0,20,(byte) 255,(byte) 255}));
                world.add(entity,withMaps(model,new ModelTextures(maps.baseColor(),maps.normal(),packed,1,1,1)));
                assertFalse(Arrays.equals(original,draw(renderer,world)),"Roughness(G) and metallic(B) must affect lighting");
                world.add(entity,model); draw(renderer,world);
                Set<Integer> handles = textureIds(renderer); assertEquals(3,handles.size());
                var second = world.create("shared"); world.add(second,model); world.add(second,Transform.identity());
                world.add(second,new MeshRenderer("skin","imported")); draw(renderer,world);
                assertEquals(handles,textureIds(renderer),"Instances must share GPU textures");
                world.destroy(second); draw(renderer,world); for (int id : handles) assertTrue(glIsTexture(id));

                world.remove(entity,AnimatedModel.class);
                var geometry = new ModelMesh.Part(model.parts().getFirst().geometry().vertices(),new Vec3(.7,.7,.7));
                world.add(entity,new ModelMesh(List.of(geometry)));
                byte[] plain = draw(renderer,world); int center = (64*128+64)*4;
                assertEquals(Byte.toUnsignedInt(plain[center]),Byte.toUnsignedInt(plain[center+1]),2);
                assertEquals(Byte.toUnsignedInt(plain[center]),Byte.toUnsignedInt(plain[center+2]),2);
                for (int id : handles) assertFalse(glIsTexture(id),"Removing last textured model must release all maps");
                world.remove(entity,ModelMesh.class); world.add(entity,model); draw(renderer,world);
                handles = textureIds(renderer); renderer.releaseImportedModels();
                for (int id : handles) assertFalse(glIsTexture(id),"Project release must delete textures");
                draw(renderer,world); handles = textureIds(renderer); draw(renderer,other);
                for (int id : handles) assertFalse(glIsTexture(id),"World switch must delete textures");
                draw(renderer,world); finalTextures = textureIds(renderer);
                assertEquals(GL_NO_ERROR,glGetError());
            }
            for (int id : finalTextures) assertFalse(glIsTexture(id),"Renderer close must delete textures");
            Path girlFile = Path.of("../examples/my-devilish-cat/assets/animations/Meshy_AI_Stylized_Girl_Rigged_20261202_animate.glb");
            if (Boolean.getBoolean("aether.test.captureTextures") && Files.isRegularFile(girlFile)) {
                var girl = AssimpModelLoader.load(girlFile);
                try (var world = AnimationViewer.createWorld(girl); var renderer = new OpenGlRenderer(RenderSettings.productionDefaults())) {
                    var animator = world.view(Animator.class).values().iterator().next();
                    animator.play("Running",PlaybackMode.LOOP); animator.seek(.2);
                    int texture = renderer.renderScene(world,512,512,new Matrix4f().perspective((float) Math.toRadians(45),1,.1f,100),
                            new Matrix4f().lookAt(0,1.3f,4.5f,0,1,0,0,1,0));
                    savePreview(texture,512,Path.of("target/textured-player.png"));
                    assertEquals(3,textureIds(renderer).size());
                }
            }
            assertEquals(GL_NO_ERROR,glGetError());
        } finally { GL.setCapabilities(null); if (window != 0) glfwDestroyWindow(window); glfwTerminate(); }
    }
    private static AnimatedModel withMaps(AnimatedModel source, ModelTextures maps) {
        var part = source.parts().getFirst();
        return new AnimatedModel(source.nodes(),List.of(new AnimatedModel.Part(part.geometry(),part.meshNode(),part.joints(),part.jointIds(),part.weights(),maps)),
                List.copyOf(source.clips().values()));
    }
    private static byte[] draw(OpenGlRenderer renderer, World world) {
        int texture = renderer.renderScene(world,128,128,new Matrix4f(),new Matrix4f());
        var buffer = memAlloc(128*128*4);
        try { glBindTexture(GL_TEXTURE_2D,texture); glGetTexImage(GL_TEXTURE_2D,0,GL_RGBA,GL_UNSIGNED_BYTE,buffer);
            byte[] data = new byte[buffer.remaining()]; buffer.get(data); return data;
        } finally { memFree(buffer); }
    }
    private static void dominant(byte[] data, int x, int y, int channel) {
        int pixel = (y*128+x)*4;
        for (int c = 0; c < 3; c++) if (c != channel)
            assertTrue(Byte.toUnsignedInt(data[pixel+channel]) > Byte.toUnsignedInt(data[pixel+c])+20,"Texture orientation/color at " + x + "," + y);
    }
    private static Set<Integer> textureIds(OpenGlRenderer renderer) throws Exception {
        // Inspect ownership, rather than assuming anything about OpenGL's allocation of object names.
        var field = OpenGlRenderer.class.getDeclaredField("materialTextures"); field.setAccessible(true);
        var result = new HashSet<Integer>();
        for (var texture : ((Map<?,?>) field.get(renderer)).values()) result.add(((Texture2D) texture).id());
        return result;
    }
    private static void savePreview(int texture, int size, Path path) throws Exception {
        var buffer = memAlloc(size*size*4);
        try {
            glBindTexture(GL_TEXTURE_2D,texture); glGetTexImage(GL_TEXTURE_2D,0,GL_RGBA,GL_UNSIGNED_BYTE,buffer);
            var image = new BufferedImage(size,size,BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) {
                int p = (y*size+x)*4;
                image.setRGB(x,size-1-y,(Byte.toUnsignedInt(buffer.get(p))<<16)|(Byte.toUnsignedInt(buffer.get(p+1))<<8)|Byte.toUnsignedInt(buffer.get(p+2)));
            }
            assertTrue(ImageIO.write(image,"png",path.toFile()));
        } finally { memFree(buffer); }
    }
}
