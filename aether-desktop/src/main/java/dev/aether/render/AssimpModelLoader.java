package dev.aether.render;

import dev.aether.animation.*;
import com.google.gson.*;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.joml.Matrix4f;
import org.lwjgl.assimp.*;
import static org.lwjgl.assimp.Assimp.*;

/** CPU-only skeletal import. Nothing returned references Assimp's temporary native scene. */
public final class AssimpModelLoader {
    private AssimpModelLoader() { }

    public record ImportResult(AnimatedModel model, List<String> warnings) {
        public ImportResult {
            Objects.requireNonNull(model, "model"); warnings = List.copyOf(warnings);
        }
    }

    public static AnimatedModel load(Path file) throws IOException {
        var result = loadWithReport(file);
        for (String warning : result.warnings())
            System.getLogger(AssimpModelLoader.class.getName()).log(System.Logger.Level.WARNING, warning);
        return result.model();
    }

    public static ImportResult loadWithReport(Path file) throws IOException {
        Objects.requireNonNull(file, "file");
        if (!Files.isRegularFile(file)) throw new IOException("Model does not exist: " + file);
        validateGltfInterpolation(file);
        String extension = file.getFileName().toString().toLowerCase(Locale.ROOT);
        boolean gltf = extension.endsWith(".gltf") || extension.endsWith(".glb");
        AIScene scene = aiImportFile(file.toAbsolutePath().toString(),
                aiProcess_Triangulate | aiProcess_GenSmoothNormals | aiProcess_ValidateDataStructure
                        | (gltf ? aiProcess_FlipUVs : 0));
        if (scene == null) throw new IOException("Cannot import " + file.getFileName() + ": " + aiGetErrorString());
        try {
            if (scene.mRootNode() == null) throw new IOException("Model has no root node");
            var nodes = new ArrayList<AnimatedModel.Node>();
            var indices = new LinkedHashMap<String, Integer>();
            var meshes = new ArrayList<MeshInstance>();
            copyNodes(scene.mRootNode(), -1, nodes, indices, meshes);
            var warnings = new ArrayList<String>();
            var textureImporter = new AssimpTextureImporter(scene,file,gltf);
            var parts = new ArrayList<AnimatedModel.Part>();
            for (var instance : meshes) {
                AIMesh mesh = AIMesh.create(scene.mMeshes().get(instance.mesh()));
                if (mesh.mNumAnimMeshes() != 0) throw new IOException("Morph targets are not supported");
                parts.add(copyMesh(mesh, instance.node(), indices, warnings,textureImporter));
            }
            var clips = new ArrayList<AnimationClip>();
            for (int i = 0; i < scene.mNumAnimations(); i++) {
                var animation = AIAnimation.create(scene.mAnimations().get(i));
                if (animation.mNumMeshChannels() != 0 || animation.mNumMorphMeshChannels() != 0)
                    throw new IOException("Only node/skeletal animation is supported");
                double rate = animation.mTicksPerSecond();
                if (rate == 0) {
                    rate = 1;
                    warnings.add("Clip " + i + " has no tick rate; interpreting ticks as seconds");
                }
                if (!Double.isFinite(rate) || rate <= 0) throw new IOException("Invalid animation tick rate");
                var tracks = new ArrayList<AnimationClip.NodeTrack>();
                for (int c = 0; c < animation.mNumChannels(); c++) {
                    var channel = AINodeAnim.create(animation.mChannels().get(c));
                    int node = resolve(indices, channel.mNodeName().dataString());
                    tracks.add(new AnimationClip.NodeTrack(node,
                            vectors(channel.mPositionKeys(), rate), rotations(channel.mRotationKeys(), rate),
                            vectors(channel.mScalingKeys(), rate)));
                }
                String name = animation.mName().dataString();
                if (name.isBlank()) name = "Animation_" + i;
                clips.add(new AnimationClip(name, animation.mDuration() / rate, tracks));
            }
            if (parts.isEmpty()) throw new IOException("Model contains no meshes");
            return new ImportResult(new AnimatedModel(nodes, parts, clips), warnings);
        } catch (IllegalArgumentException | ArithmeticException failure) {
            throw new IOException("Invalid animated model " + file.getFileName() + ": " + failure.getMessage(), failure);
        } finally {
            aiReleaseImport(scene);
        }
    }

    private record MeshInstance(int mesh, int node) { }
    private record Influence(int joint, float weight) { }

    /** Assimp's glTF importer can flatten STEP/CUBICSPLINE into ordinary keys, losing source semantics. */
    private static void validateGltfInterpolation(Path file) throws IOException {
        String suffix = file.getFileName().toString().toLowerCase(Locale.ROOT);
        JsonObject document;
        try {
            if (suffix.endsWith(".gltf")) {
                try (var reader = Files.newBufferedReader(file)) { document = JsonParser.parseReader(reader).getAsJsonObject(); }
            } else if (suffix.endsWith(".glb")) {
                try (var input = new DataInputStream(Files.newInputStream(file))) {
                    int magic = input.readInt();
                    int version = Integer.reverseBytes(input.readInt());
                    long total = Integer.toUnsignedLong(Integer.reverseBytes(input.readInt()));
                    int length = Integer.reverseBytes(input.readInt());
                    int type = input.readInt();
                    if (magic != 0x676c5446 || version != 2 || total != Files.size(file) || type != 0x4a534f4e
                            || length <= 0 || length > total - 20 || length > 64 * 1024 * 1024)
                        throw new IOException("Invalid GLB header or oversized JSON chunk");
                    byte[] json = input.readNBytes(length);
                    if (json.length != length) throw new IOException("Truncated GLB JSON chunk");
                    document = JsonParser.parseString(new String(json, StandardCharsets.UTF_8)).getAsJsonObject();
                }
            } else return;
            if (!document.has("animations")) return;
            for (var animation : document.getAsJsonArray("animations")) {
                var samplers = animation.getAsJsonObject().getAsJsonArray("samplers");
                if (samplers == null) throw new IOException("glTF animation has no samplers");
                for (var sampler : samplers) {
                    var value = sampler.getAsJsonObject().get("interpolation");
                    if (value != null && !value.getAsString().equals("LINEAR"))
                        throw new IOException("Only LINEAR glTF animation interpolation is supported: " + value.getAsString());
                }
            }
        } catch (JsonParseException | IllegalStateException | UnsupportedOperationException failure) {
            throw new IOException("Invalid glTF animation metadata", failure);
        }
    }

    private static void copyNodes(AINode node, int parent, List<AnimatedModel.Node> nodes,
                                  Map<String, Integer> indices, List<MeshInstance> meshes) throws IOException {
        int index = nodes.size();
        String name = node.mName().dataString();
        if (indices.putIfAbsent(name, index) != null) throw new IOException("Ambiguous node name: " + name);
        nodes.add(new AnimatedModel.Node(name, parent, matrix(node.mTransformation())));
        for (int m = 0; m < node.mNumMeshes(); m++) meshes.add(new MeshInstance(node.mMeshes().get(m), index));
        for (int c = 0; c < node.mNumChildren(); c++)
            copyNodes(AINode.create(node.mChildren().get(c)), index, nodes, indices, meshes);
    }

    private static int resolve(Map<String, Integer> nodes, String name) throws IOException {
        var index = nodes.get(name);
        if (index == null) throw new IOException("Unknown bone/animation node: " + name);
        return index;
    }

    private static AnimatedModel.Part copyMesh(AIMesh mesh, int meshNode,
                                                Map<String, Integer> nodes, List<String> warnings,
                                                AssimpTextureImporter textureImporter) throws IOException {
        var joints = new ArrayList<AnimatedModel.Joint>();
        var influences = new ArrayList<List<Influence>>(mesh.mNumVertices());
        for (int v = 0; v < mesh.mNumVertices(); v++) influences.add(new ArrayList<>());
        for (int b = 0; b < mesh.mNumBones(); b++) {
            var bone = AIBone.create(mesh.mBones().get(b));
            joints.add(new AnimatedModel.Joint(resolve(nodes, bone.mName().dataString()), matrix(bone.mOffsetMatrix())));
            for (int w = 0; w < bone.mNumWeights(); w++) {
                var weight = bone.mWeights().get(w);
                if (weight.mVertexId() < 0 || weight.mVertexId() >= mesh.mNumVertices()
                        || !Float.isFinite(weight.mWeight()) || weight.mWeight() < 0)
                    throw new IOException("Invalid bone weight");
                if (weight.mWeight() > 0) influences.get(weight.mVertexId()).add(new Influence(b, weight.mWeight()));
            }
        }
        int discardedVertices = 0;
        for (var list : influences) {
            list.sort(Comparator.comparingDouble(Influence::weight).reversed().thenComparingInt(Influence::joint));
            if (list.size() > 4) discardedVertices++;
        }
        if (discardedVertices > 0) warnings.add("Mesh " + mesh.mName().dataString() + ": retained the four strongest influences on "
                + discardedVertices + " vertices; remaining weights were discarded and retained weights normalized");
        int count = Math.multiplyExact(mesh.mNumFaces(), 3);
        float[] vertices = new float[Math.multiplyExact(count, 8)];
        int[] ids = new int[Math.multiplyExact(count, 4)];
        float[] weights = new float[ids.length];
        int cursor = 0;
        var uv = mesh.mTextureCoords(0);
        var normals = mesh.mNormals();
        for (int f = 0; f < mesh.mNumFaces(); f++) {
            var face = mesh.mFaces().get(f);
            if (face.mNumIndices() != 3) throw new IOException("Model contains non-triangle primitives");
            for (int k = 0; k < 3; k++, cursor++) {
                int source = face.mIndices().get(k), offset = cursor * 8;
                var p = mesh.mVertices().get(source);
                vertices[offset] = p.x(); vertices[offset + 1] = p.y(); vertices[offset + 2] = p.z();
                if (uv != null) { vertices[offset + 3] = uv.get(source).x(); vertices[offset + 4] = uv.get(source).y(); }
                if (normals != null) {
                    vertices[offset + 5] = normals.get(source).x(); vertices[offset + 6] = normals.get(source).y();
                    vertices[offset + 7] = normals.get(source).z();
                } else vertices[offset + 6] = 1;
                var list = influences.get(source);
                for (int w = 0; w < Math.min(4, list.size()); w++) {
                    ids[cursor * 4 + w] = list.get(w).joint(); weights[cursor * 4 + w] = list.get(w).weight();
                }
            }
        }
        var material = textureImporter.material(mesh.mMaterialIndex());
        if (uv == null && material.textures().textured()) throw new IOException("Textured mesh has no UV0 coordinates");
        return new AnimatedModel.Part(new ModelMesh.Part(vertices, material.color()), meshNode, joints, ids, weights,material.textures());
    }

    private static AnimationClip.Keys vectors(AIVectorKey.Buffer keys, double rate) throws IOException {
        if (keys == null || keys.limit() == 0) return null;
        double[] times = new double[keys.limit()]; float[] values = new float[times.length * 3];
        for (int i = 0; i < times.length; i++) {
            var key = keys.get(i); var value = key.mValue();
            if (key.mInterpolation() != aiAnimInterpolation_Linear)
                throw new IOException("Only linear vector key interpolation is supported");
            times[i] = key.mTime() / rate;
            values[i * 3] = value.x(); values[i * 3 + 1] = value.y(); values[i * 3 + 2] = value.z();
        }
        return new AnimationClip.Keys(times, values, 3);
    }

    private static AnimationClip.Keys rotations(AIQuatKey.Buffer keys, double rate) throws IOException {
        if (keys == null || keys.limit() == 0) return null;
        double[] times = new double[keys.limit()]; float[] values = new float[times.length * 4];
        for (int i = 0; i < times.length; i++) {
            var key = keys.get(i); var value = key.mValue();
            if (key.mInterpolation() != aiAnimInterpolation_Linear && key.mInterpolation() != aiAnimInterpolation_Spherical_Linear)
                throw new IOException("Only linear/spherical-linear rotation key interpolation is supported");
            times[i] = key.mTime() / rate;
            values[i * 4] = value.x(); values[i * 4 + 1] = value.y(); values[i * 4 + 2] = value.z(); values[i * 4 + 3] = value.w();
        }
        return new AnimationClip.Keys(times, values, 4);
    }

    /** Assimp exposes rows; JOML's setter takes columns. */
    private static Matrix4f matrix(AIMatrix4x4 m) {
        return new Matrix4f().set(m.a1(), m.b1(), m.c1(), m.d1(), m.a2(), m.b2(), m.c2(), m.d2(),
                m.a3(), m.b3(), m.c3(), m.d3(), m.a4(), m.b4(), m.c4(), m.d4());
    }
}
