package dev.aether;

import dev.aether.ecs.*;
import dev.aether.game.*;
import dev.aether.math.Vec3;
import dev.aether.scene.*;
import dev.aether.script.*;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ProximityPromptTest {
    @Test void genericSensorReportsAllMatchesAndHysteresisWithoutCreatingUi() {
        try (var world = new World()) {
            var player = positioned(world, "Player", 0);
            world.add(player, new Tags(Set.of("player", "interactable")));
            var chair = positioned(world, "Chair", 2);
            var table = positioned(world, "Table", -2);
            world.add(chair, new Tags(Set.of("interactable")));
            world.add(table, new Tags(Set.of("interactable")));
            var unpositioned = world.create("Unpositioned");
            world.add(unpositioned, new Tags(Set.of("interactable")));
            var sensorEntity = world.create("Sensor");
            var sensor = new ProximitySensor(EntitySelector.tagged("player"), EntitySelector.tagged("interactable"), 2, 2.25);
            world.add(sensorEntity, sensor);
            world.addSystem(new ProximitySystem());
            world.update(0);
            var snapshot = sensor.matches();
            assertEquals(List.of(chair, table), snapshot.stream().map(ProximitySensor.Match::entity).toList());
            assertThrows(UnsupportedOperationException.class, () -> snapshot.clear());
            assertEquals(chair, NearbyPromptScript.nearest(world, sensorEntity).orElseThrow());
            world.add(chair, Transform.identity().withPosition(new Vec3(2.2, 0, 0)));
            world.destroy(table);
            world.update(0);
            assertEquals(List.of(chair), sensor.matches().stream().map(ProximitySensor.Match::entity).toList());
            assertEquals(2, snapshot.size());
            world.add(chair, Transform.identity().withPosition(new Vec3(2.3, 0, 0)));
            world.update(0); assertFalse(sensor.isNear());
            world.add(chair, Transform.identity().withPosition(new Vec3(2.2, 0, 0)));
            world.update(0); assertFalse(sensor.isNear(), "Exit radius cannot activate a new match");
            assertTrue(world.view(Prompt.class).isEmpty());
        }
    }

    @Test void missingOrReplacedObserverClearsStateAndResolvesNamesAndTagsInCreationOrder() {
        try (var world = new World()) {
            world.create("Player"); // Unpositioned matches cannot shadow usable anchors.
            var player = positioned(world, "Player", 0);
            var chair = positioned(world, "Chair", 1);
            var sensor = new ProximitySensor(EntitySelector.named("Player"), EntitySelector.named("Chair"), 1, 2);
            world.add(world.create("Sensor"), sensor);
            world.addSystem(new ProximitySystem());
            world.update(0); assertEquals(player, sensor.source().orElseThrow()); assertTrue(sensor.isNear());
            world.destroy(player);
            world.update(0); assertTrue(sensor.source().isEmpty()); assertFalse(sensor.isNear());
            positioned(world, "Player", 2.5);
            world.update(0); assertFalse(sensor.isNear(), "A replacement observer must not inherit hysteresis");
            assertEquals(List.of(chair), EntitySelector.named("Chair").resolve(world));
        }
    }

    @Test void scriptsControlVisibilityAndTextWhilePresentationRemainsAnImmutableSnapshot() {
        try (var engine = Aether.createEngine()) {
            var world = engine.world();
            var player = positioned(world, "Player", 0);
            var chair = positioned(world, "Chair", 1);
            var promptEntity = world.create("Prompt");
            var selector = EntitySelector.named("Player");
            world.add(promptEntity, new Prompt(selector, new Vec3(0, 2, 0), "E", false));
            world.add(promptEntity, new ProximitySensor(selector, EntitySelector.named("Chair"), 2, 2.25));
            world.add(promptEntity, new ScriptComponent(new NearbyPromptScript()));
            engine.start(); engine.tick(0);
            assertTrue(world.get(promptEntity, Prompt.class).orElseThrow().visible());
            var snapshot = GamePresentation.empty().withScenePrompts(world);
            assertEquals(player, snapshot.prompts().getFirst().anchor());
            assertThrows(UnsupportedOperationException.class, () -> snapshot.prompts().clear());
            world.add(promptEntity, new ScriptComponent(new Script() {
                @Override public void onUpdate(World w, Entity e, double dt) {
                    w.add(e, w.get(e, Prompt.class).orElseThrow().withText("Requires key").withVisible(true));
                }
            }));
            world.destroy(chair); engine.tick(0);
            assertEquals("Requires key", GamePresentation.empty().withScenePrompts(world).prompts().getFirst().text());
            assertEquals("E", snapshot.prompts().getFirst().text());
            world.remove(promptEntity, ScriptComponent.class);
            world.add(promptEntity, world.get(promptEntity, Prompt.class).orElseThrow().withVisible(false));
            engine.tick(0);
            assertTrue(GamePresentation.empty().withScenePrompts(world).prompts().isEmpty());
            world.add(promptEntity, world.get(promptEntity, Prompt.class).orElseThrow().withVisible(true));
            world.destroy(player);
            assertTrue(GamePresentation.empty().withScenePrompts(world).prompts().isEmpty());
            world.destroy(promptEntity); engine.tick(0);
            assertTrue(GamePresentation.empty().withScenePrompts(world).prompts().isEmpty());
        }
    }

    @Test void defaultPromptHidesWhenNoCandidateOrTargetRemains() {
        try (var engine = Aether.createEngine()) {
            var world = engine.world();
            var player = positioned(world, "Player", 0);
            var chair = positioned(world, "Chair", 1);
            var entity = world.create("Prompt");
            world.add(entity, new Prompt(EntitySelector.named("Player"), Vec3.ZERO, "E", false));
            world.add(entity, new ProximitySensor(EntitySelector.named("Player"), EntitySelector.named("Chair"), 2, 2));
            world.add(entity, new ScriptComponent(new NearbyPromptScript()));
            engine.start(); engine.tick(0);
            assertTrue(world.get(entity, Prompt.class).orElseThrow().visible());
            world.destroy(chair); engine.tick(0);
            assertFalse(world.get(entity, Prompt.class).orElseThrow().visible());
            positioned(world, "Chair", 1); engine.tick(0);
            assertTrue(world.get(entity, Prompt.class).orElseThrow().visible());
            world.destroy(player); engine.tick(0);
            assertFalse(world.get(entity, Prompt.class).orElseThrow().visible());
        }
    }

    @Test void validatesConfiguration() {
        var player = EntitySelector.named("Player");
        assertThrows(IllegalArgumentException.class, () -> EntitySelector.tagged(" "));
        assertThrows(NullPointerException.class, () -> new EntitySelector(null, "Player"));
        for (double invalid : new double[] {-1, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> new ProximitySensor(player, player, invalid, 2));
            assertThrows(IllegalArgumentException.class, () -> new ProximitySensor(player, player, 0, invalid));
        }
        assertThrows(IllegalArgumentException.class, () -> new ProximitySensor(player, player, 3, 2));
        assertThrows(IllegalArgumentException.class, () -> new Prompt(player, Vec3.ZERO, "", true));
        assertThrows(IllegalArgumentException.class, () -> new Prompt(player, new Vec3(Double.NaN, 0, 0), "E", true));
        assertThrows(IllegalArgumentException.class, () -> new GamePresentation.WorldPrompt(new Entity(1), Vec3.ZERO, ""));
    }

    private static Entity positioned(World world, String name, double x) {
        var entity = world.create(name);
        world.add(entity, Transform.identity().withPosition(new Vec3(x, 0, 0)));
        return entity;
    }
}
