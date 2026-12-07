package dev.aether;

import dev.aether.render.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ModelTexturesTest {
    @Test void mapsKeepImmutableCpuPixelsAndSamplerWithoutNativeLibraries() {
        byte[] source = {(byte) 255,0,0,(byte) 255};
        var image = new TexturePixels(1,1,source); source[0] = 0;
        var map = new TextureMap(image); var material = new ModelTextures(map,map,map,.2,.7,1);
        assertTrue(material.textured()); assertFalse(ModelTextures.NONE.textured());
        assertSame(image,material.baseColor().pixels());
        assertEquals(255,Byte.toUnsignedInt(image.rgba()[0]));
        assertEquals(TextureMap.Wrap.REPEAT,map.wrapU()); assertEquals(TextureMap.Filter.LINEAR,map.magFilter());
        assertThrows(IllegalArgumentException.class,() -> new TextureMap(image,TextureMap.Wrap.REPEAT,TextureMap.Wrap.REPEAT,
                TextureMap.Filter.LINEAR,TextureMap.Filter.LINEAR_MIPMAP_LINEAR));
        assertThrows(NullPointerException.class,() -> new TextureMap(null));
    }
    @Test void rejectsInvalidMaterialParameters() {
        for (double invalid : new double[] {-1,1.01,Double.NaN,Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class,() -> new ModelTextures(null,null,null,invalid,1,1));
            assertThrows(IllegalArgumentException.class,() -> new ModelTextures(null,null,null,0,invalid,1));
        }
        assertThrows(IllegalArgumentException.class,() -> new ModelTextures(null,null,null,0,1,-1));
    }
}
