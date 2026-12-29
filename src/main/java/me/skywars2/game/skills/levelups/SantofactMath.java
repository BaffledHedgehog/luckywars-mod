package me.skywars2.game.skills.levelups;

/** Quality curves use rolled perk coefficients before the live penalty multiplier. */
public final class SantofactMath {
    private static final double CURVE = Math.log(1000.0) / 3.0;
    private SantofactMath() {}

    public static double quality(double first, double second, double penalty, double usefulness) {
        return quality(first, second, penalty, usefulness, false);
    }

    static double quality(double first, double second, double penalty, double usefulness, boolean legacy) {
        coefficient(first); coefficient(second); coefficient(penalty);
        if (!Double.isFinite(usefulness) || usefulness <= 0 || usefulness > 1)
            throw new IllegalArgumentException("Invalid usefulness");
        double mean = (first + second) * .5;
        // A penalty may discount the baseline, but not the excess of either
        // bonus above the pair's combined baseline. V1 snapshots retain their price.
        double strength = legacy || mean <= 1 ? mean * (2 - penalty) : 2 * mean - penalty;
        if (strength <= 0) return 0;
        // The baseline (1,1,1) is exactly 1 for every trait pair. Utility determines
        // how quickly above-baseline combinations approach the global ceiling.
        double value = strength < 1 ? strength * Math.exp(CURVE * (strength - 1))
                : Math.exp(CURVE * (strength - 1) * usefulness);
        return Math.clamp(value, 0, 1000);
    }

    static double maxPenalty(double strength) {
        return Math.clamp(4 - strength, 0, 2);
    }

    static double totalBonus(double strength, double penalty) {
        // Invert the two branches at mean=1 without dividing by zero at Q=0.
        if (strength == 0) return 0;
        return strength >= 2 - penalty ? strength + penalty : 2 * strength / (2 - penalty);
    }

    public static double chance(double input, double target) {
        if(!Double.isFinite(input)||!Double.isFinite(target)||input<0||target<0||input>10000||target>10000)
            throw new IllegalArgumentException("Upgrade quality outside [0,10000]");
        if (target < input) return .9;
        return .8 * ((input + 1) / (target + 1));
    }

    private static final double DROP_SPAN = 18.8;
    private static final double TAIL_WEIGHT = .08;
    private static final double TAIL_OFFSET = TAIL_WEIGHT / (1000 - 1 - DROP_SPAN);

    /**
     * Santa case only. The linear part keeps ordinary rolls close to a median
     * of 10.5. The reciprocal term extends the rare tail smoothly to Q1000 at
     * u=1, without clamping rolls or drawing extra random numbers for traits.
     */
    public static double drawQuality(double uniform) {
        if (!Double.isFinite(uniform) || uniform < 0 || uniform >= 1)
            throw new IllegalArgumentException("Invalid random sample");
        return 1 + DROP_SPAN * uniform + TAIL_WEIGHT * uniform / (1 - uniform + TAIL_OFFSET);
    }

    public static double requiredStrength(double quality, double usefulness) {
        qualityRange(quality);
        if (!Double.isFinite(usefulness) || usefulness <= 0 || usefulness > 1)
            throw new IllegalArgumentException("Invalid usefulness");
        if (quality == 0) return 0;
        if (quality >= 1) {
            double result = 1 + Math.log(quality) / (CURVE * usefulness);
            if (result > 4 + 1e-10) throw new IllegalArgumentException("Unattainable quality for pair");
            return Math.min(4, result);
        }
        double lo = 0, hi = 1;
        for (int n = 0; n < 48; n++) {
            double mid = (lo + hi) * .5;
            if (mid * Math.exp(CURVE * (mid - 1)) < quality) lo = mid;
            else hi = mid;
        }
        return (lo + hi) * .5;
    }

    public static double target(double input, int multiplier) {
        qualityRange(input);
        if (multiplier != 2 && multiplier != 5 && multiplier != 10)
            throw new IllegalArgumentException("Unknown upgrade multiplier");
        // A zero-quality item still needs an attainable strictly higher target.
        return Math.min(1000, input == 0 ? 1 : input * multiplier);
    }

    private static void coefficient(double value) {
        if (!Double.isFinite(value) || value < 0 || value > 2)
            throw new IllegalArgumentException("Coefficient outside [0,2]");
    }
    public static void qualityRange(double value) {
        if (!Double.isFinite(value) || value < 0 || value > 1000)
            throw new IllegalArgumentException("Quality outside [0,1000]");
    }
}
