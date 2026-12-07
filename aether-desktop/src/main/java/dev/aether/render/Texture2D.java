package dev.aether.render;

import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.io.IOException;
import java.util.Objects;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE;
import static org.lwjgl.opengl.GL14.GL_MIRRORED_REPEAT;
import static org.lwjgl.opengl.GL21.GL_SRGB8_ALPHA8;
import static org.lwjgl.opengl.GL30.glGenerateMipmap;
import static org.lwjgl.system.MemoryUtil.*;

/**
 * OpenGL RGBA texture. Construct and close only while its owning context is
 * current.
 */
public final class Texture2D implements AutoCloseable {
    private final int id;
    private boolean closed;

    private Texture2D(TexturePixels pixels) {
        this(new TextureMap(pixels),false);
    }

    private Texture2D(TextureMap map, boolean srgb) {
        Objects.requireNonNull(map,"map");
        TexturePixels pixels = map.pixels();
        int maximum = glGetInteger(GL_MAX_TEXTURE_SIZE);
        if (pixels.width() > maximum || pixels.height() > maximum)
            throw new IllegalArgumentException("Texture exceeds the render context's maximum dimensions");
        byte[] rgba = pixels.rgba();
        id = glGenTextures();
        try {
            glBindTexture(GL_TEXTURE_2D, id);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, filter(map.minFilter()));
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, filter(map.magFilter()));
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, wrap(map.wrapU()));
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, wrap(map.wrapV()));
            ByteBuffer data = memAlloc(rgba.length);
            try {
                data.put(rgba).flip();
                glTexImage2D(GL_TEXTURE_2D, 0, srgb ? GL_SRGB8_ALPHA8 : GL_RGBA8, pixels.width(), pixels.height(), 0, GL_RGBA, GL_UNSIGNED_BYTE, data);
                glGenerateMipmap(GL_TEXTURE_2D);
            } finally { memFree(data); }
        } catch (RuntimeException | Error failure) { glDeleteTextures(id); throw failure; }
    }

    public static Texture2D fromPixels(TextureMap map, boolean srgb) { return new Texture2D(map,srgb); }

    private static int wrap(TextureMap.Wrap value) {
        return switch (value) {
            case REPEAT -> GL_REPEAT; case CLAMP_TO_EDGE -> GL_CLAMP_TO_EDGE; case MIRRORED_REPEAT -> GL_MIRRORED_REPEAT;
        };
    }
    private static int filter(TextureMap.Filter value) {
        return switch (value) {
            case NEAREST -> GL_NEAREST; case LINEAR -> GL_LINEAR;
            case NEAREST_MIPMAP_NEAREST -> GL_NEAREST_MIPMAP_NEAREST; case LINEAR_MIPMAP_NEAREST -> GL_LINEAR_MIPMAP_NEAREST;
            case NEAREST_MIPMAP_LINEAR -> GL_NEAREST_MIPMAP_LINEAR; case LINEAR_MIPMAP_LINEAR -> GL_LINEAR_MIPMAP_LINEAR;
        };
    }

    public static Texture2D checkerboard() {
        return new Texture2D(TexturePixels.checkerboard(128, 0xE8EEF8FF, 0x536579FF));
    }

    public static Texture2D fromFile(Path file) {
        try { return new Texture2D(TextureImageDecoder.decode(Objects.requireNonNull(file,"file"),true)); }
        catch (IOException failure) { throw new IllegalArgumentException("Unable to load texture " + file,failure); }
    }

    public int id() {
        if (closed) throw new IllegalStateException("Texture is closed");
        return id;
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        glDeleteTextures(id);
    }
}
