package io.github.thefakedevs.taczextras.client.audio;

/** Extra attenuation on top of TaCZ's own gun-pack volume and audible radius. */
public record ShotAcoustics(Tone tone, float gain) {
    // Only the rendered PCM is quantized. Never cache buffers by distance, player or raw gain.
    public record Tone(int step) {
        public static final int STEPS = 12;

        public Tone {
            if (step < 0 || step > STEPS) throw new IllegalArgumentException("Invalid shot tone");
        }

        public boolean dry() { return step == 0; }
        public double amount() { return (double) step / STEPS; }
    }

    /** Fraction of the direct sound obstructed. A single block contributes about 25%. */
    public static double obstruction(double solidBlocks) {
        return -Math.expm1(-Math.max(0, solidBlocks) / 3.5);
    }

    public static ShotAcoustics at(double distance, double obstruction) {
        double cover = Math.clamp(obstruction, 0, 1);
        double beyond = Math.max(0, distance - 20);
        double distanceGain = 1 / Math.hypot(1, beyond / 32);
        double wallGain = Math.pow(10, -8 * cover / 20);
        double amount = 1 - (1 - cover) * Math.exp(-beyond / 86);
        return new ShotAcoustics(new Tone((int) Math.round(amount * Tone.STEPS)),
                (float) (distanceGain * wallGain));
    }

    /** Smooth successive shots from one emitter. The first shot after a pause uses current geometry. */
    public static final class Burst {
        private long previous;
        private double cover;
        private boolean started;

        public double update(double current, long now) {
            long elapsed = now - previous;
            if (!started || elapsed < 0 || elapsed >= 450_000_000L) {
                cover = current;
                started = true;
            } else {
                cover += (current - cover) * -Math.expm1(-elapsed / 115_000_000.0);
            }
            previous = now;
            return cover;
        }
    }
}
