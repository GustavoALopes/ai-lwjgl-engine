package dev.aether.state;

/** State-pattern behavior delegated to by an entity's StateMachine. */
public interface State {
    double advance(double elapsed, double dt);
    boolean completed(double elapsed);
}
