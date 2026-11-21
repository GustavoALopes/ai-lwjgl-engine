package dev.aether.state;

import dev.aether.ecs.*;

/** Runs after scripts so input can trigger state entry before animation advances. */
public final class StateMachineSystem implements WorldSystem {
    @Override public void update(World world, double dt) {
        world.view(StateMachine.class).forEach((entity, machine) -> machine.update(world, entity, dt));
    }
}
