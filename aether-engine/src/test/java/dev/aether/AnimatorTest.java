package dev.aether;

import dev.aether.animation.*;
import dev.aether.ecs.*;
import dev.aether.math.Vec3;
import dev.aether.render.ModelMesh;
import java.util.*;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AnimatorTest {
    private static AnimationClip.Keys vector(float... values) {
        return new AnimationClip.Keys(new double[] {0, 2}, values, 3);
    }
    private static ModelMesh.Part triangle() {
        return new ModelMesh.Part(new float[] {0,0,0, 0,0, 0,0,1, 1,0,0, 0,0, 0,0,1, 0,1,0, 0,0, 0,0,1}, new Vec3(1,1,1));
    }
    private static AnimatedModel model() {
        // A non-identity root and an intermediary without vertex weights must both survive evaluation.
        var nodes = List.of(new AnimatedModel.Node("root", -1, new Matrix4f().translation(10,0,0)),
                new AnimatedModel.Node("helper", 0, new Matrix4f().translation(0,1,0)),
                new AnimatedModel.Node("joint", 1, new Matrix4f().translation(0,2,0)),
                new AnimatedModel.Node("mesh", 0, new Matrix4f()));
        var part = new AnimatedModel.Part(triangle(), 3,
                List.of(new AnimatedModel.Joint(2, new Matrix4f().translation(0,-3,0))),
                new int[12], new float[] {1,0,0,0, 1,0,0,0, 1,0,0,0});
        return new AnimatedModel(nodes, List.of(part), List.of(new AnimationClip("walk", 2,
                List.of(new AnimationClip.NodeTrack(1, vector(0,1,0, 2,1,0), null, null)))));
    }
    private static Animator attach(World world, AnimatedModel model) {
        var entity = world.create("character");
        var animator = new Animator(model);
        world.add(entity, model); world.add(entity, animator);
        return animator;
    }
    private static Matrix4f joint(Animator animator) { return new Matrix4f().set(animator.pose().palette(0)); }

    @Test void bindPoseAndIntermediateNodesUseRootSpaceAndPerMeshOffsets() {
        var model = model();
        var animator = new Animator(model);
        assertTrue(new Matrix4f().equals(joint(animator), 1e-6f));
        animator.play("walk", PlaybackMode.LOOP);
        animator.seek(1);
        assertEquals(1, joint(animator).m30(), 1e-6);
        assertEquals(0, joint(animator).m31(), 1e-6);
        animator.stop();
        assertTrue(new Matrix4f().equals(joint(animator), 1e-6f));
        assertTrue(animator.currentClip().isEmpty());
    }

    @Test void playbackLoopsHoldsFinalPoseAndSupportsPauseResumeSeekSpeedAndRestart() {
        try (var world = new World()) {
            world.addSystem(new AnimationSystem());
            var animator = attach(world, model());
            animator.play("walk", PlaybackMode.LOOP);
            world.update(5);
            assertEquals(1, animator.time());
            animator.pause(); world.update(1); assertEquals(1, animator.time());
            animator.resume(); animator.setSpeed(2); world.update(.25); assertEquals(1.5, animator.time());
            animator.seek(4); assertEquals(0, animator.time());
            animator.play("walk", PlaybackMode.ONCE);
            world.update(10);
            assertEquals(2, animator.time()); assertTrue(animator.finished()); assertFalse(animator.playing());
            assertEquals(2, joint(animator).m30(), 1e-6);
            animator.resume(); assertFalse(animator.playing());
            animator.seek(.5); assertFalse(animator.finished());
            animator.resume(); world.update(.25); assertEquals(1, animator.time());
            animator.play("walk", PlaybackMode.ONCE); assertEquals(0, animator.time()); assertTrue(animator.playing());
            animator.setSpeed(0); world.update(1); assertEquals(0, animator.time());
        }
    }

    @Test void sharedAssetHasIndependentInstancesAndSnapshotPoseDoesNotChange() {
        try (var world = new World()) {
            world.addSystem(new AnimationSystem());
            var model = model(); var first = attach(world, model); var second = attach(world, model);
            first.play("walk", PlaybackMode.LOOP); second.play("walk", PlaybackMode.ONCE);
            second.setSpeed(.5);
            var snapshot = first.pose();
            world.update(3);
            assertEquals(1, first.time()); assertEquals(1.5, second.time());
            assertEquals(0, snapshot.palette(0)[12]);
            float[] leaked = first.pose().palette(0); leaked[12] = 100;
            assertEquals(1, first.pose().palette(0)[12], 1e-6);
            model.nodes().getFirst().bindTransform().zero();
            model.parts().getFirst().joints().getFirst().inverseBind().zero();
            first.seek(1); assertEquals(1, joint(first).m30(), 1e-6);
        }
    }

    @Test void quaternionSlerpAndScaleProduceExpectedPoseAndMissingTranslationKeepsBind() {
        var bind = new Matrix4f().translation(3,0,0);
        var rotation = new Quaternionf().rotateZ((float) Math.PI / 2);
        var keys = new AnimationClip.Keys(new double[] {0,2},
                new float[] {0,0,0,1, -rotation.x,-rotation.y,-rotation.z,-rotation.w}, 4);
        var model = new AnimatedModel(List.of(new AnimatedModel.Node("root", -1, new Matrix4f()),
                new AnimatedModel.Node("mesh", 0, bind)),
                List.of(new AnimatedModel.Part(triangle(), 1, List.of(), new int[12], new float[12])),
                List.of(new AnimationClip("turn", 2, List.of(new AnimationClip.NodeTrack(1, null, keys, vector(1,1,1, 3,3,3))))));
        var animator = new Animator(model); animator.play("turn", PlaybackMode.ONCE); animator.seek(1);
        var matrix = joint(animator);
        var point = matrix.transformPosition(new Vector3f(1,0,0));
        assertEquals(3 + Math.sqrt(2), point.x, 1e-5); assertEquals(Math.sqrt(2), point.y, 1e-5);
        assertEquals(3, matrix.m30());
    }

    @Test void multipleMeshBindingsKeepDistinctOffsetsAndRigidFallback() {
        var part = model().parts().getFirst();
        var other = new AnimatedModel.Part(part.geometry(), 3,
                List.of(new AnimatedModel.Joint(2, new Matrix4f().translation(2,-3,0))), part.jointIds(), part.weights());
        var model = new AnimatedModel(model().nodes(), List.of(part, other), List.of());
        assertEquals(0, model.bindPose().palette(0)[12]);
        assertEquals(2, model.bindPose().palette(1)[12]);
        assertEquals(new Vec3(0,0,0),model.bindBounds().minimum());
        assertEquals(new Vec3(3,1,0),model.bindBounds().maximum());
        var rigid = new AnimatedModel.Part(triangle(), 1, List.of(), new int[12], new float[12]);
        assertEquals(1, rigid.weights()[0]); assertEquals(0, rigid.jointIds()[0]);
        var normalized = new AnimatedModel.Part(triangle(), 3, part.joints(), new int[12],
                new float[] {2,2,0,0, 0,0,0,0, 1,0,0,0});
        assertEquals(.5, normalized.weights()[0]); assertEquals(1, normalized.jointIds()[4]);
    }

    @Test void commandsFromEarlierSystemAreVisibleInSameTickAndStructuralChangesStayDeferred() {
        try (var world = new World()) {
            var animator = attach(world, model());
            world.addSystem((w,dt) -> { animator.play("walk", PlaybackMode.LOOP); var e = w.create("late"); w.add(e, model()); });
            world.addSystem(new AnimationSystem());
            world.update(.5);
            assertEquals(.5, animator.time()); assertEquals(2, world.entityCount());
        }
    }

    @Test void rejectsInvalidArgumentsHierarchiesWeightsAndSharedOwnership() {
        var animator = new Animator(model());
        assertThrows(IllegalArgumentException.class, () -> animator.play("missing", PlaybackMode.LOOP));
        assertThrows(IllegalStateException.class, () -> animator.seek(0));
        for (double invalid : new double[] {-1, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> animator.setSpeed(invalid));
            assertThrows(IllegalArgumentException.class, () -> animator.seek(invalid));
        }
        assertThrows(IllegalArgumentException.class, () -> new AnimationClip.Keys(new double[] {0,0}, new float[6], 3));
        assertThrows(IllegalArgumentException.class, () -> new AnimationClip.Keys(new double[] {0}, new float[4], 4));
        assertThrows(IllegalArgumentException.class, () -> new AnimatedModel(
                List.of(new AnimatedModel.Node("root", 0, new Matrix4f())), model().parts(), List.of()));
        assertThrows(IllegalArgumentException.class, () -> new AnimatedModel(
                List.of(new AnimatedModel.Node("root", -1, new Matrix4f().scaling(0))), model().parts(), List.of()));
        try (var world = new World()) {
            var model = model(); var shared = attach(world, model);
            var second = world.create("other"); world.add(second, model); world.add(second, shared);
            world.addSystem(new AnimationSystem());
            assertThrows(IllegalStateException.class, () -> world.update(0));
        }
        try (var world = new World()) {
            var entity = world.create("missing-model"); world.add(entity, animator); world.addSystem(new AnimationSystem());
            assertThrows(IllegalStateException.class, () -> world.update(0));
        }
    }

    @Test void signedBindScaleIsPreservedAndShearedAnimatedBindIsRejected() {
        var source = model();
        var nodes = new ArrayList<>(source.nodes());
        nodes.set(1, new AnimatedModel.Node("helper", 0, new Matrix4f().translation(0,1,0).scale(-2,3,1)));
        var mirrored = new AnimatedModel(nodes, source.parts(), List.copyOf(source.clips().values()));
        var animator = new Animator(mirrored);
        float[] bind = animator.pose().palette(0);
        animator.play("walk", PlaybackMode.ONCE);
        assertArrayEquals(bind, animator.pose().palette(0), 1e-5f);
        nodes.set(1, new AnimatedModel.Node("helper", 0, new Matrix4f().m10(.5f)));
        assertThrows(IllegalArgumentException.class, () -> new AnimatedModel(nodes, source.parts(), List.copyOf(source.clips().values())));
    }

    @Test void exactLoopBoundaryZeroDeltaSingleKeysAndOverflowHaveDefinedBehavior() {
        try (var world = new World()) {
            world.addSystem(new AnimationSystem());
            var source = model();
            var clip = new AnimationClip("single", 2, List.of(new AnimationClip.NodeTrack(1,
                    new AnimationClip.Keys(new double[] {1}, new float[] {4,1,0}, 3), null, null)));
            var model = new AnimatedModel(source.nodes(), source.parts(), List.of(clip));
            var animator = attach(world, model); animator.play("single", PlaybackMode.LOOP);
            assertEquals(4, joint(animator).m30(), 1e-6);
            world.update(0); assertEquals(0, animator.time());
            world.update(2); assertEquals(0, animator.time());
            animator.seek(1.9); assertEquals(4, joint(animator).m30(), 1e-6);
            animator.setSpeed(Double.MAX_VALUE);
            assertThrows(IllegalArgumentException.class, () -> world.update(2));
            assertEquals(1.9, animator.time());
        }
    }

    @Test void keyDataAndWeightsAreCopiedAndInvalidValuesAreRejected() {
        double[] times = {0,2}; float[] values = {0,0,0, 2,0,0};
        var keys = new AnimationClip.Keys(times, values, 3);
        times[0] = 100; values[0] = 100; keys.times()[0] = 100; keys.values()[0] = 100;
        assertEquals(0, keys.times()[0]); assertEquals(0, keys.values()[0]);
        var source = model(); var part = source.parts().getFirst();
        int[] ids = part.jointIds(); float[] weights = part.weights();
        ids[0] = 100; weights[0] = 100;
        assertEquals(0, part.jointIds()[0]); assertEquals(1, part.weights()[0]);
        assertThrows(IllegalArgumentException.class, () -> new AnimationClip.Keys(new double[] {Double.NaN}, new float[3], 3));
        assertThrows(IllegalArgumentException.class, () -> new AnimationClip.Keys(new double[] {0}, new float[] {Float.NaN,0,0}, 3));
        assertThrows(IllegalArgumentException.class, () -> new AnimationClip("bad", 0, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new AnimationClip("bad", 1,
                List.of(new AnimationClip.NodeTrack(1, keys, null, null))));
        assertThrows(IllegalArgumentException.class, () -> new AnimatedModel.Part(part.geometry(), 3, part.joints(), ids, weights));
        var large = new AnimationClip.Keys(new double[] {0}, new float[] {Float.MAX_VALUE,0,0,Float.MAX_VALUE}, 4);
        assertEquals((float) Math.sqrt(.5), large.values()[0], 1e-6);
        assertThrows(UnsupportedOperationException.class, () -> source.clips().clear());
        assertThrows(UnsupportedOperationException.class, () -> source.nodes().clear());
    }
}
