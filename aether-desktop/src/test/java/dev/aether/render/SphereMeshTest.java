package dev.aether.render;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SphereMeshTest {
    @Test void generatesUnitSphereWithOutwardNondegenerateFacesAndValidUvs() {
        for (int[] resolution : new int[][]{{3, 2}, {48, 24}}) {
            float[] vertices = SphereMesh.vertices(resolution[0], resolution[1]);
            assertEquals(resolution[0] * (resolution[1] - 1) * 6 * 5, vertices.length);
            for (int i = 0; i < vertices.length; i += 5) {
                assertEquals(1, vertices[i] * vertices[i] + vertices[i + 1] * vertices[i + 1]
                        + vertices[i + 2] * vertices[i + 2], 1e-6);
                assertTrue(vertices[i + 3] >= 0 && vertices[i + 3] <= 1);
                assertTrue(vertices[i + 4] >= 0 && vertices[i + 4] <= 1);
            }
            for (int i = 0; i < vertices.length; i += 15) {
                double ax = vertices[i + 5] - vertices[i], ay = vertices[i + 6] - vertices[i + 1],
                        az = vertices[i + 7] - vertices[i + 2];
                double bx = vertices[i + 10] - vertices[i], by = vertices[i + 11] - vertices[i + 1],
                        bz = vertices[i + 12] - vertices[i + 2];
                double nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
                assertTrue(nx * vertices[i] + ny * vertices[i + 1] + nz * vertices[i + 2] > 0,
                        "Every triangle must have area and face outward");
            }
        }
    }

    @Test void validatesResolutionAndReturnsIndependentArrays() {
        assertThrows(IllegalArgumentException.class, () -> SphereMesh.vertices(2, 24));
        assertThrows(IllegalArgumentException.class, () -> SphereMesh.vertices(513, 24));
        assertThrows(IllegalArgumentException.class, () -> SphereMesh.vertices(48, 1));
        assertThrows(IllegalArgumentException.class, () -> SphereMesh.vertices(48, 513));
        float[] first = SphereMesh.vertices(3, 2);
        first[0] = 99;
        assertNotEquals(99, SphereMesh.vertices(3, 2)[0]);
    }
}
