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
