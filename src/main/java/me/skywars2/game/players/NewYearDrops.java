package me.skywars2.game.players;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import me.skywars2.game.gui.builds.GameBuilds;
import me.skywars2.game.items.loot.LbcDropRequests;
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
    public static final String DEATH_BAFLED = "death_bafled";
    public static final int DEATH_BAFLED_ID = 17;
    public static final String SPIRAL = "win_spiral";
    public static final int SPIRAL_ID = 5;
    public static final String GOLEM = "win_golem";
    public static final int GOLEM_ID = 6;
    public static final String FISH = "suffix_31", SOB = "suffix_32", CORRECTION = "suffix_33";
    public static final int FISH_ID = 31, SOB_ID = 32, CORRECTION_ID = 33;
    private static final Map<Integer,String> SUFFIXES=Map.of(IGOR_ID,IGOR,FISH_ID,FISH,SOB_ID,SOB,CORRECTION_ID,CORRECTION);
    private static final Map<Integer,String> WINS=Map.of(GINGERBREAD_ID,GINGERBREAD,SPIRAL_ID,SPIRAL,GOLEM_ID,GOLEM);
    public static String suffixKind(int id){return SUFFIXES.get(id);}
    public static boolean isSuffix(String kind){return SUFFIXES.containsValue(kind);}
    public static String winKind(int id){return WINS.get(id);}
    public record DeathSound(int id,String kind,String event,int quality) {}
    private static final List<DeathSound> SOUNDS=List.of(
            new DeathSound(14,DEATH_STON,"skywars2:death.zhostkii_ston",500),
            new DeathSound(15,DEATH_ANVIL,"skywars2:death.big_anvil_hit",200),
            new DeathSound(16,DEATH_DISCONNECT,"skywars2:death.disconnect",100),
            new DeathSound(DEATH_BAFLED_ID,DEATH_BAFLED,"skywars2:death.bafledpuknul",500));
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
        entries.add(soundEntry(DEATH_BAFLED_ID));
        for(var kind:List.of(SPIRAL,GOLEM,FISH,SOB,CORRECTION))entries.add(new Entry(kind,200,true));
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
    private static final java.util.regex.Pattern KIND=java.util.regex.Pattern.compile("[a-z][a-z0-9_]*");
    // Server-thread-only derived cache. Immutable payload strings never capture a player/profile.
    private static final Map<PlayerStore.Profile, Decoded> CACHE = new WeakHashMap<>();
    private record Decoded(String source, List<Drop> drops) {}
    public record Drop(String id, String kind, String payload) {
        public Drop {
            UUID.fromString(id);
            if (kind == null || !KIND.matcher(kind).matches() || payload == null || payload.isBlank())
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

    // PlayerStore retains offline profiles. Weak keys alone only handle profile replacement.
    public static void forget(PlayerStore.Profile profile) {
        CACHE.remove(profile);
    }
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
            else if(BY_KIND.containsKey(drop.kind()))drop.quality();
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
    public static long count(PlayerStore.Profile profile,String kind) {
        long copies = read(profile).stream().filter(d -> kind.equals(d.kind())).count();
        // Shop licences permit selection but never become inventory IDs for the upgrader.
        return copies == 0 && profile.purchased(kind) ? 1 : copies;
    }
    public static void receive(PlayerStore.Profile profile,Drop reward){
        if(REQUEST.equals(reward.kind()))me.skywars2.game.items.loot.LbcDropRequests.grant(profile,reward.requestId());
        else grant(profile,reward);
    }

    /** Settle only committed wins. Requests are entitlements and never enter the counted inventory. */
    public static void receiveMany(PlayerStore.Profile profile,List<Drop> outputs) {
        if(outputs.isEmpty())return;
        var owned=read(profile);
        var ids=new HashSet<String>();
        for(var drop:owned)ids.add(drop.id());
        var requests=new HashSet<Integer>();
        var values=new ArrayList<>(owned);
        for(var reward:outputs) {
            if(!ids.add(reward.id()))throw new IllegalStateException("Duplicate seasonal payout identity");
            if(REQUEST.equals(reward.kind())) {
                if(!requests.add(reward.requestId()))throw new IllegalArgumentException("Duplicate request payout");
            } else {
                if(!reward.depositable())throw new IllegalArgumentException("Unknown seasonal payout");
                reward.quality();
                values.add(reward);
            }
        }
        if(values.size()!=owned.size())write(profile,values);
        for(int id:requests)LbcDropRequests.grant(profile,id);
    }

    /** Match the exact server-side snapshot, including the payload, before retiring any identity. */
    public static void spendMany(PlayerStore.Profile profile,List<Drop> inputs) {
        if(inputs.isEmpty())throw new IllegalArgumentException("Empty upgrade deposit");
        for(var input:inputs) {
            if(!input.depositable())throw new IllegalArgumentException("Not a depositable reward");
            input.quality();
        }
        exchange(profile,inputs,null);
    }

    /** Caller commits this and its attempt result in one existing saveAtomic transaction. */
    public static void replace(PlayerStore.Profile profile, String inputId, Drop result) {
        var input=find(profile,inputId);
        if(input==null)throw new IllegalStateException("Upgrade input no longer owned");
        exchange(profile,List.of(input),result);
    }

    private static void exchange(PlayerStore.Profile profile,List<Drop> inputs,Drop result) {
        var spent=new HashMap<String,Drop>();
        var retired=new HashSet<String>();
        for(var input:inputs) {
            if(spent.put(input.id(),input)!=null)throw new IllegalArgumentException("Repeated upgrade input");
            if(!ARTIFACT.equals(input.kind()))retired.add(input.kind());
        }
        var owned=read(profile);
        var values=new ArrayList<Drop>(owned.size());
        for(var drop:owned) {
            var input=spent.get(drop.id());
            if(input==null) {
                values.add(drop);
                retired.remove(drop.kind());
            } else if(!input.equals(drop))throw new IllegalStateException("Upgrade input changed");
        }
        if (owned.size()-values.size()!=spent.size())
            throw new IllegalStateException("Upgrade input no longer owned");
        if (result != null) {
            if (values.stream().anyMatch(drop -> drop.id().equals(result.id())))
                throw new IllegalStateException("Upgrade output identity already owned");
            values.add(result);
            retired.remove(result.kind());
        }
        // Only the last copy of a cosmetic retires its selections. Identity-bound
        // Santofacts are always retired, even if an equivalent one is still owned.
        retired.removeIf(profile::purchased);
        var selections=new HashMap<String,Set<Integer>>();
        if(retired.contains(GIFT_CAGE))selections.put("cage",Set.of(GIFT_CAGE_ID));
        if(retired.contains(LEDALITY))selections.put("killEffect",Set.of(LEDALITY_ID));
        SUFFIXES.forEach((id,kind)->{
            if(retired.contains(kind))selections.computeIfAbsent("suffix",key->new HashSet<>()).add(id);
        });
        WINS.forEach((id,kind)->{
            if(retired.contains(kind))selections.computeIfAbsent("winEffect",key->new HashSet<>()).add(id);
        });
        for(var sound:SOUNDS)if(retired.contains(sound.kind()))
            selections.computeIfAbsent("sound",key->new HashSet<>()).add(sound.id());
        for(var kind:retired) {
            int frame=frameId(kind);
            if(frame>0)selections.computeIfAbsent("nameFrame",key->new HashSet<>()).add(frame);
        }
        GameBuilds.removeSeasonalSelections(profile,spent.keySet(),selections);
        for(int i=0;i<profile.santofactSlots.length;i++)
            if(spent.containsKey(profile.santofactSlots[i]))profile.santofactSlots[i]=null;
        if(selections.getOrDefault("cage",Set.of()).contains(profile.cage))profile.cage=0;
        if(selections.getOrDefault("killEffect",Set.of()).contains(profile.killEffect))profile.killEffect=0;
        if(selections.getOrDefault("suffix",Set.of()).contains(profile.suffix))profile.suffix=0;
        if(selections.getOrDefault("winEffect",Set.of()).contains(profile.winEffect))profile.winEffect=0;
        if(selections.getOrDefault("sound",Set.of()).contains(profile.killSound))profile.killSound=0;
        if(selections.getOrDefault("nameFrame",Set.of()).contains(profile.nameFrame))profile.nameFrame=0;
        write(profile, values);
    }
    private static void write(PlayerStore.Profile profile, List<Drop> values) {
        String serialized = JSON.toJson(values);
        profile.newYearDrops = serialized;
        CACHE.put(profile, new Decoded(serialized, List.copyOf(values)));
    }
}
