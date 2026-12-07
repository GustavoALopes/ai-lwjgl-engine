package dev.aether.render;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.*;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import static org.lwjgl.system.MemoryUtil.*;

/** Decodes to owned CPU bytes with explicit row orientation. No OpenGL calls or retained native storage. */
final class TextureImageDecoder {
    private TextureImageDecoder() { }
    static TexturePixels decode(Path file, boolean flipRows) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        ByteBuffer encoded = memAlloc(bytes.length);
        try { encoded.put(bytes).flip(); return decode(encoded,flipRows); }
        finally { memFree(encoded); }
    }
    static TexturePixels decode(ByteBuffer encoded, boolean flipRows) throws IOException {
        try (var stack = MemoryStack.stackPush()) {
            var width = stack.mallocInt(1); var height = stack.mallocInt(1); var channels = stack.mallocInt(1);
            // Never inherit a global or thread-local flip flag left by another image load.
            STBImage.stbi_set_flip_vertically_on_load_thread(0);
            if (!STBImage.stbi_info_from_memory(encoded,width,height,channels))
                throw new IOException("Invalid texture image: " + STBImage.stbi_failure_reason());
            int count;
            try { count = Math.multiplyExact(Math.multiplyExact(width.get(0),height.get(0)),4); }
            catch (ArithmeticException failure) { throw new IOException("Texture dimensions overflow",failure); }
            ByteBuffer decoded = STBImage.stbi_load_from_memory(encoded,width,height,channels,4);
            if (decoded == null) throw new IOException("Cannot decode texture: " + STBImage.stbi_failure_reason());
            try {
                byte[] rgba = new byte[count]; int stride = width.get(0) * 4;
                for (int y = 0; y < height.get(0); y++) {
                    int sourceY = flipRows ? height.get(0)-1-y : y;
                    decoded.get(sourceY*stride,rgba,y*stride,stride);
                }
                return new TexturePixels(width.get(0),height.get(0),rgba);
            } finally { STBImage.stbi_image_free(decoded); }
        }
    }
}
