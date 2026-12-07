package dev.aether;

import dev.aether.math.Vec3;
import dev.aether.render.MeshTransform;
import dev.aether.scene.Transform;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MeshTransformTest {
    @Test void acceptsImmutableLocalGeometryTransformAndRejectsInvalidNumbers() {
        var transform = Transform.identity().withPosition(new Vec3(0,-1,0)).withScale(new Vec3(2,2,2));
        assertEquals(transform,new MeshTransform(transform).local());
        assertThrows(NullPointerException.class,() -> new MeshTransform(null));
        assertThrows(IllegalArgumentException.class,() -> new MeshTransform(transform.withPosition(new Vec3(Double.NaN,0,0))));
        assertThrows(IllegalArgumentException.class,() -> new MeshTransform(transform.withScale(new Vec3(1,Double.POSITIVE_INFINITY,1))));
    }
}
