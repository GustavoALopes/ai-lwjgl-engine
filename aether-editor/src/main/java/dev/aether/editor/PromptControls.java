package dev.aether.editor;

import dev.aether.ecs.Entity;
import dev.aether.ecs.World;
import dev.aether.game.NearbyPromptScript;
import dev.aether.game.Prompt;
import dev.aether.math.Vec3;
import dev.aether.scene.EntitySelector;
import dev.aether.scene.ProximitySensor;
import dev.aether.script.ScriptComponent;
import imgui.ImGui;
import imgui.type.ImString;

/** Authoring controls for optional prompt entities and generic proximity sensors. */
final class PromptControls {
    private Entity selected;
    private final ImString anchor = new ImString(256), observer = new ImString(256), candidates = new ImString(256),
            text = new ImString(512);
    private boolean anchorTag, observerTag, candidatesTag;
    private final float[] offset = new float[3], radius = new float[1], exitRadius = new float[1];
    private String error;

    void reset() { selected = null; error = null; }

    static Entity create(World world) {
        var entity = world.create("Interaction Prompt");
        var player = EntitySelector.tagged("player");
        world.add(entity, new Prompt(player, new Vec3(0, 2, 0), "E", false));
        world.add(entity, new ProximitySensor(player, EntitySelector.tagged("interactable"), 2, 2.25));
        world.add(entity, new ScriptComponent(new NearbyPromptScript()));
        return entity;
    }

    void draw(World world, Entity entity, Runnable changed) {
        var prompt = world.get(entity, Prompt.class).orElse(null);
        var sensor = world.get(entity, ProximitySensor.class).orElse(null);
        if (prompt == null && sensor == null) { selected = null; return; }
        if (!entity.equals(selected)) {
            selected = entity;
            error = null;
            if (prompt != null) {
                anchor.set(prompt.anchor().value()); anchorTag = prompt.anchor().kind() == EntitySelector.Kind.TAG;
                text.set(prompt.text());
                offset[0] = (float) prompt.offset().x(); offset[1] = (float) prompt.offset().y(); offset[2] = (float) prompt.offset().z();
            }
            if (sensor != null) {
                observer.set(sensor.observer().value()); observerTag = sensor.observer().kind() == EntitySelector.Kind.TAG;
                candidates.set(sensor.candidates().value()); candidatesTag = sensor.candidates().kind() == EntitySelector.Kind.TAG;
                radius[0] = (float) sensor.radius(); exitRadius[0] = (float) sensor.exitRadius();
            }
        }
        ImGui.separator();
        if (prompt != null) {
            ImGui.text("World-anchored prompt");
            ImGui.inputText("Anchor", anchor);
            if (ImGui.checkbox("Anchor by tag", anchorTag)) anchorTag = !anchorTag;
            ImGui.inputText("Prompt text", text);
            ImGui.dragFloat3("Head offset", offset, .05f);
            if (ImGui.checkbox("Visible", prompt.visible())) { world.add(entity, prompt.withVisible(!prompt.visible())); changed.run(); }
            var script = world.get(entity, ScriptComponent.class).orElse(null);
            boolean automatic = script != null && script.script() instanceof NearbyPromptScript;
            if (ImGui.checkbox("Use nearby prompt script", automatic)) {
                if (automatic) world.remove(entity, ScriptComponent.class);
                else if (script == null) world.add(entity, new ScriptComponent(new NearbyPromptScript()));
                else { error = "Remove the custom script in game code before attaching the default script."; return; }
                changed.run();
            }
            if (automatic) ImGui.textWrapped("The script controls visibility. Disable it for manual visibility or attach a custom game script.");
        }
        if (sensor != null) {
            ImGui.text("Proximity sensor");
            ImGui.inputText("Observer", observer);
            if (ImGui.checkbox("Observer by tag", observerTag)) observerTag = !observerTag;
            ImGui.inputText("Nearby objects", candidates);
            if (ImGui.checkbox("Objects by tag", candidatesTag)) candidatesTag = !candidatesTag;
            ImGui.dragFloat("Enter radius", radius, .05f);
            ImGui.dragFloat("Exit radius", exitRadius, .05f);
            ImGui.text("Nearby matches: " + sensor.matches().size());
        }
        if (ImGui.button("Apply prompt / sensor settings")) {
            try {
                var editedPrompt = prompt == null ? null : new Prompt(selector(anchorTag, anchor),
                        new Vec3(offset[0], offset[1], offset[2]), text.get(), prompt.visible(), prompt.style());
                var editedSensor = sensor == null ? null : new ProximitySensor(selector(observerTag, observer),
                        selector(candidatesTag, candidates), radius[0], exitRadius[0]);
                if (editedPrompt != null) world.add(entity, editedPrompt);
                if (editedSensor != null) world.add(entity, editedSensor);
                error = null;
                changed.run();
            } catch (IllegalArgumentException failure) { error = failure.getMessage(); }
        }
        if (error != null) ImGui.textWrapped(error);
    }

    private static EntitySelector selector(boolean tag, ImString value) {
        return new EntitySelector(tag ? EntitySelector.Kind.TAG : EntitySelector.Kind.NAME, value.get());
    }
}
