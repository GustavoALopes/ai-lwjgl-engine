package dev.aether.demo;

import dev.aether.animation.*;
import dev.aether.ecs.World;
import dev.aether.math.Vec3;
import dev.aether.platform.*;
import dev.aether.render.*;
import dev.aether.scene.Transform;
import java.nio.file.Path;
import java.util.List;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL30.*;

/** Standalone viewer. Import and simulation are CPU-only; the desktop host owns the render context. */
public final class AnimationViewer implements DesktopApplication {
    public static final String DEFAULT_ASSET = "examples/my-devilish-cat/assets/animations/Meshy_AI_Stylized_Girl_Rigged_20261202_animate.glb";
    private final World world;
    private final Animator animator;
    private final List<String> clips;
    private final LwjglWindow window;
    private final OpenGlRenderer renderer;
    private final int readFramebuffer;
    private final boolean[] held = new boolean[GLFW_KEY_LAST + 1];
    private int selected;
    private PlaybackMode mode = PlaybackMode.LOOP;

    public static void main(String[] args) throws Exception {
        var model = AssimpModelLoader.load(Path.of(args.length == 0 ? DEFAULT_ASSET : args[0]));
        DesktopRuntime.run(new WindowConfig("Aether Animation Viewer", 960, 720, true, true),
                new OpenGlRenderer(RenderSettings.productionDefaults()),
                (window, renderer) -> new AnimationViewer(model, window, renderer));
    }

    private AnimationViewer(AnimatedModel model, LwjglWindow window, OpenGlRenderer renderer) {
        this.window = window; this.renderer = renderer;
        world = createWorld(model);
        animator = world.view(Animator.class).values().iterator().next();
        clips = List.copyOf(model.clips().keySet());
        selected = Math.max(0, clips.indexOf("Walking"));
        if (!clips.isEmpty()) animator.play(clips.get(selected), mode);
        readFramebuffer = glGenFramebuffers();
        System.out.println("Animation clips: " + clips + " | 1-9: select | Space: pause/resume | B: bind pose | R: restart | O: loop/once | Esc: quit");
    }

    /** Also usable by a headless test. Fits the bind-pose character into a two-unit-high scene. */
    public static World createWorld(AnimatedModel model) {
        var min = new Vector3f(Float.POSITIVE_INFINITY);
        var max = new Vector3f(Float.NEGATIVE_INFINITY);
        for (int p = 0; p < model.parts().size(); p++) {
            var part = model.parts().get(p);
            float[] vertices = part.geometry().vertices(), weights = part.weights(), palette = model.bindPose().palette(p);
            int[] ids = part.jointIds();
            var matrix = new Matrix4f();
            var point = new Vector3f(); var result = new Vector3f();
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
        float size = Math.max(.001f, Math.max(max.x - min.x, Math.max(max.y - min.y, max.z - min.z)));
        double scale = 2 / size;
        var world = new World();
        world.addSystem(new AnimationSystem());
        var entity = world.create("Animated Character");
        world.add(entity, model); world.add(entity, new Animator(model));
        world.add(entity, new MeshRenderer("animation/model", "animation/imported"));
        world.add(entity, new Transform(new Vec3(-(min.x + max.x) * .5 * scale, -min.y * scale,
                -(min.z + max.z) * .5 * scale), Vec3.ZERO, new Vec3(scale,scale,scale)));
        return world;
    }

    private boolean pressed(int key) {
        boolean down = window.isKeyDown(key), edge = down && !held[key]; held[key] = down; return edge;
    }

    @Override public void update(double dt) {
        if (pressed(GLFW_KEY_ESCAPE)) window.requestClose();
        for (int i = 0; i < Math.min(9, clips.size()); i++)
            if (pressed(GLFW_KEY_1 + i)) { selected = i; animator.play(clips.get(i), mode); }
        if (pressed(GLFW_KEY_SPACE)) { if (animator.playing()) animator.pause(); else animator.resume(); }
        if (pressed(GLFW_KEY_B)) animator.stop();
        if (pressed(GLFW_KEY_O)) { mode = mode == PlaybackMode.LOOP ? PlaybackMode.ONCE : PlaybackMode.LOOP; restart(); }
        if (pressed(GLFW_KEY_R)) restart();
        world.update(dt);
        glfwSetWindowTitle(window.handle(), "Aether | " + animator.currentClip().orElse("Bind pose") + " | " + mode
                + (animator.playing() ? " | playing" : " | paused/finished") + " | 1-6 clips, Space pause, B bind, R restart, O mode");
    }
    private void restart() { if (!clips.isEmpty()) animator.play(clips.get(selected), mode); }

    @Override public void render(LwjglWindow window) {
        int[] width = new int[1], height = new int[1]; glfwGetFramebufferSize(window.handle(), width, height);
        if (width[0] < 1 || height[0] < 1) return;
        var projection = new Matrix4f().perspective((float) Math.toRadians(45), (float) width[0] / height[0], .1f, 100);
        var view = new Matrix4f().lookAt(0,1.3f,4.5f, 0,1,0, 0,1,0);
        int texture = renderer.renderScene(world, width[0], height[0], projection, view);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, readFramebuffer);
        glFramebufferTexture2D(GL_READ_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
        glBlitFramebuffer(0,0,width[0],height[0], 0,0,width[0],height[0], GL_COLOR_BUFFER_BIT, GL_NEAREST);
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
    }
    @Override public void close() { world.close(); glDeleteFramebuffers(readFramebuffer); }
}
