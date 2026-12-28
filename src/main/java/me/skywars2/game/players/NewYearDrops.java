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
    public static final String GIFT_CAGE = "gift_cage";
    public static final String REQUEST = "new_year_request";
    public static final String LEDALITY = "ledality";
    public static final String DEATH_STON = "death_ston";
    public static final String DEATH_ANVIL = "death_anvil";
    public static final String DEATH_DISCONNECT = "death_disconnect";
    public static final String IGOR = "suffix_30";
    public static final int IGOR_ID = 30;
    public static final String GINGERBREAD = "win_gingerbread";
    public static final int GINGERBREAD_ID = 4;
    public record DeathSound(int id,String kind,String event,int quality) {}
    private static final List<DeathSound> SOUNDS=List.of(
            new DeathSound(14,DEATH_STON,"skywars2:death.zhostkii_ston",500),
            new DeathSound(15,DEATH_ANVIL,"skywars2:death.big_anvil_hit",200),
            new DeathSound(16,DEATH_DISCONNECT,"skywars2:death.disconnect",100));
    public static DeathSound deathSound(int id) {
        for(var sound:SOUNDS)if(sound.id()==id)return sound;
        return null;
    }
    public static final int LEDALITY_ID = 4;
    public static final int GIFT_CAGE_ID = 21;
    public static final int FRAME_COUNT = 35;
    public record Entry(String kind,double quality,boolean depositable) {}
    private static final List<Entry> FIXED = catalog();
    private static final Map<String,Entry> BY_KIND=FIXED.stream().collect(java.util.stream.Collectors.toUnmodifiableMap(Entry::kind,e->e));
    private static List<Entry> catalog(){
        var entries=new ArrayList<>(List.of(new Entry(GIFT_CAGE,500,true),new Entry(REQUEST,10000,false),new Entry(LEDALITY,500,true)));
        // Append rewards in release order. Both font glyphs and authenticated
        // upgrade targets refer to the index, including in pending attempts.
        for(int id=1;id<=34;id++)entries.add(frameEntry(id));
        entries.add(soundEntry(14));
        entries.add(soundEntry(15));
        entries.add(frameEntry(35));
        entries.add(soundEntry(16));
        entries.add(new Entry(IGOR,500,true));
        entries.add(new Entry(GINGERBREAD,500,true));
        for(int id=36;id<=FRAME_COUNT;id++)entries.add(frameEntry(id));
        return List.copyOf(entries);
    }
    private static Entry soundEntry(int id){
        var sound=java.util.Objects.requireNonNull(deathSound(id));
        return new Entry(sound.kind(),sound.quality(),true);
    }
    private static Entry frameEntry(int id){return new Entry(frameKind(id),id<=16?10:id<=26?100:id<=31?200:500,true);}
    public static boolean ownsFrame(PlayerStore.Profile p,int id){return id>=1&&id<=FRAME_COUNT&&count(p,frameKind(id))>0;}
    public static String frameKind(int id){if(id<1||id>FRAME_COUNT)throw new IllegalArgumentException("Unknown name frame");return (id<10?"name_frame_0":"name_frame_")+id;}
    public static int frameId(String kind){
        if(kind==null||kind.length()!=13||!kind.startsWith("name_frame_")||kind.charAt(11)<'0'||kind.charAt(11)>'9'||kind.charAt(12)<'0'||kind.charAt(12)>'9')return 0;
        int id=(kind.charAt(11)-'0')*10+kind.charAt(12)-'0';return id>=1&&id<=FRAME_COUNT?id:0;
    }
    public static Entry entry(String kind){var entry=BY_KIND.get(kind);if(entry==null)throw new IllegalArgumentException("Unknown seasonal kind");return entry;}
    public static List<Entry> fixedOutputs(){return FIXED;}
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
        public static Drop giftCage(){return new Drop(UUID.randomUUID().toString(),GIFT_CAGE,"1");}
        public static Drop fixed(String kind){if(!entry(kind).depositable())throw new IllegalArgumentException("Not a counted reward");return new Drop(UUID.randomUUID().toString(),kind,"1");}
        public static Drop request(int id){
            if(id<me.skywars2.game.items.loot.LbcDropRequests.FIRST_NEW_YEAR_ID||id>me.skywars2.game.items.loot.LbcDropRequests.MAX_ID)
                throw new IllegalArgumentException("Not a New Year request");
            return new Drop(UUID.randomUUID().toString(),REQUEST,Integer.toString(id));
        }
        public int requestId(){
            if(!REQUEST.equals(kind))throw new IllegalArgumentException("Not a request outcome");
            int id=Integer.parseInt(payload);
            if(id<4||id>6)throw new IllegalArgumentException("Unknown New Year request");
            return id;
        }
        public double quality(){
            if(ARTIFACT.equals(kind))return artifact().quality();
            if(!REQUEST.equals(kind)&&!payload.equals("1"))throw new IllegalArgumentException("Unknown seasonal reward version");
            if(REQUEST.equals(kind))requestId();
            return entry(kind).quality();
        }
        public boolean depositable(){var entry=BY_KIND.get(kind);return ARTIFACT.equals(kind)||entry!=null&&entry.depositable();}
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
            if(BY_KIND.containsKey(drop.kind()))drop.quality();
            if(REQUEST.equals(drop.kind()))throw new IllegalStateException("Entitlements cannot accumulate in seasonal inventory");
        }
        CACHE.put(profile, new Decoded(source, result));
        return result;
    }
    public static Drop find(PlayerStore.Profile profile, String id) {
        if (id == null) return null;
        return read(profile).stream().filter(drop -> id.equals(drop.id())).findFirst().orElse(null);
    }
    public static void grant(PlayerStore.Profile profile, Drop reward) {
        if(REQUEST.equals(reward.kind()))throw new IllegalArgumentException("Entitlements do not accumulate");
        var values = new ArrayList<>(read(profile));
        if (values.stream().anyMatch(drop -> drop.id().equals(reward.id())))
            throw new IllegalStateException("Seasonal reward identity already owned");
        values.add(reward); write(profile, values);
    }
    public static long count(PlayerStore.Profile profile,String kind){return read(profile).stream().filter(d->kind.equals(d.kind())).count();}
    public static void receive(PlayerStore.Profile profile,Drop reward){
        if(REQUEST.equals(reward.kind()))me.skywars2.game.items.loot.LbcDropRequests.grant(profile,reward.requestId());
        else grant(profile,reward);
    }
    /** Caller commits this and its attempt result in one existing saveAtomic transaction. */
    public static void replace(PlayerStore.Profile profile, String inputId, Drop result) {
        var input=find(profile,inputId);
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
        if(input!=null&&GIFT_CAGE.equals(input.kind())&&values.stream().noneMatch(d->GIFT_CAGE.equals(d.kind()))) {
            if(profile.cage==GIFT_CAGE_ID)profile.cage=0;
            me.skywars2.game.gui.builds.GameBuilds.removeCage(profile,GIFT_CAGE_ID);
        }
        if(input!=null&&LEDALITY.equals(input.kind())&&values.stream().noneMatch(d->LEDALITY.equals(d.kind()))) {
            if(profile.killEffect==LEDALITY_ID)profile.killEffect=0;
            me.skywars2.game.gui.builds.GameBuilds.removeSeasonalSelection(profile,"killEffect",LEDALITY_ID);
        }
        if(input!=null&&IGOR.equals(input.kind())&&values.stream().noneMatch(d->IGOR.equals(d.kind()))) {
            if(profile.suffix==IGOR_ID)profile.suffix=0;
            me.skywars2.game.gui.builds.GameBuilds.removeSeasonalSelection(profile,"suffix",IGOR_ID);
        }
        if(input!=null&&GINGERBREAD.equals(input.kind())&&values.stream().noneMatch(d->GINGERBREAD.equals(d.kind()))) {
            if(profile.winEffect==GINGERBREAD_ID)profile.winEffect=0;
            me.skywars2.game.gui.builds.GameBuilds.removeSeasonalSelection(profile,"winEffect",GINGERBREAD_ID);
        }
        for(var sound:SOUNDS)if(input!=null&&sound.kind().equals(input.kind())
                &&values.stream().noneMatch(d->sound.kind().equals(d.kind()))) {
            if(profile.killSound==sound.id())profile.killSound=0;
            me.skywars2.game.gui.builds.GameBuilds.removeSeasonalSelection(profile,"sound",sound.id());
        }
        int frame=input==null?0:frameId(input.kind());
        if(frame>0&&values.stream().noneMatch(d->input.kind().equals(d.kind()))) {
            if(profile.nameFrame==frame)profile.nameFrame=0;
            me.skywars2.game.gui.builds.GameBuilds.removeSeasonalSelection(profile,"nameFrame",frame);
        }
        write(profile, values);
    }
    private static void write(PlayerStore.Profile profile, List<Drop> values) {
        String serialized = JSON.toJson(values);
        profile.newYearDrops = serialized;
        CACHE.put(profile, new Decoded(serialized, List.copyOf(values)));
    }
}
