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
    private static final Catalog CATALOG = loadTraits();

    public record Trait(String key, String attribute, String resource, String operation,
                        double base, double utility) {
        public Trait {
            if (key == null || !key.matches("[a-z_]+") || attribute == null || resource == null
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
        // A live balance multiplier, separate from the roll used to price the item.
        public double amount() { return trait.base() * coefficient * (polarity < 0 ? -2.5 : 1); }
    }

    public Santofact {
        UUID.fromString(id);
        if ((version != 1 && version != 2) || !FORMS.contains(form) || color < 0 || color > 0xffffff)
            throw new IllegalArgumentException("Invalid Santofact appearance/version");
        effects = List.copyOf(effects);
        if (effects.size() != 3 || effects.get(0).polarity() != 1 || effects.get(1).polarity() != 1
                || effects.get(2).polarity() != -1
                || new HashSet<>(effects.stream().map(e -> e.trait().key()).toList()).size() != 3)
            throw new IllegalArgumentException("Expected two distinct good traits and one distinct bad trait");
        SantofactMath.qualityRange(quality);
        double calculated = SantofactMath.quality(effects.get(0).coefficient(), effects.get(1).coefficient(),
                effects.get(2).coefficient(), (effects.get(0).trait().utility() + effects.get(1).trait().utility()) / 2,
                version == 1);
        if (Math.abs(calculated - quality) > 1e-7)
            throw new IllegalArgumentException("Stored Santofact quality disagrees with frozen effects");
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
        record Pair(Trait first, Trait second) {}
        var eligible = new ArrayList<Pair>();
        for (int i = 0; i < available.size(); i++) for (int j = i + 1; j < available.size(); j++) {
            var a = available.get(i); var b = available.get(j);
            double ceiling = Math.exp(Math.log(1000) * (a.utility() + b.utility()) / 2);
            if (quality <= ceiling + 1e-8) eligible.add(new Pair(a, b));
        }
        if (eligible.isEmpty()) throw new IllegalStateException("No supported pair can reach target quality");
        Pair pair = eligible.get(random.nextInt(eligible.size()));
        var negative = available.stream().filter(t -> !t.key().equals(pair.first().key())
                && !t.key().equals(pair.second().key())).toList();
        Trait bad = negative.get(random.nextInt(negative.size()));
        double utility = (pair.first().utility() + pair.second().utility()) / 2;
        double strength = SantofactMath.requiredStrength(quality, utility);
        // Bias toward the largest penalty compatible with the exact requested quality.
        double penaltyFraction=Math.min(Math.nextDown(1.0),Math.cbrt(random.nextDouble()));
        double penalty = penaltyFraction * SantofactMath.maxPenalty(strength);
        double totalGood = SantofactMath.totalBonus(strength, penalty);
        double low = Math.max(0, totalGood - 2), high = Math.min(2, totalGood);
        double first = low + random.nextDouble() * Math.max(0, high - low);
        double second = Math.clamp(totalGood - first, 0, 2);
        return new Santofact(new UUID(random.nextLong(), random.nextLong()).toString(), 2,
                FORMS.get(random.nextInt(FORMS.size())), random.nextInt(0x1000000),
                List.of(new Effect(variant(pair.first(),random,supported), Math.clamp(first, 0, 2), 1),
                        new Effect(variant(pair.second(),random,supported), second, 1),
                        new Effect(variant(bad,random,supported), penalty, -1)), quality);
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
