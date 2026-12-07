package dev.aether.render;

import dev.aether.math.Vec3;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import org.lwjgl.assimp.*;
import org.lwjgl.system.MemoryStack;
import static org.lwjgl.assimp.Assimp.*;

/** Import-local caches only. Decoded images are copied before the caller releases the native scene. */
final class AssimpTextureImporter {
    record Surface(Vec3 color, ModelTextures textures) { }
    private final AIScene scene;
    private final Path directory;
    private final boolean gltf;
    private final Map<String,TexturePixels> images = new LinkedHashMap<>();
    private final Map<Integer,Surface> materials = new LinkedHashMap<>();

    AssimpTextureImporter(AIScene scene, Path file, boolean gltf) {
        this.scene = scene; this.directory = file.toAbsolutePath().getParent(); this.gltf = gltf;
    }
    Surface material(int index) throws IOException {
        var cached = materials.get(index); if (cached != null) return cached;
        var material = AIMaterial.create(scene.mMaterials().get(index));
        Vec3 color = new Vec3(.8,.8,.8);
        try (var stack = MemoryStack.stackPush()) {
            var diffuse = AIColor4D.malloc(stack);
            if (aiGetMaterialColor(material,AI_MATKEY_BASE_COLOR,0,0,diffuse) == aiReturn_SUCCESS
                    || aiGetMaterialColor(material,AI_MATKEY_COLOR_DIFFUSE,0,0,diffuse) == aiReturn_SUCCESS)
                color = new Vec3(diffuse.r(),diffuse.g(),diffuse.b());
        }
        int baseType = aiGetMaterialTextureCount(material,aiTextureType_BASE_COLOR) > 0 ? aiTextureType_BASE_COLOR : aiTextureType_DIFFUSE;
        int normalType = aiGetMaterialTextureCount(material,aiTextureType_NORMALS) > 0 ? aiTextureType_NORMALS : aiTextureType_NORMAL_CAMERA;
        var maps = new ModelTextures(map(material,baseType),map(material,normalType),
                gltf ? map(material,AI_MATKEY_GLTF_PBRMETALLICROUGHNESS_METALLICROUGHNESS_TEXTURE) : null,
                number(material,AI_MATKEY_METALLIC_FACTOR,0,gltf ? 1 : 0),
                number(material,AI_MATKEY_ROUGHNESS_FACTOR,0,1),number(material,_AI_MATKEY_GLTF_SCALE_BASE,normalType,1));
        var result = new Surface(color,maps); materials.put(index,result); return result;
    }

    private TextureMap map(AIMaterial material, int type) throws IOException {
        if (aiGetMaterialTextureCount(material,type) == 0) return null;
        try (var stack = MemoryStack.stackPush()) {
            var path = AIString.calloc(stack);
            var mapping = stack.callocInt(1); var uv = stack.callocInt(1); var blend = stack.mallocFloat(1);
            var operation = stack.callocInt(1); var modes = stack.callocInt(3); var flags = stack.callocInt(1);
            if (aiGetMaterialTexture(material,type,0,path,mapping,uv,blend,operation,modes,flags) != aiReturn_SUCCESS)
                throw new IOException("Cannot read material texture slot " + type);
            if (mapping.get(0) != aiTextureMapping_UV || uv.get(0) != 0)
                throw new IOException("Only UV0 texture mapping is supported");
            var transform = AIUVTransform.malloc(stack);
            if (aiGetMaterialUVTransform(material,_AI_MATKEY_UVTRANSFORM_BASE,type,0,transform) == aiReturn_SUCCESS
                    && (Math.abs(transform.mTranslation().x()) > 1e-6 || Math.abs(transform.mTranslation().y()) > 1e-6
                    || Math.abs(transform.mScaling().x()-1) > 1e-6 || Math.abs(transform.mScaling().y()-1) > 1e-6
                    || Math.abs(transform.mRotation()) > 1e-6))
                throw new IOException("Texture UV transforms are not supported");
            String reference = path.dataString();
            TexturePixels pixels = images.get(reference);
            if (pixels == null) { pixels = image(reference); images.put(reference,pixels); }
            return new TextureMap(pixels,wrap(modes.get(0)),wrap(modes.get(1)),
                    filter(integer(material,_AI_MATKEY_GLTF_MAPPINGFILTER_MIN_BASE,type,9987)),
                    filter(integer(material,_AI_MATKEY_GLTF_MAPPINGFILTER_MAG_BASE,type,9729)));
        }
    }

    private TexturePixels image(String reference) throws IOException {
        AITexture embedded = null;
        if (reference.startsWith("*")) {
            int index;
            try { index = Integer.parseInt(reference.substring(1)); }
            catch (NumberFormatException failure) { throw new IOException("Invalid embedded texture reference: " + reference,failure); }
            if (index < 0 || index >= scene.mNumTextures()) throw new IOException("Missing embedded texture: " + reference);
            embedded = AITexture.create(scene.mTextures().get(index));
        } else {
            for (int i = 0; i < scene.mNumTextures(); i++) {
                var candidate = AITexture.create(scene.mTextures().get(i));
                if (candidate.mFilename().dataString().equals(reference)) { embedded = candidate; break; }
            }
        }
        // glTF uses its original top-left UV convention; FlipUVs cancels Assimp's implicit V inversion.
        if (embedded == null) return TextureImageDecoder.decode(directory.resolve(reference.replace('\\','/')).normalize(),!gltf);
        if (embedded.mHeight() == 0) return TextureImageDecoder.decode(embedded.pcDataCompressed(),!gltf);
        int width = embedded.mWidth(), height = embedded.mHeight();
        int count;
        try { count = Math.multiplyExact(Math.multiplyExact(width,height),4); }
        catch (ArithmeticException failure) { throw new IOException("Texture dimensions overflow",failure); }
        byte[] rgba = new byte[count]; var texels = embedded.pcData();
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int sourceY = gltf ? y : height-1-y; var texel = texels.get(sourceY*width+x); int p = (y*width+x)*4;
            rgba[p] = texel.r(); rgba[p+1] = texel.g(); rgba[p+2] = texel.b(); rgba[p+3] = texel.a();
        }
        return new TexturePixels(width,height,rgba);
    }
    private static double number(AIMaterial material, String key, int semantic, double fallback) {
        float[] value = new float[1]; int[] count = {1};
        return aiGetMaterialFloatArray(material,key,semantic,0,value,count) == aiReturn_SUCCESS ? value[0] : fallback;
    }
    private static int integer(AIMaterial material, String key, int semantic, int fallback) {
        int[] value = new int[1]; int[] count = {1};
        return aiGetMaterialIntegerArray(material,key,semantic,0,value,count) == aiReturn_SUCCESS ? value[0] : fallback;
    }
    private static TextureMap.Wrap wrap(int mode) throws IOException {
        return switch (mode) {
            case aiTextureMapMode_Wrap -> TextureMap.Wrap.REPEAT;
            case aiTextureMapMode_Clamp -> TextureMap.Wrap.CLAMP_TO_EDGE;
            case aiTextureMapMode_Mirror -> TextureMap.Wrap.MIRRORED_REPEAT;
            default -> throw new IOException("Unsupported texture wrap mode: " + mode);
        };
    }
    private static TextureMap.Filter filter(int filter) throws IOException {
        return switch (filter) {
            case 9728 -> TextureMap.Filter.NEAREST; case 9729 -> TextureMap.Filter.LINEAR;
            case 9984 -> TextureMap.Filter.NEAREST_MIPMAP_NEAREST; case 9985 -> TextureMap.Filter.LINEAR_MIPMAP_NEAREST;
            case 9986 -> TextureMap.Filter.NEAREST_MIPMAP_LINEAR; case 9987 -> TextureMap.Filter.LINEAR_MIPMAP_LINEAR;
            default -> throw new IOException("Unsupported texture filter: " + filter);
        };
    }
}
