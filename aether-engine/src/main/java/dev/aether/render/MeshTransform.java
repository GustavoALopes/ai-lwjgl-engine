package dev.aether.render;

import dev.aether.ecs.Component;
import dev.aether.math.Vec3;
import dev.aether.scene.Transform;
import java.util.Objects;

/** Local geometry adjustment after the entity transform, independent of collision and interaction bounds. */
public record MeshTransform(Transform local) implements Component {
    public MeshTransform {
        Objects.requireNonNull(local, "local");
        for (Vec3 value : new Vec3[] {local.position(), local.rotationDegrees(), local.scale()})
            if (!Double.isFinite(value.x()) || !Double.isFinite(value.y()) || !Double.isFinite(value.z()))
                throw new IllegalArgumentException("Mesh transform must be finite");
    }
}
