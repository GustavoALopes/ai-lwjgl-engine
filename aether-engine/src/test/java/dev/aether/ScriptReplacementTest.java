package dev.aether;

import dev.aether.ecs.*;
import dev.aether.scene.Transform;
import dev.aether.script.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ScriptReplacementTest {
    @Test void removesComponentsAfterIterationAndValidatesLifecycle() {
        var world = new World();
        var entity = world.create("Entity");
        world.add(entity, Transform.identity());
        world.addSystem((w, dt) -> {
            w.remove(entity, Transform.class);
            assertTrue(w.get(entity, Transform.class).isPresent());
        });
        world.update(0);
        assertTrue(world.get(entity, Transform.class).isEmpty());
        assertThrows(NullPointerException.class, () -> world.remove(entity, null));
        assertThrows(IllegalArgumentException.class, () -> world.remove(new Entity(999), Transform.class));
        world.close();
        assertThrows(IllegalStateException.class, () -> world.remove(entity, Transform.class));
    }

    @Test void replacementAndRemovalDestroyPreviousScriptExactlyOnce() {
        var events = new ArrayList<String>();
        try (var world = new World()) {
            var entity = world.create("Prompt");
            world.addSystem(new ScriptSystem());
            world.add(entity, new ScriptComponent(script("a", events)));
            world.update(0);
            world.add(entity, new ScriptComponent(script("b", events)));
            world.update(0);
            world.remove(entity, ScriptComponent.class);
            world.update(0); world.update(0);
        }
        assertEquals(List.of("a create", "a update", "a destroy", "b create", "b update", "b destroy"), events);
    }

    private static Script script(String name, List<String> events) {
        return new Script() {
            @Override public void onCreate(World w, Entity e) { events.add(name + " create"); }
            @Override public void onUpdate(World w, Entity e, double dt) { events.add(name + " update"); }
            @Override public void onDestroy(World w, Entity e) { events.add(name + " destroy"); }
        };
    }
}
