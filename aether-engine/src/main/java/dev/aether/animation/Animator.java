package dev.aether.animation;

import dev.aether.ecs.*;
import java.util.*;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Mutable playback instance; attach a fresh instance to each entity. No native or GPU resources. */
public final class Animator implements Component {
    private final AnimatedModel model;
    private final Matrix4f[] bind, local, global;
    private final Vector3f[] bindTranslation, bindScale;
    private final Quaternionf[] bindRotation;
    private final Matrix4f rootInverse;
    private AnimationClip clip;
    private PlaybackMode mode = PlaybackMode.LOOP;
    private double time, speed = 1;
    private boolean playing, finished;
    private AnimationPose pose;
    private World owner;
    private Entity entity;

    public Animator(AnimatedModel model) {
        this.model = Objects.requireNonNull(model, "model");
        local = new Matrix4f[model.nodes().size()]; global = new Matrix4f[local.length]; bind = new Matrix4f[local.length];
        bindTranslation = new Vector3f[local.length]; bindScale = new Vector3f[local.length]; bindRotation = new Quaternionf[local.length];
        rootInverse = model.rootInverse();
        for (int i = 0; i < local.length; i++) {
            bind[i] = model.nodes().get(i).bindTransform(); local[i] = new Matrix4f(); global[i] = new Matrix4f();
        }
        for (var animation : model.clips().values()) for (var track : animation.tracks()) {
            int i = track.node();
            if (bindTranslation[i] != null) continue;
            bindTranslation[i] = new Vector3f(); bindScale[i] = new Vector3f(); bindRotation[i] = new Quaternionf();
            AnimatedModel.decompose(bind[i], bindTranslation[i], bindRotation[i], bindScale[i]);
        }
        evaluate();
    }

    public AnimatedModel model() { return model; }
    public Optional<String> currentClip() { return clip == null ? Optional.empty() : Optional.of(clip.name()); }
    public double time() { return time; }
    public double speed() { return speed; }
    public boolean playing() { return playing; }
    public boolean finished() { return finished; }
    public AnimationPose pose() { return pose; }

    /** Always restart, including when replaying the current clip. */
    public void play(String name, PlaybackMode mode) {
        var next = model.clips().get(Objects.requireNonNull(name, "name"));
        if (next == null) throw new IllegalArgumentException("Unknown animation clip: " + name);
        Objects.requireNonNull(mode, "mode");
        clip = next; this.mode = mode; time = 0; playing = true; finished = false;
        evaluate();
    }
    public void pause() { playing = false; }
    public void resume() { if (clip != null && !finished) playing = true; }
    public void stop() { clip = null; time = 0; playing = false; finished = false; evaluate(); }
    public void setSpeed(double speed) {
        if (!Double.isFinite(speed) || speed < 0) throw new IllegalArgumentException("Speed must be finite and non-negative");
        this.speed = speed;
    }
    public void seek(double seconds) {
        if (!Double.isFinite(seconds) || seconds < 0) throw new IllegalArgumentException("Invalid animation time");
        if (clip == null) throw new IllegalStateException("No clip selected");
        setTime(seconds); evaluate();
    }
    private void setTime(double seconds) {
        time = mode == PlaybackMode.LOOP ? seconds % clip.duration() : Math.min(seconds, clip.duration());
        finished = mode == PlaybackMode.ONCE && time >= clip.duration();
        if (finished) playing = false;
    }
    void update(World world, Entity entity, double dt) {
        if (owner != null && (owner != world || !this.entity.equals(entity)))
            throw new IllegalStateException("An Animator cannot be shared across entities or worlds");
        owner = world; this.entity = entity;
        if (!playing || speed == 0 || dt == 0) return;
        double advance = dt * speed;
        if (!Double.isFinite(advance) || !Double.isFinite(time + advance))
            throw new IllegalArgumentException("Animation time overflow");
        setTime(time + advance); evaluate();
    }

    private void evaluate() {
        for (int i = 0; i < local.length; i++) local[i].set(bind[i]);
        if (clip != null) {
            var translation = new Vector3f(); var rotation = new Quaternionf(); var scale = new Vector3f();
            for (var track : clip.tracks()) {
                var matrix = local[track.node()];
                translation.set(bindTranslation[track.node()]); rotation.set(bindRotation[track.node()]); scale.set(bindScale[track.node()]);
                if (track.translation() != null) track.translation().sample(time, translation, rotation);
                if (track.rotation() != null) track.rotation().sample(time, translation, rotation);
                if (track.scale() != null) track.scale().sample(time, scale, rotation);
                matrix.translationRotateScale(translation, rotation, scale);
            }
        }
        for (int i = 0; i < local.length; i++) {
            int parent = model.nodes().get(i).parent();
            if (parent == -1) global[i].set(local[i]);
            else global[parent].mul(local[i], global[i]);
        }
        var palettes = new ArrayList<float[]>();
        var matrix = new Matrix4f();
        for (var part : model.parts()) {
            float[] values = new float[part.paletteSize() * 16];
            for (int j = 0; j < part.joints().size(); j++) {
                var joint = part.joints().get(j);
                matrix.set(rootInverse).mul(global[joint.node()]).mul(joint.inverseBind()).get(values, j * 16);
            }
            matrix.set(rootInverse).mul(global[part.meshNode()]).get(values, part.joints().size() * 16);
            palettes.add(values);
        }
        pose = new AnimationPose(palettes);
    }
}
