package dev.aether;

import dev.aether.animation.*;
import dev.aether.editor.EditorProjects;
import dev.aether.game.*;
import dev.aether.render.MeshTransform;
import dev.aether.render.MeshRenderer;
import dev.aether.scene.EntitySelector;
import dev.aether.scene.Transform;
import dev.aether.state.StateMachine;
import java.nio.file.*;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import static org.junit.jupiter.api.Assertions.*;

/** Opt-in packaged-module test after building the optional local cat example. No graphics context. */
@EnabledIfSystemProperty(named="aether.test.catplayer",matches="true")
class AnimatedPlayerProjectTest {
    @Test void editorLoadsActualRiggedPlayerFromGameJarAndSavedSceneThenRunsAndStopsIt() {
        Path project = Path.of("../examples/my-devilish-cat/my-devilish-cat.aetherproj");
        assertTrue(Files.isRegularFile(project));
        try (var projects = new EditorProjects()) {
            projects.requestOpen(project); projects.update(0);
            assertTrue(projects.error().isEmpty(),() -> projects.error().toString());
            var session = projects.activeSession().orElseThrow(); var world = session.world();
            var player = EntitySelector.tagged("player").resolve(world).getFirst();
            var model = world.get(player,AnimatedModel.class).orElseThrow();
            var animator = world.get(player,Animator.class).orElseThrow();
            assertEquals(24,model.parts().getFirst().joints().size());
            var maps = model.parts().getFirst().textures();
            assertNotNull(maps.baseColor()); assertNotNull(maps.normal()); assertNotNull(maps.metallicRoughness());
            assertTrue(world.get(player,MeshRenderer.class).orElseThrow().meshId().endsWith(".glb"));
            var fit = world.get(player,MeshTransform.class).orElseThrow().local();
            assertEquals(-1,model.bindBounds().minimum().y()*fit.scale().y()+fit.position().y(),1e-5);
            assertEquals(1,model.bindBounds().maximum().y()*fit.scale().y()+fit.position().y(),1e-5);
            session.engine().resume(); projects.update(2);
            var machine = world.get(player,StateMachine.class).orElseThrow();
            assertEquals("stand",machine.current()); assertTrue(animator.currentClip().isEmpty());
            // Saved scene positions are user-authored; exercise locomotion away from the room walls.
            world.add(player,world.get(player,Transform.class).orElseThrow().withPosition(new dev.aether.math.Vec3(0,-.2,0)));
            double x = world.get(player,Transform.class).orElseThrow().position().x();
            projects.input(new GameInput(Set.of(GameKey.D),Set.of(GameKey.D))); projects.update(.1);
            assertEquals("running",machine.current()); assertEquals("Running",animator.currentClip().orElseThrow());
            assertEquals(x+.4,world.get(player,Transform.class).orElseThrow().position().x(),1e-8);
            projects.update(.1); assertEquals(.2,animator.time(),1e-8);
            projects.input(GameInput.empty()); projects.update(.1);
            assertEquals("stand",machine.current()); assertTrue(animator.currentClip().isEmpty());
            assertTrue(projects.error().isEmpty(),() -> projects.error().toString());
        }
    }
}
