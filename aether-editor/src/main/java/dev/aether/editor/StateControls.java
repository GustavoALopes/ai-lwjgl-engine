package dev.aether.editor;

import dev.aether.animation.AnimationStage;
import dev.aether.ecs.*;
import dev.aether.state.*;
import imgui.ImGui;
import imgui.flag.ImGuiCond;
import imgui.type.ImString;
import java.util.*;

/** Modal authoring for an entity's state graph. Applying creates fresh playback state. */
final class StateControls {
    private final ImString initial = new ImString(128);
    private final List<Row> rows = new ArrayList<>();
    private String error;

    static final class Row {
        final ImString name = new ImString(128), next = new ImString(128), events = new ImString(2048);
        final float[] duration = {1}, from = {1}, to = {1};
        boolean loop = true;

        Row(StateDefinition definition) {
            name.set(definition.name());
            next.set(definition.onComplete() == null ? "" : definition.onComplete());
            var clip = definition.animation();
            duration[0] = (float) clip.duration(); from[0] = (float) clip.fromOpacity(); to[0] = (float) clip.toOpacity();
            loop = clip.mode() == AnimationStage.Mode.LOOP;
            events.set(String.join(", ", definition.transitions().entrySet().stream()
                    .map(entry -> entry.getKey() + "=" + entry.getValue()).toList()));
        }

        StateDefinition definition() {
            var transitions = new LinkedHashMap<String, String>();
            if (!events.get().isBlank()) for (String rule : events.get().split(",", -1)) {
                String[] pair = rule.split("=", -1);
                if (pair.length != 2 || pair[0].isBlank() || pair[1].isBlank())
                    throw new IllegalArgumentException("Use event=target rules separated by commas");
                if (transitions.putIfAbsent(pair[0].trim(), pair[1].trim()) != null)
                    throw new IllegalArgumentException("Duplicate event: " + pair[0].trim());
            }
            return new StateDefinition(name.get().trim(), new AnimationStage(loop ? AnimationStage.Mode.LOOP
                    : AnimationStage.Mode.TRANSITION, duration[0], from[0], to[0]),
                    next.get().isBlank() ? null : next.get().trim(), transitions);
        }
    }

    static StateGraph defaultGraph() {
        return new StateGraph("Idle", List.of(new StateDefinition("Idle",
                new AnimationStage(AnimationStage.Mode.LOOP, 1, 1, 1), null, Map.of())));
    }

    static StateGraph graph(String initial, List<Row> rows) {
        return new StateGraph(initial.trim(), rows.stream().map(Row::definition).toList());
    }

    void draw(World world, Entity entity, Runnable changed) {
        var machine = world.get(entity, StateMachine.class).orElse(null);
        ImGui.separator();
        if (machine != null) ImGui.text("State: " + machine.current());
        if (ImGui.button(machine == null ? "Add State Component" : "Edit State Graph")) {
            var graph = machine == null ? defaultGraph() : machine.graph();
            initial.set(graph.initial());
            rows.clear();
            graph.states().forEach(definition -> rows.add(new Row(definition)));
            error = null;
            ImGui.openPopup("Entity States");
        }
        if (machine != null) {
            ImGui.sameLine();
            if (ImGui.button("Remove##state")) {
                world.remove(entity, StateMachine.class);
                world.remove(entity, dev.aether.render.Opacity.class);
                changed.run();
            }
        }
        ImGui.setNextWindowSize(740, 570, ImGuiCond.FirstUseEver);
        if (!ImGui.beginPopupModal("Entity States")) return;
        ImGui.textWrapped("Events may only follow the rules listed for the current state. Empty rules ignore all events.");
        ImGui.textWrapped("Transition stages play once; loop stages repeat. Animation currently controls opacity.");
        ImGui.inputText("Initial state", initial);
        ImGui.beginChild("State rows", 0, 350, true);
        int remove = -1;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            ImGui.pushID(i);
            ImGui.separator();
            ImGui.inputText("State name", row.name);
            if (ImGui.checkbox("Loop animation", row.loop)) row.loop = !row.loop;
            ImGui.dragFloat("Duration (seconds)", row.duration, .05f);
            ImGui.dragFloat("Start opacity", row.from, .01f);
            ImGui.dragFloat("End opacity", row.to, .01f);
            if (!row.loop) ImGui.inputText("On completion (optional state)", row.next);
            else row.next.set("");
            ImGui.inputText("Allowed events (Z=FadeOut, cancel=Free)", row.events);
            if (ImGui.button("Delete state")) remove = i;
            ImGui.popID();
        }
        if (remove >= 0) rows.remove(remove);
        ImGui.endChild();
        if (ImGui.button("Add state")) rows.add(new Row(defaultGraph().states().getFirst()));
        if (error != null) ImGui.textWrapped(error);
        if (ImGui.button("Apply")) {
            try {
                world.add(entity, new StateMachine(graph(initial.get(), rows)));
                // Playback starts from the initial state's first sample on the next update.
                world.remove(entity, dev.aether.render.Opacity.class);
                changed.run();
                ImGui.closeCurrentPopup();
            } catch (IllegalArgumentException failure) { error = failure.getMessage(); }
        }
        ImGui.sameLine();
        if (ImGui.button("Cancel")) ImGui.closeCurrentPopup();
        ImGui.endPopup();
    }
}
