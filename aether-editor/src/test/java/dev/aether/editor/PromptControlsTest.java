package dev.aether.editor;

import dev.aether.Aether;
import dev.aether.game.GamePresentation;
import dev.aether.game.NearbyPromptScript;
import dev.aether.game.Prompt;
import dev.aether.scene.Tags;
import dev.aether.scene.Transform;
import dev.aether.script.ScriptComponent;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PromptControlsTest {
    @Test void authoredPromptWorksWithoutAGameModuleAndCanBeDeleted() {
        try (var engine = Aether.createEngine()) {
            var world = engine.world();
            var player = world.create("Player");
            world.add(player, Transform.identity()); world.add(player, new Tags(Set.of("player")));
            var chair = world.create("Chair");
            world.add(chair, Transform.identity()); world.add(chair, new Tags(Set.of("interactable")));
            var entity = PromptControls.create(world);
            assertFalse(world.get(entity, Prompt.class).orElseThrow().visible());
            assertInstanceOf(NearbyPromptScript.class, world.get(entity, ScriptComponent.class).orElseThrow().script());
            engine.start(); engine.tick(0);
            assertEquals(1, GamePresentation.empty().withScenePrompts(world).prompts().size());
            world.destroy(entity); engine.tick(0);
            assertTrue(GamePresentation.empty().withScenePrompts(world).prompts().isEmpty());
        }
    }
}
