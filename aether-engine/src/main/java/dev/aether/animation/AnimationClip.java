package dev.aether.animation;

import java.util.*;
import org.joml.*;
import java.lang.Math;

/** Immutable node animation. All key times and duration are seconds. */
public record AnimationClip(String name, double duration, List<NodeTrack> tracks) {
    public AnimationClip {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Clip name must not be blank");
        if (!Double.isFinite(duration) || duration <= 0) throw new IllegalArgumentException("Invalid clip duration");
        tracks = List.copyOf(tracks);
        var nodes = new HashSet<Integer>();
        for (var track : tracks) {
            if (!nodes.add(track.node())) throw new IllegalArgumentException("Duplicate node track");
            for (var keys : new Keys[] {track.translation(), track.rotation(), track.scale()})
                if (keys != null && keys.lastTime() > duration + 1e-6)
                    throw new IllegalArgumentException("Key exceeds clip duration");
        }
    }

    /** A null key sequence keeps that part of the node's bind transform. */
    public record NodeTrack(int node, Keys translation, Keys rotation, Keys scale) {
        public NodeTrack {
            if (node < 0) throw new IllegalArgumentException("Negative node index");
            if (translation != null && translation.components != 3 || rotation != null && rotation.components != 4
                    || scale != null && scale.components != 3) throw new IllegalArgumentException("Wrong track dimensions");
        }
    }

    /** Three-component vector or XYZW quaternion keys, using linear/shortest-path slerp interpolation. */
    public static final class Keys {
        private final double[] times;
        private final float[] values;
        private final int components;

        public Keys(double[] times, float[] values, int components) {
            this.times = times.clone();
            this.values = values.clone();
            this.components = components;
            if ((components != 3 && components != 4) || times.length == 0
                    || values.length != Math.multiplyExact(times.length, components))
                throw new IllegalArgumentException("Invalid key dimensions");
            for (int i = 0; i < this.times.length; i++) {
                if (!Double.isFinite(this.times[i]) || this.times[i] < 0 || i > 0 && this.times[i] <= this.times[i - 1])
                    throw new IllegalArgumentException("Key times must be finite, non-negative and strictly increasing");
            }
            for (float value : this.values) if (!Float.isFinite(value)) throw new IllegalArgumentException("Non-finite key");
            if (components == 4) {
                for (int i = 0; i < this.values.length; i += 4) {
                    double squared = 0;
                    for (int k = 0; k < 4; k++) squared += (double) this.values[i + k] * this.values[i + k];
                    if (!(squared > 0)) throw new IllegalArgumentException("Zero quaternion");
                    double length = Math.sqrt(squared);
                    for (int k = 0; k < 4; k++) this.values[i + k] = (float) (this.values[i + k] / length);
                }
            }
        }

        public double[] times() { return times.clone(); }
        public float[] values() { return values.clone(); }
        public int components() { return components; }
        double lastTime() { return times[times.length - 1]; }

        private int lower(double time) {
            int found = Arrays.binarySearch(times, time);
            return found >= 0 ? found : Math.max(0, -found - 2);
        }

        void sample(double time, Vector3f vector, Quaternionf quaternion) {
            int left = lower(time), right = Math.min(left + 1, times.length - 1);
            float alpha = right == left ? 0 : (float) Math.max(0, Math.min(1, (time - times[left]) / (times[right] - times[left])));
            int a = left * components, b = right * components;
            if (components == 3) vector.set(values[a], values[a + 1], values[a + 2])
                    .lerp(new Vector3f(values[b], values[b + 1], values[b + 2]), alpha);
            else quaternion.set(values[a], values[a + 1], values[a + 2], values[a + 3])
                    .slerp(new Quaternionf(values[b], values[b + 1], values[b + 2], values[b + 3]), alpha).normalize();
        }
    }
}
