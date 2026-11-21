package dev.aether.project;

import dev.aether.animation.AnimationStage;
import dev.aether.state.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class StateGraphPersistenceTest {
    @TempDir Path directory;

    private StateGraph graph() {
        var loop = new AnimationStage(AnimationStage.Mode.LOOP, 1, 1, 1);
        return new StateGraph("Free", List.of(new StateDefinition("Free", loop, null, Map.of("Z", "Study")),
                new StateDefinition("Study", loop, null, Map.of())));
    }

    @Test void moduleAndAuthoredStateGraphsRoundTripConfigurationWithoutPlaybackOrCallbacks() throws Exception {
        Path manifest = directory.resolve("Game.aetherproj");
        Files.createDirectory(directory.resolve("assets"));
        new ProjectSerializer().write(manifest, ProjectConfig.create("Game", Path.of("assets")));
        try (var manager = new ProjectManager(session -> {
            var player = session.world().create("Player");
            session.world().add(player, new StateMachine(graph()));
        })) {
            manager.requestOpen(manifest); manager.applyPending();
            var session = manager.activeSession().orElseThrow();
            var player = session.world().entities().getFirst();
            var authored = session.world().create("Authored");
            session.world().add(authored, new StateMachine(graph()));
            session.world().get(player, StateMachine.class).orElseThrow().trigger(session.world(), player, "Z");
            manager.tick(.25);
            var serializer = new SceneSerializer(); serializer.save(session);
            String json = Files.readString(serializer.sceneFile(session));
            assertTrue(json.contains("stateGraph"));
            assertFalse(json.contains("elapsed")); assertFalse(json.contains("listener")); assertFalse(json.contains("owner"));
            manager.requestOpen(manifest); manager.applyPending();
            session = manager.activeSession().orElseThrow();
            assertEquals(2, session.world().view(StateMachine.class).size());
            for (var machine : session.world().view(StateMachine.class).values()) {
                assertEquals(graph(), machine.graph()); assertEquals("Free", machine.current()); assertEquals(0, machine.elapsed());
            }
            session.world().remove(player, StateMachine.class);
            serializer.save(session);
            manager.requestOpen(manifest); manager.applyPending();
            assertTrue(manager.activeSession().orElseThrow().world().get(player, StateMachine.class).isEmpty());
        }
    }

    @Test void invalidStateTargetsRejectLoadWithoutReplacingActiveSession() throws Exception {
        Path manifest = directory.resolve("Game.aetherproj");
        Files.createDirectory(directory.resolve("assets"));
        new ProjectSerializer().write(manifest, ProjectConfig.create("Game", Path.of("assets")));
        try (var manager = new ProjectManager(session -> {
            var player = session.world().create("Player"); session.world().add(player, new StateMachine(graph()));
        })) {
            manager.requestOpen(manifest); manager.applyPending();
            var session = manager.activeSession().orElseThrow();
            var serializer = new SceneSerializer(); serializer.save(session);
            var file = serializer.sceneFile(session);
            Files.writeString(file, Files.readString(file).replace("\"Z\": \"Study\"", "\"Z\": \"Missing\""));
            manager.requestOpen(manifest);
            assertThrows(java.io.IOException.class, manager::applyPending);
            assertSame(session, manager.activeSession().orElseThrow());
        }
    }
}
