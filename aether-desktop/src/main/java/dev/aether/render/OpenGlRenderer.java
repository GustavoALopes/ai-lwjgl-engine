package dev.aether.render;

import dev.aether.ecs.World;
import dev.aether.animation.AnimatedModel;
import dev.aether.animation.Animator;
import dev.aether.game.GamePresentation;
import dev.aether.math.Vec3;
import dev.aether.scene.Transform;
import java.nio.FloatBuffer;
import java.util.Objects;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL13.*;
import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL30.*;
import static org.lwjgl.opengl.GL31.*;

/**
 * OpenGL adapter. Feature flags are consumed here, never by the headless ECS.
 */
public final class OpenGlRenderer implements AutoCloseable {
    private static final float[] CUBE = {
            -1, -1, 1, 0, 0, 1, -1, 1, 1, 0, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, -1, 1, 1, 0, 1, -1, -1, 1, 0, 0,
            -1, -1, -1, 1, 0, -1, 1, -1, 1, 1, 1, 1, -1, 0, 1, 1, 1, -1, 0, 1, 1, -1, -1, 0, 0, -1, -1, -1, 1, 0,
            -1, 1, -1, 0, 1, -1, 1, 1, 1, 1, -1, -1, 1, 1, 0, -1, -1, 1, 1, 0, -1, -1, -1, 0, 0, -1, 1, -1, 0, 1,
            1, 1, 1, 0, 1, 1, 1, -1, 1, 1, 1, -1, -1, 1, 0, 1, -1, -1, 1, 0, 1, -1, 1, 0, 0, 1, 1, 1, 0, 1,
            -1, -1, -1, 0, 0, 1, -1, -1, 1, 0, 1, -1, 1, 1, 1, 1, -1, 1, 1, 1, -1, -1, 1, 0, 1, -1, -1, -1, 0, 0,
            -1, 1, -1, 0, 0, -1, 1, 1, 0, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, -1, 1, 0, -1, 1, -1, 0, 0
    };
    private static final float[] CYLINDER = CylinderMesh.vertices(32);
    private static final float[] SPHERE = SphereMesh.vertices(48, 24);
    private final RenderSettings settings;
    private final NanoVgHudRenderer hud = new NanoVgHudRenderer();
    private boolean closed;
    private int vao, vbo, program, post, framebuffer, displayFramebuffer, sceneTexture, displayTexture, depth, displayStencil, width,
            height;
    private Texture2D checker;
    private World visibilityWorld;
    private final java.util.Map<dev.aether.ecs.Entity, Float> cutawayProgress = new java.util.LinkedHashMap<>();
    private long previousRenderNanos;
    private final java.util.Map<ModelMesh, java.util.List<GpuPart>> models = new java.util.IdentityHashMap<>();
    public static final int MAX_SKIN_MATRICES = 128;
    private int skinPaletteBuffer;
    private final java.util.Map<AnimatedModel, java.util.List<GpuSkinPart>> skinnedModels = new java.util.IdentityHashMap<>();
    private record TextureKey(TextureMap map, boolean srgb) { }
    private final java.util.Map<TextureKey,Texture2D> materialTextures = new java.util.LinkedHashMap<>();

    private void bindTexture(TextureMap map, boolean srgb, int unit) {
        glActiveTexture(GL_TEXTURE0 + unit);
        int texture = map == null ? (unit == 0 ? checker.id() : 0)
                : materialTextures.computeIfAbsent(new TextureKey(map,srgb), key -> Texture2D.fromPixels(key.map(),key.srgb())).id();
        glBindTexture(GL_TEXTURE_2D,texture);
    }

    private void bindMaterialTextures(ModelTextures maps) {
        glUniform1i(glGetUniformLocation(program,"modelTextured"),maps.textured() ? 1 : 0);
        glUniform1i(glGetUniformLocation(program,"hasBaseColorTexture"),maps.baseColor() == null ? 0 : 1);
        glUniform1i(glGetUniformLocation(program,"hasNormalTexture"),maps.normal() == null ? 0 : 1);
        glUniform1i(glGetUniformLocation(program,"hasMetallicRoughnessTexture"),maps.metallicRoughness() == null ? 0 : 1);
        glUniform1f(glGetUniformLocation(program,"metallicFactor"),(float) maps.metallicFactor());
        glUniform1f(glGetUniformLocation(program,"roughnessFactor"),(float) maps.roughnessFactor());
        glUniform1f(glGetUniformLocation(program,"normalScale"),(float) maps.normalScale());
        bindTexture(maps.baseColor(),true,0); bindTexture(maps.normal(),false,1); bindTexture(maps.metallicRoughness(),false,2);
        glActiveTexture(GL_TEXTURE0);
    }

    private record GpuSkinPart(GpuPart geometry, int jointBuffer, int weightBuffer) {
        void release() { geometry.release(); glDeleteBuffers(jointBuffer); glDeleteBuffers(weightBuffer); }
    }

    private java.util.List<GpuSkinPart> upload(AnimatedModel model) {
        for (var part : model.parts())
            if (part.paletteSize() > MAX_SKIN_MATRICES)
                throw new IllegalArgumentException("Mesh exceeds " + MAX_SKIN_MATRICES + " skin matrices including rigid fallback");
        var result = new java.util.ArrayList<GpuSkinPart>();
        try {
            for (var part : model.parts()) {
                int vertexArray = glGenVertexArrays(), buffer = glGenBuffers();
                int joints = glGenBuffers(), weights = glGenBuffers();
                var geometry = new GpuPart(vertexArray, buffer, part.geometry().vertexCount(), part.geometry().color());
                result.add(new GpuSkinPart(geometry, joints, weights));
                glBindVertexArray(vertexArray);
                glBindBuffer(GL_ARRAY_BUFFER, buffer);
                glBufferData(GL_ARRAY_BUFFER, part.geometry().vertices(), GL_STATIC_DRAW);
                for (int attribute = 0; attribute < 3; attribute++) {
                    int offset = attribute == 0 ? 0 : attribute == 1 ? 3 : 5;
                    glVertexAttribPointer(attribute, attribute == 1 ? 2 : 3, GL_FLOAT, false,
                            8 * Float.BYTES, (long) offset * Float.BYTES);
                    glEnableVertexAttribArray(attribute);
                }
                glBindBuffer(GL_ARRAY_BUFFER, joints);
                glBufferData(GL_ARRAY_BUFFER, part.jointIds(), GL_STATIC_DRAW);
                glVertexAttribIPointer(3, 4, GL_INT, 4 * Integer.BYTES, 0);
                glEnableVertexAttribArray(3);
                glBindBuffer(GL_ARRAY_BUFFER, weights);
                glBufferData(GL_ARRAY_BUFFER, part.weights(), GL_STATIC_DRAW);
                glVertexAttribPointer(4, 4, GL_FLOAT, false, 4 * Float.BYTES, 0);
                glEnableVertexAttribArray(4);
            }
            return java.util.List.copyOf(result);
        } catch (RuntimeException | Error failure) {
            result.forEach(GpuSkinPart::release);
            throw failure;
        }
    }

    private record GpuPart(int vao, int vbo, int count, Vec3 color) {
        void release() { glDeleteBuffers(vbo); glDeleteVertexArrays(vao); }
    }

    private java.util.List<GpuPart> upload(ModelMesh mesh) {
        var result = new java.util.ArrayList<GpuPart>();
        try {
            for (var part : mesh.parts()) {
                int vertexArray = glGenVertexArrays(), buffer = glGenBuffers();
                result.add(new GpuPart(vertexArray, buffer, part.vertexCount(), part.color()));
                glBindVertexArray(vertexArray);
                glBindBuffer(GL_ARRAY_BUFFER, buffer);
                glBufferData(GL_ARRAY_BUFFER, part.vertices(), GL_STATIC_DRAW);
                for (int attribute = 0; attribute < 3; attribute++) {
                    int offset = attribute == 0 ? 0 : attribute == 1 ? 3 : 5;
                    glVertexAttribPointer(attribute, attribute == 1 ? 2 : 3, GL_FLOAT, false,
                            8 * Float.BYTES, (long) offset * Float.BYTES);
                    glEnableVertexAttribArray(attribute);
                }
            }
            return java.util.List.copyOf(result);
        } catch (RuntimeException | Error failure) {
            result.forEach(GpuPart::release);
            throw failure;
        }
    }

    private void releaseModels() {
        models.values().forEach(parts -> parts.forEach(GpuPart::release));
        models.clear();
        skinnedModels.values().forEach(parts -> parts.forEach(GpuSkinPart::release));
        skinnedModels.clear();
        materialTextures.values().forEach(Texture2D::close);
        materialTextures.clear();
    }

    /** Release project geometry on session changes. Requires the owning render context. */
    public void releaseImportedModels() {
        releaseModels();
        visibilityWorld = null;
        cutawayProgress.clear();
    }

    public OpenGlRenderer(RenderSettings settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    public RenderSettings settings() {
        return settings;
    }

    /** Requires an active render context and returns the frame texture. */
    public int renderScene(World world, int requestedWidth, int requestedHeight, Matrix4f projection, Matrix4f view) {
        return renderScene(world, requestedWidth, requestedHeight, projection, view, GamePresentation.empty(), 1);
    }

    /** Physical target dimensions and logical-to-physical pixel ratio; HUD is composed after tone mapping. */
    public int renderScene(World world, int requestedWidth, int requestedHeight, Matrix4f projection, Matrix4f view,
                           GamePresentation presentation, float pixelRatio) {
        if (closed) throw new IllegalStateException("Renderer is closed");
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(presentation, "presentation");
        if (!Float.isFinite(pixelRatio) || pixelRatio <= 0)
            throw new IllegalArgumentException("Pixel ratio must be positive and finite");
        Objects.requireNonNull(projection, "projection");
        Objects.requireNonNull(view, "view");
        if (requestedWidth < 1 || requestedHeight < 1)
            return displayTexture;
        if (program == 0)
            init();
        if (visibilityWorld != world) {
            releaseModels();
            visibilityWorld = world;
            cutawayProgress.clear();
            previousRenderNanos = 0;
        }
        long now = System.nanoTime();
        double elapsed = previousRenderNanos == 0 ? 0 : (now - previousRenderNanos) / 1_000_000_000.0;
        previousRenderNanos = now;
        var obstructing = CutawayVisibility.obstructing(world, projection, view);
        var surfaces = world.view(CutawaySurface.class);
        cutawayProgress.keySet().retainAll(surfaces.keySet());
        for (var surface : surfaces.entrySet()) {
            float desired = obstructing.contains(surface.getKey()) ? 1 : 0;
            float current = cutawayProgress.getOrDefault(surface.getKey(), desired);
            cutawayProgress.put(surface.getKey(), CutawayVisibility.approach(current, desired, elapsed));
        }
        resize(requestedWidth, requestedHeight);
        var liveModels = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<ModelMesh, Boolean>());
        liveModels.addAll(world.view(ModelMesh.class).values());
        models.entrySet().removeIf(entry -> {
            if (liveModels.contains(entry.getKey())) return false;
            entry.getValue().forEach(GpuPart::release);
            return true;
        });
        var liveSkinned = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<AnimatedModel, Boolean>());
        liveSkinned.addAll(world.view(AnimatedModel.class).values());
        skinnedModels.entrySet().removeIf(entry -> {
            if (liveSkinned.contains(entry.getKey())) return false;
            entry.getValue().forEach(GpuSkinPart::release);
            return true;
        });
        var liveTextures = new java.util.HashSet<TextureKey>();
        for (var model : liveSkinned) for (var part : model.parts()) {
            var maps = part.textures();
            if (maps.baseColor() != null) liveTextures.add(new TextureKey(maps.baseColor(),true));
            if (maps.normal() != null) liveTextures.add(new TextureKey(maps.normal(),false));
            if (maps.metallicRoughness() != null) liveTextures.add(new TextureKey(maps.metallicRoughness(),false));
        }
        materialTextures.entrySet().removeIf(entry -> {
            if (liveTextures.contains(entry.getKey())) return false;
            entry.getValue().close(); return true;
        });
        glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
        glViewport(0, 0, width, height);
        resetOverlayState();
        glDepthMask(true);
        glColorMask(true, true, true, true);
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LESS);
        glClearColor(.035f, .055f, .09f, 1);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        glUseProgram(program);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, checker.id());
        glUniform1i(glGetUniformLocation(program, "tex"), 0);
        glUniform1i(glGetUniformLocation(program,"normalTex"),1);
        glUniform1i(glGetUniformLocation(program,"metallicRoughnessTex"),2);
        var eye = new Matrix4f(view).invert().getTranslation(new org.joml.Vector3f());
        glUniform3f(glGetUniformLocation(program,"cameraPosition"),eye.x,eye.y,eye.z);
        glUniform1i(glGetUniformLocation(program, "ssao"), settings.ssao() ? 1 : 0);
        glUniform1i(glGetUniformLocation(program, "shadows"), settings.softShadows() ? 1 : 0);
        glUniform1i(glGetUniformLocation(program, "ibl"), settings.imageBasedLighting() ? 1 : 0);
        glBindVertexArray(vao);
        // Opaque geometry writes depth first; transparent objects draw far to near.
        var drawOrder = new java.util.ArrayList<>(world.view(MeshRenderer.class).entrySet());
        drawOrder.sort(java.util.Comparator
                .<java.util.Map.Entry<dev.aether.ecs.Entity, MeshRenderer>>comparingInt(entry ->
                        world.get(entry.getKey(), Opacity.class).map(o -> o.value() < 1 ? 1 : 0).orElse(0))
                .thenComparingDouble(entry -> {
                    if (world.get(entry.getKey(), Opacity.class).map(o -> o.value() == 1).orElse(true)) return 0;
                    var position = world.get(entry.getKey(), Transform.class).orElse(Transform.identity()).position();
                    return view.m02() * position.x() + view.m12() * position.y() + view.m22() * position.z() + view.m32();
                }));
        for (var entry : drawOrder) {
            double opacity = world.get(entry.getKey(), Opacity.class).map(Opacity::value).orElse(1.0);
            if (opacity == 0) continue;
            Transform transform = world.get(entry.getKey(), Transform.class).orElse(null);
            if (transform == null)
                continue;
            CutawaySurface surface = surfaces.get(entry.getKey());
            if (surface != null) {
                transform = CutawayGeometry.lowered(transform, surface.remainingHeight(),
                        cutawayProgress.getOrDefault(entry.getKey(), 0f));
                if (transform.scale().y() == 0) continue;
            }
            Matrix4f model = model(transform);
            world.get(entry.getKey(), MeshTransform.class).ifPresent(offset -> model.mul(model(offset.local())));
            glUniform1f(glGetUniformLocation(program, "opacity"), (float) opacity);
            try (MemoryStack stack = MemoryStack.stackPush()) {
                FloatBuffer b = stack.mallocFloat(16);
                new Matrix4f(projection).mul(view).mul(model).get(b);
                glUniformMatrix4fv(glGetUniformLocation(program, "mvp"), false, b);
                model.get(b);
                glUniformMatrix4fv(glGetUniformLocation(program, "model"), false, b);
            }
            Material material = world.get(entry.getKey(), Material.class)
                    .orElseGet(() -> new Material(colorFor(entry.getValue().materialId()), 0));
            Vec3 color = material.color();
            glUniform3f(glGetUniformLocation(program, "tint"), (float) color.x(), (float) color.y(), (float) color.z());
            glUniform1f(glGetUniformLocation(program, "emissive"),
                    (float) material.emissive());
            ModelMesh imported = world.get(entry.getKey(), ModelMesh.class).orElse(null);
            glUniform1i(glGetUniformLocation(program, "importedModel"),
                    imported != null || world.get(entry.getKey(), AnimatedModel.class).isPresent() ? 1 : 0);
            if (opacity < 1) {
                // Fade the visible surface as a whole. Without this prepass a closed
                // mesh blends its rear triangles over its front and can brighten mid-fade.
                glDisable(GL_BLEND);
                glDepthMask(true);
                glColorMask(false, false, false, false);
                drawGeometry(world, entry.getKey(), entry.getValue(), imported, color);
                glColorMask(true, true, true, true);
                glDepthMask(false);
                glDepthFunc(GL_EQUAL);
                glEnable(GL_BLEND);
                glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
            }
            drawGeometry(world, entry.getKey(), entry.getValue(), imported, color);
            glDepthFunc(GL_LESS);
        }
        glDisable(GL_BLEND);
        glDepthMask(true);
        glBindFramebuffer(GL_FRAMEBUFFER, displayFramebuffer);
        glViewport(0, 0, width, height);
        glDisable(GL_DEPTH_TEST);
        glClear(GL_COLOR_BUFFER_BIT);
        glUseProgram(post);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, sceneTexture);
        glUniform1i(glGetUniformLocation(post, "scene"), 0);
        glUniform1f(glGetUniformLocation(post, "exposure"), (float) settings.exposure());
        glUniform1i(glGetUniformLocation(post, "hdr"), settings.hdr() ? 1 : 0);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        var scenePresentation = presentation.withScenePrompts(world);
        var prompts = WorldPromptLayout.project(world, scenePresentation.prompts(), projection, view,
                width / pixelRatio, height / pixelRatio);
        if (!presentation.stats().isEmpty() || !presentation.progressBars().isEmpty() || !prompts.isEmpty()) {
            glStencilMask(0xFF);
            glClearStencil(0);
            glClear(GL_STENCIL_BUFFER_BIT);
            try {
                hud.render(scenePresentation, width / pixelRatio, height / pixelRatio, pixelRatio, prompts);
            } finally {
                resetOverlayState();
                glBindVertexArray(0);
                glUseProgram(0);
                glBindFramebuffer(GL_FRAMEBUFFER, 0);
            }
        }
        glBindVertexArray(0);
        glUseProgram(0);
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        return displayTexture;
    }

    private static void resetOverlayState() {
        glDisable(GL_STENCIL_TEST);
        glDisable(GL_SCISSOR_TEST);
        glDisable(GL_BLEND);
        glDisable(GL_CULL_FACE);
        glActiveTexture(GL_TEXTURE0);
    }

    private void drawGeometry(World world, dev.aether.ecs.Entity entity, MeshRenderer renderer,
                              ModelMesh imported, Vec3 color) {
        var animated = world.get(entity, AnimatedModel.class).orElse(null);
        glUniform1i(glGetUniformLocation(program, "skinned"), animated == null ? 0 : 1);
        if (animated != null) {
            var animator = world.get(entity, Animator.class).orElse(null);
            if (animator != null && animator.model() != animated) throw new IllegalStateException("Animator/model mismatch");
            var pose = animator == null ? animated.bindPose() : animator.pose();
            var parts = skinnedModels.computeIfAbsent(animated, this::upload);
            glBindBufferBase(GL_UNIFORM_BUFFER, 0, skinPaletteBuffer);
            for (int i = 0; i < parts.size(); i++) {
                var part = parts.get(i).geometry();
                bindMaterialTextures(animated.parts().get(i).textures());
                glBindBuffer(GL_UNIFORM_BUFFER, skinPaletteBuffer);
                glBufferSubData(GL_UNIFORM_BUFFER, 0, pose.palette(i));
                glBindVertexArray(part.vao());
                Vec3 tint = world.get(entity, Material.class).isPresent() ? color : part.color();
                glUniform3f(glGetUniformLocation(program, "tint"), (float) tint.x(), (float) tint.y(), (float) tint.z());
                glDrawArrays(GL_TRIANGLES, 0, part.count());
            }
            glBindVertexArray(vao);
            return;
        }
        bindMaterialTextures(ModelTextures.NONE);
        if (imported != null) {
            for (var part : models.computeIfAbsent(imported, this::upload)) {
                glBindVertexArray(part.vao());
                Vec3 tint = world.get(entity, Material.class).isPresent() ? color : part.color();
                glUniform3f(glGetUniformLocation(program, "tint"), (float) tint.x(), (float) tint.y(), (float) tint.z());
                glDrawArrays(GL_TRIANGLES, 0, part.count());
            }
            glBindVertexArray(vao);
        } else if (renderer.meshId().equals("primitive/cylinder"))
            glDrawArrays(GL_TRIANGLES, CUBE.length / 5, CYLINDER.length / 5);
        else if (renderer.meshId().equals("primitive/sphere"))
            glDrawArrays(GL_TRIANGLES, (CUBE.length + CYLINDER.length) / 5, SPHERE.length / 5);
        else
            glDrawArrays(GL_TRIANGLES, 0, CUBE.length / 5);
    }

    private Matrix4f model(Transform t) {
        return new Matrix4f().translate((float) t.position().x(), (float) t.position().y(), (float) t.position().z())
                .rotateXYZ((float) Math.toRadians(t.rotationDegrees().x()),
                        (float) Math.toRadians(t.rotationDegrees().y()),
                        (float) Math.toRadians(t.rotationDegrees().z()))
                .scale((float) t.scale().x(), (float) t.scale().y(), (float) t.scale().z());
    }

    private Vec3 colorFor(String material) {
        return switch (material) {
            case "pbr/metallic-blue" -> new Vec3(.08, .35, .95);
            case "pbr/emissive-orange" -> new Vec3(1, .25, .04);
            case "pbr/checker" -> new Vec3(.2, .27, .34);
            default -> new Vec3(.75, .75, .75);
        };
    }

    private void init() {
        vao = glGenVertexArrays();
        vbo = glGenBuffers();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        float[] vertices = java.util.Arrays.copyOf(CUBE, CUBE.length + CYLINDER.length + SPHERE.length);
        System.arraycopy(CYLINDER, 0, vertices, CUBE.length, CYLINDER.length);
        System.arraycopy(SPHERE, 0, vertices, CUBE.length + CYLINDER.length, SPHERE.length);
        glBufferData(GL_ARRAY_BUFFER, vertices, GL_STATIC_DRAW);
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 5 * Float.BYTES, 0);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(1, 2, GL_FLOAT, false, 5 * Float.BYTES, 3L * Float.BYTES);
        glEnableVertexAttribArray(1);
        glBindVertexArray(0);
        program = link(ShaderSource.load("/shaders/engine/engine.vert"),
                ShaderSource.load("/shaders/engine/engine.frag"));
        skinPaletteBuffer = glGenBuffers();
        glBindBuffer(GL_UNIFORM_BUFFER, skinPaletteBuffer);
        glBufferData(GL_UNIFORM_BUFFER, (long) MAX_SKIN_MATRICES * 16 * Float.BYTES, GL_DYNAMIC_DRAW);
        glUniformBlockBinding(program, glGetUniformBlockIndex(program, "SkinPalette"), 0);
        post = link(ShaderSource.load("/shaders/engine/post.vert"),
                ShaderSource.load("/shaders/engine/post.frag"));
        framebuffer = glGenFramebuffers();
        displayFramebuffer = glGenFramebuffers();
        sceneTexture = glGenTextures();
        displayTexture = glGenTextures();
        depth = glGenRenderbuffers();
        displayStencil = glGenRenderbuffers();
        checker = Texture2D.checkerboard();
    }

    private void resize(int w, int h) {
        if (width == w && height == h)
            return;
        width = w;
        height = h;
        for (int t : new int[] { sceneTexture, displayTexture }) {
            glBindTexture(GL_TEXTURE_2D, t);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA16F, width, height, 0, GL_RGBA, GL_FLOAT, 0L);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        }
        glBindRenderbuffer(GL_RENDERBUFFER, depth);
        glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT24, width, height);
        glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, sceneTexture, 0);
        glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, depth);
        checkFramebuffer("Scene");
        glBindFramebuffer(GL_FRAMEBUFFER, displayFramebuffer);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, displayTexture, 0);
        glBindRenderbuffer(GL_RENDERBUFFER, displayStencil);
        glRenderbufferStorage(GL_RENDERBUFFER, GL_STENCIL_INDEX8, width, height);
        glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_STENCIL_ATTACHMENT, GL_RENDERBUFFER, displayStencil);
        checkFramebuffer("Display");
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
    }

    private static void checkFramebuffer(String name) {
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
            throw new IllegalStateException(name + " framebuffer is incomplete");
    }

    private int link(String vs, String fs) {
        int v = compile(GL_VERTEX_SHADER, vs), f = compile(GL_FRAGMENT_SHADER, fs), p = glCreateProgram();
        glAttachShader(p, v);
        glAttachShader(p, f);
        glLinkProgram(p);
        if (glGetProgrami(p, GL_LINK_STATUS) == GL_FALSE)
            throw new IllegalStateException(glGetProgramInfoLog(p));
        glDeleteShader(v);
        glDeleteShader(f);
        return p;
    }

    private static int compile(int type, String source) {
        int shader = glCreateShader(type);
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE)
            throw new IllegalStateException(glGetShaderInfoLog(shader));
        return shader;
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        releaseModels();
        hud.close();
        if (skinPaletteBuffer != 0) glDeleteBuffers(skinPaletteBuffer);
        visibilityWorld = null;
        cutawayProgress.clear();
        previousRenderNanos = 0;
        if (checker != null)
            checker.close();
        if (depth != 0)
            glDeleteRenderbuffers(depth);
        if (displayStencil != 0)
            glDeleteRenderbuffers(displayStencil);
        if (sceneTexture != 0)
            glDeleteTextures(sceneTexture);
        if (displayTexture != 0)
            glDeleteTextures(displayTexture);
        if (framebuffer != 0)
            glDeleteFramebuffers(framebuffer);
        if (displayFramebuffer != 0)
            glDeleteFramebuffers(displayFramebuffer);
        if (vbo != 0)
            glDeleteBuffers(vbo);
        if (vao != 0)
            glDeleteVertexArrays(vao);
        if (program != 0)
            glDeleteProgram(program);
        if (post != 0)
            glDeleteProgram(post);
    }
}
