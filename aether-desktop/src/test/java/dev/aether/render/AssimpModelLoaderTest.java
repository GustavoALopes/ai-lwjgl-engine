package dev.aether.render;

import dev.aether.animation.*;
import com.google.gson.*;
import java.io.IOException;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class AssimpModelLoaderTest {
    @TempDir Path directory;

    /** Small self-contained skin with a transformed root and a helper node that has no bone weights. */
    static Path fixture(Path directory) throws IOException {
        var binary = ByteBuffer.allocate(256).order(ByteOrder.LITTLE_ENDIAN);
        for (float value : new float[] {-.5f,-.5f,0, .5f,-.5f,0, 0,.5f,0}) binary.putFloat(value); // 0..35
        binary.putShort((short) 0).putShort((short) 1).putShort((short) 2).putShort((short) 0); // 36..43, padding
        for (int i = 0; i < 12; i++) binary.putShort((short) 0); // 44..67
        for (int i = 0; i < 12; i++) binary.putFloat(i % 4 == 0 ? 1 : 0); // 68..115
        for (float value : new Matrix4f().translation(0,-3,0).get(new float[16])) binary.putFloat(value); // 116..179
        binary.putFloat(0).putFloat(2); // 180..187
        for (float value : new float[] {0,1,0, 2,1,0}) binary.putFloat(value); // 188..211
        String encoded = Base64.getEncoder().encodeToString(Arrays.copyOf(binary.array(), binary.position()));
        String json = """
                {
                  "asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],
                  "nodes":[{"name":"Root","translation":[10,0,0],"children":[1,3]},
                    {"name":"Helper","translation":[0,1,0],"children":[2]},
                    {"name":"Joint","translation":[0,2,0]}, {"name":"Mesh","mesh":0,"skin":0}],
                  "skins":[{"inverseBindMatrices":4,"joints":[2],"skeleton":1}],
                  "meshes":[{"primitives":[{"attributes":{"POSITION":0,"JOINTS_0":2,"WEIGHTS_0":3},"indices":1}]}],
                  "animations":[{"name":"Move","samplers":[{"input":5,"output":6,"interpolation":"LINEAR"}],
                    "channels":[{"sampler":0,"target":{"node":1,"path":"translation"}}]}],
                  "buffers":[{"byteLength":212,"uri":"data:application/octet-stream;base64,%s"}],
                  "bufferViews":[{"buffer":0,"byteOffset":0,"byteLength":36},
                    {"buffer":0,"byteOffset":36,"byteLength":6},{"buffer":0,"byteOffset":44,"byteLength":24},
                    {"buffer":0,"byteOffset":68,"byteLength":48},{"buffer":0,"byteOffset":116,"byteLength":64},
                    {"buffer":0,"byteOffset":180,"byteLength":8},{"buffer":0,"byteOffset":188,"byteLength":24}],
                  "accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3","min":[-0.5,-0.5,0],"max":[0.5,0.5,0]},
                    {"bufferView":1,"componentType":5123,"count":3,"type":"SCALAR"},
                    {"bufferView":2,"componentType":5123,"count":3,"type":"VEC4"},
                    {"bufferView":3,"componentType":5126,"count":3,"type":"VEC4"},
                    {"bufferView":4,"componentType":5126,"count":1,"type":"MAT4"},
                    {"bufferView":5,"componentType":5126,"count":2,"type":"SCALAR","min":[0],"max":[2]},
                    {"bufferView":6,"componentType":5126,"count":2,"type":"VEC3"}]
                }
                """.formatted(encoded);
        return Files.writeString(directory.resolve("skin.gltf"), json);
    }

    @Test void importsHierarchySkinOffsetsAndSecondsWithoutRenderContext() throws Exception {
        Path file = fixture(directory);
        var result = AssimpModelLoader.loadWithReport(file);
        var model = result.model();
        assertTrue(result.warnings().isEmpty());
        assertEquals(4, model.nodes().size()); assertEquals(1, model.parts().size());
        assertEquals(1, model.parts().getFirst().joints().size());
        assertEquals(3, model.parts().getFirst().geometry().vertexCount());
        assertEquals(2, model.clips().get("Move").duration(), 1e-6);
        var animator = new Animator(model);
        assertTrue(new Matrix4f().equals(new Matrix4f().set(animator.pose().palette(0)), 1e-5f));
        animator.play("Move", PlaybackMode.ONCE); animator.seek(1);
        assertEquals(1, animator.pose().palette(0)[12], 1e-5);
        assertEquals(0, animator.pose().palette(0)[13], 1e-5);
        Files.delete(file); // The model must remain valid after the native scene and source are gone.
        animator.seek(2); assertEquals(2, animator.pose().palette(0)[12], 1e-5);
        for (float value : model.parts().getFirst().geometry().vertices()) assertTrue(Float.isFinite(value));
    }

    @Test void repeatedImportsDoNotRetainNativeSceneAndRejectBadFiles() throws Exception {
        Path file = fixture(directory);
        for (int i = 0; i < 10; i++) assertEquals(1, AssimpModelLoader.load(file).clips().size());
        assertThrows(NullPointerException.class, () -> AssimpModelLoader.load(null));
        assertThrows(IOException.class, () -> AssimpModelLoader.load(directory.resolve("missing.glb")));
        Path malformed = Files.writeString(directory.resolve("invalid.glb"), "not a model");
        assertThrows(IOException.class, () -> AssimpModelLoader.load(malformed));
    }

    @Test void rejectsUnsupportedSourceInterpolationBeforeAssimpCanFlattenIt() throws Exception {
        Path file = fixture(directory);
        String linear = Files.readString(file);
        Files.writeString(file, linear.replace("LINEAR", "STEP"));
        assertThrows(IOException.class, () -> AssimpModelLoader.load(file));
        Files.writeString(file, linear);
        assertEquals(1, AssimpModelLoader.load(file).clips().size());
    }

    @Test void retainsStrongestFourInfluencesAndReportsTruncation() throws Exception {
        Path file = fixture(directory);
        var json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        var nodes = json.getAsJsonArray("nodes");
        var rootChildren = nodes.get(0).getAsJsonObject().getAsJsonArray("children");
        for (int i = 0; i < 4; i++) {
            var node = new JsonObject(); node.addProperty("name", "Extra" + i);
            node.add("translation", JsonParser.parseString("[0,3,0]")); nodes.add(node); rootChildren.add(4 + i);
        }
        json.getAsJsonArray("skins").get(0).getAsJsonObject().add("joints", JsonParser.parseString("[2,4,5,6,7]"));
        var source = json.getAsJsonArray("buffers").get(0).getAsJsonObject();
        String uri = source.get("uri").getAsString();
        byte[] old = Base64.getDecoder().decode(uri.substring(uri.indexOf(',') + 1));
        var binary = ByteBuffer.allocate(676).order(ByteOrder.LITTLE_ENDIAN).put(old);
        for (int v = 0; v < 3; v++) for (short j = 0; j < 4; j++) binary.putShort(j);
        for (int v = 0; v < 3; v++) for (float weight : new float[] {.1f,.2f,.3f,.4f}) binary.putFloat(weight);
        for (int v = 0; v < 3; v++) binary.putShort((short) 4).putShort((short) 0).putShort((short) 0).putShort((short) 0);
        for (int v = 0; v < 3; v++) binary.putFloat(.5f).putFloat(0).putFloat(0).putFloat(0);
        for (int j = 0; j < 5; j++) for (float value : new Matrix4f().translation(0,-3,0).get(new float[16])) binary.putFloat(value);
        assertEquals(676,binary.position());
        source.addProperty("uri", "data:application/octet-stream;base64," + Base64.getEncoder().encodeToString(binary.array()));
        source.addProperty("byteLength",676);
        var views = json.getAsJsonArray("bufferViews");
        views.get(2).getAsJsonObject().addProperty("byteOffset",212);
        views.get(3).getAsJsonObject().addProperty("byteOffset",236);
        views.get(4).getAsJsonObject().addProperty("byteOffset",356);
        views.get(4).getAsJsonObject().addProperty("byteLength",320);
        views.add(JsonParser.parseString("{\"buffer\":0,\"byteOffset\":284,\"byteLength\":24}"));
        views.add(JsonParser.parseString("{\"buffer\":0,\"byteOffset\":308,\"byteLength\":48}"));
        var accessors = json.getAsJsonArray("accessors"); accessors.get(4).getAsJsonObject().addProperty("count",5);
        accessors.add(JsonParser.parseString("{\"bufferView\":7,\"componentType\":5123,\"count\":3,\"type\":\"VEC4\"}"));
        accessors.add(JsonParser.parseString("{\"bufferView\":8,\"componentType\":5126,\"count\":3,\"type\":\"VEC4\"}"));
        var attributes = json.getAsJsonArray("meshes").get(0).getAsJsonObject().getAsJsonArray("primitives")
                .get(0).getAsJsonObject().getAsJsonObject("attributes");
        attributes.addProperty("JOINTS_1",7); attributes.addProperty("WEIGHTS_1",8);
        Files.writeString(file,json.toString());
        var report = AssimpModelLoader.loadWithReport(file);
        assertEquals(1,report.warnings().size()); assertTrue(report.warnings().getFirst().contains("3 vertices"));
        var part = report.model().parts().getFirst();
        for (int v = 0; v < 3; v++) {
            for (int k = 0; k < 4; k++) {
                assertEquals(4-k,part.jointIds()[v*4+k]);
                assertEquals((.5-.1*k)/1.4,part.weights()[v*4+k],1e-6);
            }
        }
    }

    @Test void importsAndSamplesAllSixClipsInLocalGirlAssetWhenAvailable() throws Exception {
        Path asset = Path.of("../examples/my-devilish-cat/assets/animations/Meshy_AI_Stylized_Girl_Rigged_20261202_animate.glb");
        assumeTrue(Files.isRegularFile(asset), "Optional local example asset is not present");
        var model = AssimpModelLoader.load(asset);
        assertEquals(Set.of("Running", "Walking", "All_Night_Dance", "Backflip_inplace", "Walking_Woman", "air_squat"), model.clips().keySet());
        assertEquals(24, model.parts().getFirst().joints().size());
        var maps = model.parts().getFirst().textures();
        assertNotNull(maps.baseColor()); assertNotNull(maps.normal()); assertNotNull(maps.metallicRoughness());
        assertTrue(maps.baseColor().pixels().width() > 0);
        assertEquals(.6333333, model.clips().get("Running").duration(), 1e-5);
        var animator = new Animator(model);
        for (var clip : model.clips().values()) {
            animator.play(clip.name(), PlaybackMode.ONCE);
            float[] start = animator.pose().palette(0);
            animator.seek(clip.duration() * .5);
            float[] middle = animator.pose().palette(0);
            assertFalse(Arrays.equals(start, middle), clip.name() + " must move");
            for (float value : middle) assertTrue(Float.isFinite(value), clip.name());
            animator.seek(clip.duration()); assertTrue(animator.finished());
        }
    }
}
