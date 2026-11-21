package dev.aether.render;

import dev.aether.ecs.World;
import dev.aether.game.GamePresentation;
import dev.aether.math.Vec3;
import dev.aether.scene.Transform;
import java.util.List;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WorldPromptLayoutTest {
    @Test void followsAnchorAndCameraAndUsesLogicalPixelsWithoutMutatingMatrices() {
        try (var world = new World()) {
            var player = world.create("Player");
            world.add(player, Transform.identity());
            var prompt = new GamePresentation.WorldPrompt(player, new Vec3(0, 1, 0), "E");
            var projection = new Matrix4f().ortho(-5, 5, -5, 5, .1f, 100);
            var before = new Matrix4f(projection);
            var view = new Matrix4f().lookAt(0, 0, 10, 0, 0, 0, 0, 1, 0);
            var result = WorldPromptLayout.project(world, List.of(prompt), projection, view, 800, 600).getFirst();
            assertEquals(400, result.x(), .001); assertEquals(240, result.y(), .001);
            world.add(player, Transform.identity().withPosition(new Vec3(1, 0, 0)));
            result = WorldPromptLayout.project(world, List.of(prompt), projection, view, 800, 600).getFirst();
            assertEquals(480, result.x(), .001);
            var movedView = new Matrix4f().lookAt(1, 0, 10, 1, 0, 0, 0, 1, 0);
            result = WorldPromptLayout.project(world, List.of(prompt), projection, movedView, 800, 600).getFirst();
            assertEquals(400, result.x(), .001);
            assertEquals(before, projection);
            world.destroy(player);
            assertTrue(WorldPromptLayout.project(world, List.of(prompt), projection, view, 800, 600).isEmpty());
        }
    }

    @Test void perspectiveHidesBehindCameraOutsideFrustumAndMissingTransforms() {
        try (var world = new World()) {
            var player = world.create("Player");
            var prompt = new GamePresentation.WorldPrompt(player, Vec3.ZERO, "E");
            var projection = new Matrix4f().perspective((float) Math.toRadians(60), 1, .1f, 100);
            var view = new Matrix4f();
            for (var position : List.of(new Vec3(0, 0, 1), new Vec3(0, 0, -.01), new Vec3(0, 0, -101),
                    new Vec3(50, 0, -2), new Vec3(0, 50, -2), new Vec3(Double.NaN, 0, -2))) {
                world.add(player, Transform.identity().withPosition(position));
                assertTrue(WorldPromptLayout.project(world, List.of(prompt), projection, view, 600, 600).isEmpty());
            }
            world.add(player, Transform.identity().withPosition(new Vec3(0, 0, -2)));
            var point = WorldPromptLayout.project(world, List.of(prompt), projection, view, 600, 600).getFirst();
            assertEquals(300, point.x()); assertEquals(300, point.y());
            world.remove(player, Transform.class);
            assertTrue(WorldPromptLayout.project(world, List.of(prompt), projection, view, 600, 600).isEmpty());
            assertThrows(IllegalArgumentException.class, () -> WorldPromptLayout.project(world, List.of(prompt), projection, view, 0, 600));
        }
    }
}
