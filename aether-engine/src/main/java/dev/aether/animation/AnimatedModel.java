package dev.aether.animation;

import dev.aether.ecs.Component;
import dev.aether.render.ModelMesh;
import dev.aether.render.ModelTextures;
import dev.aether.math.Vec3;
import java.util.*;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Shared immutable CPU asset. Nodes are in parent-before-child order; offsets belong to each mesh binding. */
public final class AnimatedModel implements Component {
    private final List<Node> nodes;
    private final List<Part> parts;
    private final Map<String, AnimationClip> clips;
    private final Matrix4f rootInverse;
    private final AnimationPose bindPose;
    private final Bounds bindBounds;

    public AnimatedModel(List<Node> nodes, List<Part> parts, List<AnimationClip> clips) {
        this.nodes = List.copyOf(nodes);
        this.parts = List.copyOf(parts);
        if (nodes.isEmpty() || parts.isEmpty()) throw new IllegalArgumentException("Model requires nodes and geometry");
        for (int i = 0; i < this.nodes.size(); i++) {
            int parent = this.nodes.get(i).parent();
            if (i == 0 ? parent != -1 : parent < 0 || parent >= i) throw new IllegalArgumentException("Invalid node hierarchy");
        }
        for (var part : this.parts) {
            if (part.meshNode() >= nodes.size()) throw new IllegalArgumentException("Unknown mesh node");
            for (var joint : part.joints()) if (joint.node() >= nodes.size()) throw new IllegalArgumentException("Unknown joint node");
        }
        var byName = new LinkedHashMap<String, AnimationClip>();
        for (var clip : clips) {
            if (byName.putIfAbsent(clip.name(), clip) != null) throw new IllegalArgumentException("Duplicate clip name: " + clip.name());
            for (var track : clip.tracks()) {
                if (track.node() >= nodes.size()) throw new IllegalArgumentException("Unknown animated node");
                decompose(this.nodes.get(track.node()).bindTransform(), new Vector3f(), new Quaternionf(), new Vector3f());
            }
        }
        this.clips = Collections.unmodifiableMap(byName);
        rootInverse = this.nodes.getFirst().bindTransform().invert();
        requireMatrix(rootInverse);
        bindPose = new Animator(this).pose();
        bindBounds = calculateBindBounds();
    }

    public List<Node> nodes() { return nodes; }
    public List<Part> parts() { return parts; }
    public Map<String, AnimationClip> clips() { return clips; }
    public AnimationPose bindPose() { return bindPose; }
    public Bounds bindBounds() { return bindBounds; }
    Matrix4f rootInverse() { return new Matrix4f(rootInverse); }

    public record Bounds(Vec3 minimum, Vec3 maximum) {
        public Bounds {
            Objects.requireNonNull(minimum, "minimum"); Objects.requireNonNull(maximum, "maximum");
            for (var value : List.of(minimum, maximum))
                if (!Double.isFinite(value.x()) || !Double.isFinite(value.y()) || !Double.isFinite(value.z()))
                    throw new IllegalArgumentException("Non-finite model bounds");
            if (minimum.x() > maximum.x() || minimum.y() > maximum.y() || minimum.z() > maximum.z())
                throw new IllegalArgumentException("Invalid model bounds");
        }
    }

    private Bounds calculateBindBounds() {
        var min = new Vector3f(Float.POSITIVE_INFINITY);
        var max = new Vector3f(Float.NEGATIVE_INFINITY);
        var matrix = new Matrix4f(); var point = new Vector3f(); var result = new Vector3f();
        for (int p = 0; p < parts.size(); p++) {
            var part = parts.get(p);
            float[] vertices = part.geometry().vertices(), weights = part.weights(), palette = bindPose.palette(p);
            int[] ids = part.jointIds();
            for (int v = 0; v < part.geometry().vertexCount(); v++) {
                result.zero();
                for (int k = 0; k < 4; k++) {
                    int influence = v * 4 + k;
                    if (weights[influence] == 0) continue;
                    matrix.set(palette, ids[influence] * 16);
                    matrix.transformPosition(point.set(vertices[v * 8], vertices[v * 8 + 1], vertices[v * 8 + 2]));
                    result.fma(weights[influence], point);
                }
                min.min(result); max.max(result);
            }
        }
        return new Bounds(new Vec3(min.x,min.y,min.z), new Vec3(max.x,max.y,max.z));
    }

    static void requireMatrix(Matrix4f matrix) {
        Objects.requireNonNull(matrix, "matrix");
        for (float value : matrix.get(new float[16]))
            if (!Float.isFinite(value)) throw new IllegalArgumentException("Non-finite matrix");
        if (!matrix.isAffine()) throw new IllegalArgumentException("Expected affine transform");
    }

    /** Preserve reflection in signed scale; reject shear/singular animated bind transforms rather than corrupting poses. */
    static void decompose(Matrix4f matrix, Vector3f translation, Quaternionf rotation, Vector3f scale) {
        matrix.getTranslation(translation); matrix.getScale(scale);
        if (!(scale.x > 0 && scale.y > 0 && scale.z > 0))
            throw new IllegalArgumentException("Animated bind transform must have non-zero scale");
        if (matrix.determinant3x3() < 0) scale.x = -scale.x;
        new Matrix4f(matrix).scale(1 / scale.x, 1 / scale.y, 1 / scale.z).getNormalizedRotation(rotation).normalize();
        var reconstructed = new Matrix4f().translationRotateScale(translation, rotation, scale);
        float magnitude = 1;
        for (float value : matrix.get(new float[16])) magnitude = Math.max(magnitude, Math.abs(value));
        if (!matrix.equals(reconstructed, magnitude * 1e-5f))
            throw new IllegalArgumentException("Animated bind transform must be representable as translation/rotation/scale");
    }

    public record Node(String name, int parent, Matrix4f bindTransform) {
        public Node {
            Objects.requireNonNull(name, "name");
            requireMatrix(bindTransform);
            bindTransform = new Matrix4f(bindTransform);
        }
        @Override public Matrix4f bindTransform() { return new Matrix4f(bindTransform); }
    }

    public record Joint(int node, Matrix4f inverseBind) {
        public Joint {
            if (node < 0) throw new IllegalArgumentException("Negative joint node");
            requireMatrix(inverseBind);
            inverseBind = new Matrix4f(inverseBind);
        }
        @Override public Matrix4f inverseBind() { return new Matrix4f(inverseBind); }
    }

    /** Four influences per expanded vertex. The last palette entry is the rigid mesh-node transform. */
    public record Part(ModelMesh.Part geometry, int meshNode, List<Joint> joints, int[] jointIds, float[] weights,
                       ModelTextures textures) {
        public Part(ModelMesh.Part geometry, int meshNode, List<Joint> joints, int[] jointIds, float[] weights) {
            this(geometry,meshNode,joints,jointIds,weights,ModelTextures.NONE);
        }
        public Part {
            Objects.requireNonNull(geometry, "geometry");
            Objects.requireNonNull(textures, "textures");
            if (meshNode < 0) throw new IllegalArgumentException("Negative mesh node");
            joints = List.copyOf(joints);
            jointIds = jointIds.clone(); weights = weights.clone();
            if (jointIds.length != geometry.vertexCount() * 4 || weights.length != jointIds.length)
                throw new IllegalArgumentException("Expected four influences per vertex");
            for (int v = 0; v < weights.length; v += 4) {
                double sum = 0;
                for (int k = v; k < v + 4; k++) {
                    if (jointIds[k] < 0 || jointIds[k] > joints.size() || !Float.isFinite(weights[k]) || weights[k] < 0)
                        throw new IllegalArgumentException("Invalid joint influence");
                    sum += weights[k];
                }
                if (sum == 0) { jointIds[v] = joints.size(); weights[v] = 1; }
                else for (int k = v; k < v + 4; k++) weights[k] = (float) (weights[k] / sum);
            }
        }
        @Override public int[] jointIds() { return jointIds.clone(); }
        @Override public float[] weights() { return weights.clone(); }
        public int paletteSize() { return joints.size() + 1; }
    }
}
