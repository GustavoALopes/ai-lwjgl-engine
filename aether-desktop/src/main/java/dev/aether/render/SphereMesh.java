package dev.aether.render;

/** CPU-only unit sphere centered at the origin, with XYZ/UV vertices. */
final class SphereMesh {
    private SphereMesh() { }

    static float[] vertices(int slices, int stacks) {
        if (slices < 3 || slices > 512 || stacks < 2 || stacks > 512)
            throw new IllegalArgumentException("slices must be within [3, 512] and stacks within [2, 512]");
        float[] result = new float[slices * (stacks - 1) * 6 * 5];
        int offset = 0;
        for (int row = 0; row < stacks; row++) {
            for (int column = 0; column < slices; column++) {
                float u0 = (float) column / slices, u1 = (float) (column + 1) / slices;
                float v0 = (float) row / stacks, v1 = (float) (row + 1) / stacks;
                // Omit collapsed triangles at the poles; all remaining faces point outward.
                if (row > 0) {
                    offset = vertex(result, offset, u0, v0);
                    offset = vertex(result, offset, u1, v0);
                    offset = vertex(result, offset, u0, v1);
                }
                if (row < stacks - 1) {
                    offset = vertex(result, offset, u1, v0);
                    offset = vertex(result, offset, u1, v1);
                    offset = vertex(result, offset, u0, v1);
                }
            }
        }
        return result;
    }

    private static int vertex(float[] result, int offset, float u, float v) {
        double latitude = Math.PI * v, longitude = 2 * Math.PI * u;
        double radius = v == 0 || v == 1 ? 0 : Math.sin(latitude);
        result[offset++] = (float) (radius * Math.cos(longitude));
        result[offset++] = (float) Math.cos(latitude);
        result[offset++] = (float) (radius * Math.sin(longitude));
        result[offset++] = u;
        result[offset++] = v;
        return offset;
    }
}
