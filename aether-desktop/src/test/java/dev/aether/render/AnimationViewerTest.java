package dev.aether.render;

import dev.aether.animation.*;
import dev.aether.demo.AnimationViewer;
import dev.aether.scene.Transform;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class AnimationViewerTest {
    @TempDir Path directory;
    @Test void createsAndAnimatesFittedDemoSceneWithoutGl() throws Exception {
        var model = AssimpModelLoader.load(AssimpModelLoaderTest.fixture(directory));
        try (var world = AnimationViewer.createWorld(model)) {
            assertEquals(1, world.entityCount());
            var entity = world.entities().getFirst();
            assertSame(model, world.get(entity, AnimatedModel.class).orElseThrow());
            assertTrue(world.get(entity, Transform.class).orElseThrow().scale().x() > 0);
            var animator = world.get(entity, Animator.class).orElseThrow();
            animator.play("Move", PlaybackMode.LOOP); world.update(.5);
            assertEquals(.5, animator.time());
        }
    }
}
