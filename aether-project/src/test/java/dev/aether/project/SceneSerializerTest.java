package dev.aether.project;

import dev.aether.math.Vec3;
import dev.aether.scene.Transform;
import java.nio.file.*;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class SceneSerializerTest {
    @TempDir Path temporary;

    @Test void authoredPromptsAndSensorsRoundTripWithoutRuntimeMatchesOrEntityIdReferences() throws IOException {
        Files.createDirectory(temporary.resolve("assets"));
        Path manifest = temporary.resolve("Game.aetherproj");
        new ProjectSerializer().write(manifest, ProjectConfig.create("Game", Path.of("assets")));
        try (var manager = new ProjectManager(session -> { })) {
            manager.requestOpen(manifest); manager.applyPending();
            var session = manager.activeSession().orElseThrow();
            var world = session.world();
            var player = world.create("Player");
            world.add(player, Transform.identity());
            var chair = world.create("Chair");
            world.add(chair, Transform.identity());
            var prompt = world.create("Interaction Prompt");
            var selector = dev.aether.scene.EntitySelector.named("Player");
            world.add(prompt, new dev.aether.game.Prompt(selector, new Vec3(0, 2, 0), "E — Sit", false));
            world.add(prompt, new dev.aether.scene.ProximitySensor(selector, dev.aether.scene.EntitySelector.named("Chair"), 2, 2.25));
            world.add(prompt, new dev.aether.script.ScriptComponent(new dev.aether.game.NearbyPromptScript()));
            manager.tick(0);
            assertTrue(world.get(prompt, dev.aether.scene.ProximitySensor.class).orElseThrow().isNear());
            var serializer = new SceneSerializer();
            serializer.save(session);
            String json = Files.readString(serializer.sceneFile(session));
            assertFalse(json.contains("matches"));
            manager.requestOpen(manifest); manager.applyPending();
            world = manager.activeSession().orElseThrow().world();
            prompt = world.entities().getLast();
            var sensor = world.get(prompt, dev.aether.scene.ProximitySensor.class).orElseThrow();
            assertFalse(sensor.isNear());
            assertEquals(2.25, sensor.exitRadius());
            assertEquals(selector, sensor.observer());
            assertEquals("E — Sit", world.get(prompt, dev.aether.game.Prompt.class).orElseThrow().text());
            assertInstanceOf(dev.aether.game.NearbyPromptScript.class,
                    world.get(prompt, dev.aether.script.ScriptComponent.class).orElseThrow().script());
            manager.tick(0);
            assertTrue(sensor.isNear());
            world.destroy(prompt);
            serializer.save(manager.activeSession().orElseThrow());
            manager.requestOpen(manifest); manager.applyPending();
            assertTrue(manager.activeSession().orElseThrow().world().view(dev.aether.game.Prompt.class).isEmpty());
        }
    }

    @Test void disablingDefaultScriptOnModulePromptSurvivesReloadAndInvalidSensorRejectsScene() throws IOException {
        Files.createDirectory(temporary.resolve("assets"));
        Path manifest = temporary.resolve("Game.aetherproj");
        new ProjectSerializer().write(manifest, ProjectConfig.create("Game", Path.of("assets")));
        try (var manager = new ProjectManager(session -> {
            var entity = session.world().create("Prompt");
            var selector = dev.aether.scene.EntitySelector.tagged("player");
            session.world().add(entity, new dev.aether.game.Prompt(selector, Vec3.ZERO, "E", false));
            session.world().add(entity, new dev.aether.scene.ProximitySensor(selector, selector, 2, 3));
            session.world().add(entity, new dev.aether.script.ScriptComponent(new dev.aether.game.NearbyPromptScript()));
        })) {
            manager.requestOpen(manifest); manager.applyPending();
            var session = manager.activeSession().orElseThrow();
            session.world().remove(session.world().entities().getFirst(), dev.aether.script.ScriptComponent.class);
            var serializer = new SceneSerializer(); serializer.save(session);
            manager.requestOpen(manifest); manager.applyPending();
            session = manager.activeSession().orElseThrow();
            assertTrue(session.world().view(dev.aether.script.ScriptComponent.class).isEmpty());
            var file = serializer.sceneFile(session);
            Files.writeString(file, Files.readString(file).replace("\"radius\": 2.0", "\"radius\": -1.0"));
            manager.requestOpen(manifest);
            assertThrows(IOException.class, manager::applyPending);
            assertSame(session, manager.activeSession().orElseThrow());
        }
    }

    @Test void moduleEntitiesKeepComponentsAndSystemsWhileEditsAndDeletionsAreRestored() throws IOException {
        Files.createDirectory(temporary.resolve("assets"));
        Path manifest = temporary.resolve("Game.aetherproj");
        new ProjectSerializer().write(manifest, ProjectConfig.create("Game", Path.of("assets")));
        int[] updates = {0};
        try (var manager = new ProjectManager(session -> {
            var entity = session.world().create("Module entity");
            session.world().add(entity, Transform.identity());
            session.world().add(entity, new Marker());
            session.world().create("Delete me");
            session.world().addSystem((world, dt) -> updates[0]++);
        })) {
            manager.requestOpen(manifest); manager.applyPending();
            var session = manager.activeSession().orElseThrow();
            var entity = session.world().entities().getFirst();
            session.world().rename(entity, "Renamed");
            session.world().add(entity, Transform.identity().withPosition(new Vec3(1, 2, 3)));
            session.world().destroy(session.world().entities().getLast());
            new SceneSerializer().save(session);
            manager.requestOpen(manifest); manager.applyPending();
            session = manager.activeSession().orElseThrow();
            assertEquals(1, session.world().entityCount());
            entity = session.world().entities().getFirst();
            assertEquals("Renamed", session.world().nameOf(entity));
            assertEquals(new Vec3(1, 2, 3), session.world().get(entity, Transform.class).orElseThrow().position());
            assertTrue(session.world().get(entity, Marker.class).isPresent());
            manager.tick(0); assertEquals(1, updates[0]);
            Files.writeString(new SceneSerializer().sceneFile(session), "{broken");
            manager.requestOpen(manifest);
            assertThrows(IOException.class, manager::applyPending);
            assertSame(session, manager.activeSession().orElseThrow());
        }
    }

    private record Marker() implements dev.aether.ecs.Component { }
}
