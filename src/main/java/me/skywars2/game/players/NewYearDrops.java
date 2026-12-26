package me.skywars2.game.players;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import me.skywars2.game.skills.levelups.Santofact;

/** Canonical seasonal inventory lives in Profile, together with case debit and payout journals. */
public final class NewYearDrops {
    public static final String ARTIFACT = "santofact";
    private static final Gson JSON = new Gson();
    // Server-thread-only derived cache. Immutable payload strings never capture a player/profile.
    private static final Map<PlayerStore.Profile, Decoded> CACHE = new WeakHashMap<>();
    private record Decoded(String source, List<Drop> drops) {}
    public record Drop(String id, String kind, String payload) {
        public Drop {
            UUID.fromString(id);
            if (kind == null || !kind.matches("[a-z][a-z0-9_]*") || payload == null || payload.isBlank())
                throw new IllegalArgumentException("Malformed seasonal reward");
        }
        public static Drop artifact(Santofact artifact) {
            return new Drop(artifact.id(), ARTIFACT, JSON.toJson(artifact));
        }
        public Santofact artifact() {
            if (!ARTIFACT.equals(kind)) throw new IllegalArgumentException("Not a Santofact");
            Santofact result = JSON.fromJson(payload, Santofact.class);
            if (result == null || !id.equals(result.id())) throw new IllegalStateException("Reward identity changed");
            return result;
        }
    }
    private NewYearDrops() {}

    public static List<Drop> read(PlayerStore.Profile profile) {
        String source = profile.newYearDrops;
        var cached = CACHE.get(profile);
        if (cached != null && cached.source() == source) return cached.drops();
        Drop[] values = JSON.fromJson(source, Drop[].class);
        if (values == null) throw new IllegalStateException("Malformed seasonal inventory; preserve for repair");
        List<Drop> result = List.copyOf(Arrays.asList(values));
        var ids = new HashSet<String>();
        for (var drop : result) {
            if (!ids.add(drop.id())) throw new IllegalStateException("Duplicate seasonal reward identity");
            // Validate known values without deleting opaque future rewards.
            if (ARTIFACT.equals(drop.kind())) drop.artifact();
        }
        CACHE.put(profile, new Decoded(source, result));
        return result;
    }
    public static Drop find(PlayerStore.Profile profile, String id) {
        if (id == null) return null;
        return read(profile).stream().filter(drop -> id.equals(drop.id())).findFirst().orElse(null);
    }
    public static void grant(PlayerStore.Profile profile, Drop reward) {
        var values = new ArrayList<>(read(profile));
        if (values.stream().anyMatch(drop -> drop.id().equals(reward.id())))
            throw new IllegalStateException("Seasonal reward identity already owned");
        values.add(reward); write(profile, values);
    }
    /** Caller commits this and its attempt result in one existing saveAtomic transaction. */
    public static void replace(PlayerStore.Profile profile, String inputId, Drop result) {
        var values = new ArrayList<>(read(profile));
        if (!values.removeIf(drop -> drop.id().equals(inputId)))
            throw new IllegalStateException("Upgrade input no longer owned");
        if (result != null) {
            if (values.stream().anyMatch(drop -> drop.id().equals(result.id())))
                throw new IllegalStateException("Upgrade output identity already owned");
            values.add(result);
        }
        for (int i=0;i<profile.santofactSlots.length;i++)
            if (inputId.equals(profile.santofactSlots[i])) profile.santofactSlots[i]=null;
        // Saved loadouts reference the same owned identity. Retire that identity
        // in the debit transaction too; a failed save restores all three together.
        me.skywars2.game.gui.builds.GameBuilds.removeSantofact(profile,inputId);
        write(profile, values);
    }
    private static void write(PlayerStore.Profile profile, List<Drop> values) {
        String serialized = JSON.toJson(values);
        profile.newYearDrops = serialized;
        CACHE.put(profile, new Decoded(serialized, List.copyOf(values)));
    }
}
