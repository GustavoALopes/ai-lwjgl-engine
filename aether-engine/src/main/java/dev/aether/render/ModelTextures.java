package dev.aether.render;

/** CPU material maps. Base color is sRGB; normals and packed roughness(G)/metallic(B) are linear. */
public record ModelTextures(TextureMap baseColor, TextureMap normal, TextureMap metallicRoughness,
                            double metallicFactor, double roughnessFactor, double normalScale) {
    public static final ModelTextures NONE = new ModelTextures(null,null,null,0,1,1);
    public ModelTextures {
        if (!Double.isFinite(metallicFactor) || metallicFactor < 0 || metallicFactor > 1
                || !Double.isFinite(roughnessFactor) || roughnessFactor < 0 || roughnessFactor > 1
                || !Double.isFinite(normalScale) || normalScale < 0)
            throw new IllegalArgumentException("Invalid metallic/roughness factors or normal scale");
    }
    public boolean textured() { return baseColor != null || normal != null || metallicRoughness != null; }
}
