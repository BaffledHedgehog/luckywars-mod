package me.skywars2.game.skills.levelups;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Predicate;

/** Immutable, self-contained owned reward; balance changes never reroll existing artifacts. */
public record Santofact(String id, int version, String form, int color,
                        List<Effect> effects, double quality) {
    public static final List<String> FORMS = List.of("rhombus", "cube", "sphere", "rod");
    private record Catalog(List<Trait> traits, Map<String,Trait> alternatives) {}
    private static final java.util.regex.Pattern TRAIT_KEY=java.util.regex.Pattern.compile("[a-z_]+");
    private static final Catalog CATALOG = loadTraits();
    private static final double BLAST_UTILITY = CATALOG.traits().stream()
            .filter(t -> t.key().equals("explosion_knockback_resistance")).findFirst().orElseThrow().utility();

    public record Trait(String key, String attribute, String resource, String operation,
                        double base, double utility) {
        public Trait {
            if (key == null || !TRAIT_KEY.matcher(key).matches() || attribute == null || resource == null
                    || (attribute.isEmpty() == resource.isEmpty()) || !Double.isFinite(base) || base == 0
                    || !Double.isFinite(utility) || utility <= 0 || utility > 1
                    || !List.of("add_value", "add_multiplied_base", "add_multiplied_total").contains(operation))
                throw new IllegalArgumentException("Invalid Santofact trait");
        }
    }
    public record Effect(Trait trait, double coefficient, int polarity) {
        public Effect {
            if (trait == null || !Double.isFinite(coefficient) || coefficient < 0 || coefficient > 2
                    || (polarity != 1 && polarity != -1))
                throw new IllegalArgumentException("Invalid Santofact effect");
        }
        // Balance is resolved at use time. Saved coefficients and utility weights
        // still validate the price of each v1/v2 roll without rewriting profiles.
        double basis() {
            if (trait.key().equals("block_break_speed")) return trait.base() * .25;
            if (trait.operation().equals("add_value")) return trait.base();
            return trait.base() * switch (trait.key()) {
                case "attack_damage", "fall_damage_multiplier", "mana_regeneration" -> .6;
                case "armor", "armor_toughness", "scale", "gravity" -> .8;
                case "jump_strength" -> .42;
                case "movement_speed" -> .5;
                case "entity_interaction_range" -> .48;
                case "block_interaction_range" -> .525;
                case "max_health" -> 2.0 / 3;
                case "step_height" -> .4;
                case "attack_speed" -> .64;
                case "safe_fall_distance", "maximum_mana" -> .75;
                case "sneaking_speed" -> .4875;
                case "friction_modifier" -> .7;
                default -> 1;
            };
        }
    }

    // Saved weights remain the authority for validating older rolls.
    private static double liveUtility(Trait trait) {
        return trait.key().equals("explosion_knockback_resistance") ? BLAST_UTILITY : trait.utility();
    }

    // Scale each saved share of 1.5 independently, even for a 100/0 split.
    private static double liveBases(Trait trait, double share) {
        double max = 2 + Math.min(1, (1 - liveUtility(trait)) / .8);
        return (share / 1.5) * max;
    }

    // Frozen roll and validation curve, including pending rewards.
    static double bonusLimit(double quality) {
        if (quality <= 1) return .75 * Math.sqrt(quality);
        if (quality <= 100) return .75 + .25 * (quality - 1) / 99;
        return 1 + .5 * (quality - 100) / 900;
    }

    static double penaltyLimit(double quality) {
        return 2 * (1 - bonusLimit(quality) / 1.5);
    }

    // Only the last tenth of the budget depends on the drawback. Even a
    // maximal penalty cannot buy a pair above the quality's positive ceiling.
    static double budget(double quality, Effect penalty) {
        return budget(quality, penalty, penalty.trait().utility());
    }

    private static double budget(double quality, Effect penalty, double utility) {
        double remaining = penaltyLimit(quality);
        double credit = Math.min(remaining, penalty.coefficient()) * utility;
        return bonusLimit(quality) * (1 - .05 * (remaining - credit));
    }

    double bases(Effect effect) {
        // Stored 0..2 becomes 0..4, and only then receives the live multiplier.
        if (effect.polarity() < 0) return -(effect.coefficient() * 2) * 2.5;
        if (version == 3) {
            var bad = effects.get(2);
            double share = effect.coefficient();
            // The old drawback credit is part of the signed-off V3 budget. Adjust
            // both positive shares in proportion, leaving the saved roll intact.
            double weight = liveUtility(bad.trait());
            if (weight != bad.trait().utility() && quality > 0)
                share *= budget(quality, bad, weight) / budget(quality, bad);
            return liveBases(effect.trait(), share);
        }
        var a = effects.get(0);
        var b = effects.get(1);
        double total = a.coefficient() + b.coefficient();
        if (total == 0) return 0;
        double available = Math.min(total * .375, bonusLimit(quality));
        return liveBases(effect.trait(), available * (effect.coefficient() / total));
    }

    public double amount(Effect effect) {
        return effect.basis() * bases(effect);
    }

    public Santofact {
        UUID.fromString(id);
        if ((version < 1 || version > 3) || !FORMS.contains(form) || color < 0 || color > 0xffffff)
            throw new IllegalArgumentException("Invalid Santofact appearance/version");
        effects = List.copyOf(effects);
        if (effects.size() != 3 || effects.get(0).polarity() != 1 || effects.get(1).polarity() != 1
                || effects.get(2).polarity() != -1
                || new HashSet<>(effects.stream().map(e -> e.trait().key()).toList()).size() != 3)
            throw new IllegalArgumentException("Expected two distinct good traits and one distinct bad trait");
        SantofactMath.qualityRange(quality);
        if (version == 3) {
            // V3 stores shares of the weighted positive budget. Validate them
            // against the paid quality without repricing accepted rewards.
            var bad = effects.get(2);
            if (bad.coefficient() > penaltyLimit(quality) + 1e-9
                    || Math.abs(effects.get(0).coefficient() + effects.get(1).coefficient()
                            - budget(quality, bad)) > 1e-9)
                throw new IllegalArgumentException("Stored Santofact budget disagrees with quality");
        } else {
            double calculated = SantofactMath.quality(effects.get(0).coefficient(), effects.get(1).coefficient(),
                    effects.get(2).coefficient(), (effects.get(0).trait().utility() + effects.get(1).trait().utility()) / 2,
                    version == 1);
            if (Math.abs(calculated - quality) > 1e-7)
                throw new IllegalArgumentException("Stored Santofact quality disagrees with frozen effects");
        }
    }

    public boolean bright() { return quality > 500; }

    /** Interpolate the RGB channels without changing the saved hue seed. Q500 is the old maximum. */
    public int displayColor() {
        return bright() ? tint((quality - 500) / 500, 255, .69, .50)
                : tint(quality / 500, 104, .43, .69);
    }

    /** The second layer scales midtones by 255/210. Keep the white highlights on the base layer. */
    public int brightColor() {
        return tint(Math.max(0, quality - 500) / 500, 210, .69, .50);
    }

    private int tint(double t, int start, double fromSaturation, double toSaturation) {
        int red = color >> 16, green = color >> 8 & 255, blue = color & 255;
        int low = Math.min(red, Math.min(green, blue));
        int high = Math.max(red, Math.max(green, blue));
        double value = start + (255 - start) * t;
        if (high == low) return (int)Math.round(value) * 0x010101;
        double scale = ((1 - t) * start * fromSaturation + t * 255 * toSaturation) / (high - low);
        int r = (int)Math.round(value - (high - red) * scale);
        int g = (int)Math.round(value - (high - green) * scale);
        int b = (int)Math.round(value - (high - blue) * scale);
        return (r << 16) | (g << 8) | b;
    }

    public static List<Trait> traits() { return CATALOG.traits(); }

    // Choose the operation after picking distinct stats. A second operation
    // must not double a stat's weight or let it appear on both sides.
    private static Trait variant(Trait trait, Random random, Predicate<Trait> supported) {
        var alternative = CATALOG.alternatives().get(trait.key());
        return alternative != null && supported.test(alternative) && random.nextBoolean() ? alternative : trait;
    }

    /** Accepted inventory identities are independent of a generator's finite seed space. */
    public Santofact withUniqueIdentity() {
        return new Santofact(UUID.randomUUID().toString(),version,form,color,effects,quality);
    }

    public static Santofact drop(Random random, Predicate<Trait> supported) {
        return generate(random, SantofactMath.drawQuality(random.nextDouble()), supported);
    }

    /** Called for an upgrade ONLY after the success roll, never when displaying a target. */
    public static Santofact generate(Random random, double quality, Predicate<Trait> supported) {
        SantofactMath.qualityRange(quality);
        var available = traits().stream().filter(supported).toList();
        if (available.size() < 3) throw new IllegalStateException("Too few supported Santofact traits");
        // Draw without replacement before choosing the operation. Every pair
        // can reach every quality, including the MAX upgrade.
        var pool = new ArrayList<>(available);
        var a = variant(pool.remove(random.nextInt(pool.size())), random, supported);
        var b = variant(pool.remove(random.nextInt(pool.size())), random, supported);
        var bad = variant(pool.get(random.nextInt(pool.size())), random, supported);
        var penalty = new Effect(bad, Math.cbrt(random.nextDouble()) * penaltyLimit(quality), -1);
        double availableBudget = budget(quality, penalty);
        // Endpoints are deliberate. Both 0/100 and 100/0 are valid.
        double first = availableBudget * (random.nextInt(1001) / 1000.0);
        return new Santofact(new UUID(random.nextLong(), random.nextLong()).toString(), 3,
                FORMS.get(random.nextInt(FORMS.size())), random.nextInt(0x1000000),
                List.of(new Effect(a, first, 1), new Effect(b, availableBudget - first, 1), penalty), quality);
    }

    private static JsonObject resource(String path) {
        var stream = Santofact.class.getResourceAsStream(path);
        if (stream == null) throw new IllegalStateException("Missing Santofact resource " + path);
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (java.io.IOException failure) { throw new IllegalStateException(failure); }
    }

    private static Catalog loadTraits() {
        var source = new HashMap<Integer, JsonObject>();
        for (var entry : resource("/skywars2/lbc_loadouts.json").getAsJsonArray("levelups")) {
            var row = entry.getAsJsonObject(); source.put(row.get("id").getAsInt(), row);
        }
        var result = new ArrayList<Trait>();
        var alternatives = new HashMap<String,Trait>();
        for (var value : resource("/skywars2/santofacts.json").getAsJsonArray("traits")) {
            var row = value.getAsJsonObject();
            String attribute = row.has("attribute") ? row.get("attribute").getAsString() : "";
            String operation = row.has("operation") ? row.get("operation").getAsString() : "add_value";
            double base;
            if (row.has("sourceLevelup")) {
                var modifiers = source.get(row.get("sourceLevelup").getAsInt()).getAsJsonArray("modifiers");
                if (modifiers.size() != 1) throw new IllegalStateException("Basis must be a single-attribute perk");
                var modifier = modifiers.get(0).getAsJsonObject();
                attribute = modifier.get("attribute").getAsString();
                operation = modifier.get("operation").getAsString(); base = modifier.get("amount").getAsDouble();
            } else base = row.get("base").getAsDouble();
            var primary = new Trait(row.get("key").getAsString(), attribute,
                    row.has("resource") ? row.get("resource").getAsString() : "", operation,
                    base, row.get("utility").getAsDouble());
            result.add(primary);
            if (row.has("alternativeBase")) {
                double other = row.get("alternativeBase").getAsDouble();
                if (Math.signum(other) != Math.signum(base))
                    throw new IllegalStateException("Conflicting bonus direction for " + primary.key());
                String otherOperation = operation.equals("add_value") ? "add_multiplied_total" : "add_value";
                alternatives.put(primary.key(), new Trait(primary.key(), attribute, primary.resource(),
                        otherOperation, other, primary.utility()));
            }
        }
        if (result.stream().map(Trait::key).distinct().count() != result.size())
            throw new IllegalStateException("Duplicate Santofact trait key");
        return new Catalog(List.copyOf(result), Map.copyOf(alternatives));
    }
}
