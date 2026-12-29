package io.github.thefakedevs.taczextras.client;

import io.github.thefakedevs.taczextras.network.TracerSegments.Style;

/** Standalone JDK check of the actual renderer profiles, including both clamp transitions. */
public final class TracerWidthTest {
    private static int checks;

    private static void equal(double actual, double expected, Style style, String subject) {
        if (!(Math.abs(actual - expected) < 1e-10)) {
            throw new AssertionError(style + " " + subject + ": " + actual + " != " + expected);
        }
        ++checks;
    }

    private static void profile(Style style, double multiplier, double core, double glint,
                                double length, float opacity, double width100, double width300) {
        var tracer = ShooterTracers.Appearance.forStyle(style);
        equal(tracer.coreScale(), core, style, "core");
        equal(tracer.tipScale(), glint, style, "glint");
        equal(tracer.length(), length, style, "length");
        equal(tracer.opacity(), opacity, style, "opacity");
        equal(tracer.halfWidth(100) * 2, width100, style, "100 blocks");
        equal(tracer.halfWidth(300) * 2, width300, style, "300 blocks");
        for (int i = 0; i <= 384 * 4; ++i) {
            double d = i / 4.0;
            double oldWidth = Math.clamp(d * .0015, .035, .48) * multiplier;
            double wide = Math.max(.035, d * .004) * multiplier;
            double expected = switch (style) {
                case HEAVY_RIFLE -> oldWidth;
                case STANDARD, LIGHT -> (oldWidth + wide) / 2;
                case PELLET -> wide;
            };
            equal(tracer.halfWidth(d), expected, style, "half-width at " + d);
        }
    }

    public static void main(String[] args) {
        profile(Style.HEAVY_RIFLE, .64, .35, .60, 19, 1.1f, .192, .576);
        profile(Style.STANDARD, .56, .45, .675, 16, .9f, .308, .924);
        profile(Style.LIGHT, .52, .45, .675, 12, .63f, .286, .858);
        profile(Style.PELLET, .49, .55, .75, 7, .33f, .392, 1.176);
        System.out.println("TracerWidthTest: " + checks + " checks passed");
    }
}
