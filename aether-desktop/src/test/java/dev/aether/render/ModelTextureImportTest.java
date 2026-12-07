package dev.aether.render;

import com.google.gson.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ModelTextureImportTest {
    @TempDir Path directory;
    private static byte[] png(int width, int height, int... argb) throws IOException {
        var image = new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0,0,width,height,argb,0,width);
        var output = new ByteArrayOutputStream(); assertTrue(ImageIO.write(image,"png",output)); return output.toByteArray();
    }
    static Path fixture(Path directory, boolean embedded) throws IOException {
        Path file = AssimpModelLoaderTest.fixture(directory);
        var json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        var source = json.getAsJsonArray("buffers").get(0).getAsJsonObject();
        String oldUri = source.get("uri").getAsString(); byte[] old = Base64.getDecoder().decode(oldUri.substring(oldUri.indexOf(',')+1));
        var binary = ByteBuffer.allocate(236).order(ByteOrder.LITTLE_ENDIAN).put(old);
        for (float value : new float[] {0,0, 1,0, 0,1}) binary.putFloat(value);
        source.addProperty("byteLength",236);
        source.addProperty("uri","data:application/octet-stream;base64,"+Base64.getEncoder().encodeToString(binary.array()));
        json.getAsJsonArray("bufferViews").add(JsonParser.parseString("{\"buffer\":0,\"byteOffset\":212,\"byteLength\":24}"));
        json.getAsJsonArray("accessors").add(JsonParser.parseString("{\"bufferView\":7,\"componentType\":5126,\"count\":3,\"type\":\"VEC2\"}"));
        var primitive = json.getAsJsonArray("meshes").get(0).getAsJsonObject().getAsJsonArray("primitives").get(0).getAsJsonObject();
        primitive.getAsJsonObject("attributes").addProperty("TEXCOORD_0",7); primitive.addProperty("material",0);
        json.add("samplers",JsonParser.parseString("[{\"magFilter\":9728,\"minFilter\":9728,\"wrapS\":33071,\"wrapT\":33648}]"));
        json.add("textures",JsonParser.parseString("[{\"sampler\":0,\"source\":0},{\"sampler\":0,\"source\":1},{\"sampler\":0,\"source\":2}]"));
        json.add("materials",JsonParser.parseString("""
                [{"pbrMetallicRoughness":{"baseColorFactor":[0.5,1,1,1],"baseColorTexture":{"index":0},
                  "metallicRoughnessTexture":{"index":2},"metallicFactor":0.7,"roughnessFactor":0.8},
                  "normalTexture":{"index":1,"scale":0.6}}]
                """));
        var images = new JsonArray();
        byte[][] data = {png(2,2,0xffff0000,0xff00ff00,0xff0000ff,0xffffff00),png(1,1,0xff8080ff),png(1,1,0xff008040)};
        for (int i = 0; i < data.length; i++) {
            var image = new JsonObject();
            String name = "image"+i+".png";
            if (!embedded) Files.write(directory.resolve(name),data[i]);
            image.addProperty("uri",embedded ? "data:image/png;base64,"+Base64.getEncoder().encodeToString(data[i]) : name);
            images.add(image);
        }
        json.add("images",images); return Files.writeString(file,json.toString());
    }

    @Test void importsEmbeddedMapsFactorsSamplersAndOriginalGltfUvOrientationWithoutGl() throws Exception {
        var model = AssimpModelLoader.load(fixture(directory,true));
        var part = model.parts().getFirst(); var maps = part.textures();
        assertNotNull(maps.baseColor()); assertNotNull(maps.normal()); assertNotNull(maps.metallicRoughness());
        assertEquals(.5,part.geometry().color().x(),1e-6);
        assertEquals(.7,maps.metallicFactor(),1e-6); assertEquals(.8,maps.roughnessFactor(),1e-6); assertEquals(.6,maps.normalScale(),1e-6);
        assertEquals(TextureMap.Wrap.CLAMP_TO_EDGE,maps.baseColor().wrapU()); assertEquals(TextureMap.Wrap.MIRRORED_REPEAT,maps.baseColor().wrapV());
        assertEquals(TextureMap.Filter.NEAREST,maps.baseColor().minFilter()); assertEquals(TextureMap.Filter.NEAREST,maps.baseColor().magFilter());
        byte[] colors = maps.baseColor().pixels().rgba();
        assertArrayEquals(new byte[] {(byte) 255,0,0,(byte) 255},Arrays.copyOfRange(colors,0,4));
        assertArrayEquals(new byte[] {0,0,(byte) 255,(byte) 255},Arrays.copyOfRange(colors,8,12));
        assertEquals(128,Byte.toUnsignedInt(maps.normal().pixels().rgba()[0]));
        assertEquals(128,Byte.toUnsignedInt(maps.metallicRoughness().pixels().rgba()[1]));
        assertEquals(64,Byte.toUnsignedInt(maps.metallicRoughness().pixels().rgba()[2]));
        assertEquals(0,part.geometry().vertices()[4],1e-6); assertEquals(1,part.geometry().vertices()[20],1e-6);
    }

    @Test void loadsRelativeExternalImagesAndCopiesThemBeforeFilesAreRemoved() throws Exception {
        var file = fixture(directory,false); var model = AssimpModelLoader.load(file);
        for (int i = 0; i < 3; i++) Files.delete(directory.resolve("image"+i+".png"));
        Files.delete(file);
        assertEquals(16,model.parts().getFirst().textures().baseColor().pixels().rgba().length);
        var missing = fixture(directory,false); Files.delete(directory.resolve("image0.png"));
        assertThrows(IOException.class,() -> AssimpModelLoader.load(missing));
    }

    @Test void rejectsCorruptImagesAndUnsupportedUvSets() throws Exception {
        Path corrupt = fixture(directory,false); Files.writeString(directory.resolve("image0.png"),"broken image");
        assertThrows(IOException.class,() -> AssimpModelLoader.load(corrupt));
        Path file = fixture(directory,true);
        var json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        json.getAsJsonArray("materials").get(0).getAsJsonObject().getAsJsonObject("pbrMetallicRoughness")
                .getAsJsonObject("baseColorTexture").addProperty("texCoord",1);
        Files.writeString(file,json.toString());
        Path invalid = file; assertThrows(IOException.class,() -> AssimpModelLoader.load(invalid));
    }
}
