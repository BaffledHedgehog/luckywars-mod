package me.skywars2.game.gui;

import com.google.gson.Gson;

import me.skywars2.game.GameController;
import me.skywars2.game.entities.drones.LbcFpvDrone;
import me.skywars2.game.gui.loadouts.LbcSourceUnlocks;
import me.skywars2.game.items.loot.LbcDropRequests;
import me.skywars2.game.items.wands.LbcFartus;
import me.skywars2.game.match.checkpoints.MatchValueSnapshot;
import me.skywars2.game.players.NewYearDrops;
import me.skywars2.game.players.PlayerStore;
import me.skywars2.game.players.PlayerStore.Profile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

/** Native case transaction and source strip owner. Draft: no public exposure before qualification. */
public final class LbcCases {
    private static final Gson JSON = new Gson();
    private static final String[] ROOTS = {"case0/main", "case1/select", "case2/select", "case3/select", "case4/select"};
    private static final int[] COINS = {0, 20, 50, 100, 1000};
    static final int BULK_SIZE = 10;
    // From the payout end back to the entrance. Each shift moves towards slot zero.
    private static final int[] SNAKE = {
            0,1,2,3,4,5,6,7,8, 17, 26,35,34,33,24,23,22,31,30,29,20,19,18,27,36,
            45,46,47,48,49,50,51,52,53
    };
    private static final int BULK_SHIFTS = 38;
    private static final int BULK_LAST_MOVE = 2 + BULK_SHIFTS;
    private static final int BULK_PAY = 48;
    private static final int BULK_END = 58;
    private final GameController game;
    // Derived online indexes/cache only. Durable state is one scalar Profile.casePending value.
    private final LinkedHashSet<UUID> active = new LinkedHashSet<>();
    private final Map<UUID, Map<Token, ItemStack>> icons = new HashMap<>();
    private record Decoded(String serialized, Pending pending) {}
    private final Map<UUID, Decoded> decoded = new HashMap<>();

    public LbcCases(GameController game) { this.game = game; }

    /** Complete native token descriptor; no serialized ItemStack/NBT or live server references. */
    public record Token(String table, long seed, int output, String family, int value, int tier,
                        me.skywars2.game.players.NewYearDrops.Drop seasonal) {
        public Token(String table,long seed,int output,String family,int value,int tier) {
            this(table,seed,output,family,value,tier,null);
        }
    }
    public record Payout(String unlock, int coins, int memcoins, String message, boolean manualClaim) {}
    public record Pending(int version, int kind, List<Token> strip, int phase, int timer,
                   Payout payout, boolean paid, List<Payout> batch) {
        public Pending(int version, int kind, List<Token> strip, int phase, int timer, Payout payout, boolean paid) {
            this(version, kind, strip, phase, timer, payout, paid, null);
        }
        public Pending {
            strip = List.copyOf(strip);
            if (batch != null) batch = List.copyOf(batch);
        }
        public boolean isBulk() { return version == 3; }
    }
    public record View(int kind, int page, int phase, int timer, List<ItemStack> strip,
                int winnerSlot, boolean paid) {
        public boolean isBulk() { return strip.size() == SNAKE.length; }
        public int menuSlot(int index) { return isBulk() ? SNAKE[index] : 9 + index; }
    }

    boolean bulkPending(ServerPlayer player) {
        return hasPending(player) && read(player).isBulk();
    }

    int phase(ServerPlayer player) {
        return hasPending(player) ? read(player).phase() : -1;
    }

    public boolean hasPending(ServerPlayer player) { return !profile(player).casePending.isEmpty(); }

    /** A repeated click resumes the existing opening regardless of which case was clicked. */
    public boolean open(ServerPlayer player, int kind) {
        return open(player, kind, false);
    }

    public boolean openTen(ServerPlayer player, int kind) {
        return open(player, kind, true);
    }

    private boolean open(ServerPlayer player, int kind, boolean bulk) {
        if (kind < 0 || kind >= ROOTS.length || !game.canUseMenus(player)
                || game.vanity().blocked(player) || game.items().timeStop().stopped(player.level())) return false;
        if (hasPending(player)) { hydrate(player, read(player)); active.add(player.getUUID()); return true; }
        var profile = profile(player);
        int cost = bulk ? BULK_SIZE : 1;
        if (profile.keys[kind] < cost) return false;
        var before = new MatchValueSnapshot(profile);
        try {
            LbcSourceUnlocks.importLegacy(player, profile);
            // Old case4 tables remain immutable for accepted seed-based journal replay.
            // New openings use live catalogs which retire Halloween request IDs1..3.
            String root = kind == 4 ? "case4/select_active" : ROOTS[kind];
            int length = bulk ? SNAKE.length + BULK_SHIFTS : 27;
            var strip = new ArrayList<Token>(length);
            for (int n = 0; n < length; n++) {
                if(kind==4 && game.config().eventNewYear && player.getRandom().nextDouble()<.8) {
                    long seed=player.getRandom().nextLong();
                    var reward=me.skywars2.game.players.SeasonalLoot.draw(seed,trait->SantofactIcons.supported(player,trait));
                    boolean request=me.skywars2.game.players.NewYearDrops.REQUEST.equals(reward.kind());
                    var token=new Token("skywars2:seasonal_v3",seed,0,request?"drop":"new_year",request?reward.requestId():0,4,reward);
                    icons.computeIfAbsent(player.getUUID(),ignored->new HashMap<>()).put(token,NewYearRewardIcons.drop(player,reward));
                    strip.add(token);
                } else strip.add(draw(player, "swrg:gui/roll/" + root).getFirst());
            }
            if (bulk) {
                compensateBatch(player, profile, strip, kind);
                var rewards = strip.subList(BULK_SHIFTS, BULK_SHIFTS + BULK_SIZE).stream()
                        .map(token -> normalize(token, kind)).toList();
                // One immutable acceptance, including all ten results, survives a reconnect.
                writePending(player, new Pending(3, kind, strip.subList(1, length), 3, 0, null, false, rewards));
            } else {
                // Keep both original ownership passes and their RNG draws for single openings.
                compensate(player, profile, strip, kind);
                compensate(player, profile, strip, kind);
                shift(strip);
                writePending(player,new Pending(2, kind, strip, 3, 0, normalize(strip.get(20), kind), false));
            }
            profile.keys[kind] -= cost;
            game.players().saveAtomic();
        } catch (IOException | RuntimeException failure) {
            before.restore(); icons.remove(player.getUUID()); decoded.remove(player.getUUID());
            System.err.println("Case acceptance retained old profile: " + failure.getMessage());
            player.sendSystemMessage(Component.translatable("commands.generic.failed"));
            return false;
        }
        active.add(player.getUUID());
        clickSound(player, kind);
        return true;
    }

    /** Exactly one invocation per server tick; UI refresh never advances this owner. */
    public void tick() {
        for (UUID id : List.copyOf(active)) {
            var player = game.server().getPlayerList().getPlayer(id);
            if (player == null) { active.remove(id); icons.remove(id); decoded.remove(id); continue; }
            if (game.items().timeStop().stopped(player.level())) continue;
            if (!hasPending(player)) { active.remove(id); icons.remove(id); decoded.remove(id); continue; }
            step(player);
        }
    }

    private void step(ServerPlayer player) {
        var profile = profile(player);
        var before = new MatchValueSnapshot(profile);
        Pending old = read(player);
        boolean click = false, award = false, complete = false, normalized = false;
        Pending next;
        try {
            if (old.isBulk()) {
                next = advanceBatch(old);
                click = next.strip().size() < old.strip().size();
                award = !old.paid() && next.paid();
                complete = next.phase() == BULK_END;
            } else if (old.timer() > 0) {
                next = new Pending(old.version(),old.kind(),old.strip(),old.phase(),old.timer()-1,old.payout(),old.paid());
            } else {
                int phase = old.phase();
                var strip = new ArrayList<>(old.strip());
                if (phase >= 2 && phase <= 20) { shift(strip); click = true; }
                // Source cases1/2 filter at20; cases0/3/4 filter at22, before phase increment.
                int filter = old.kind()==1 || old.kind()==2 ? 20 : 22;
                Payout payout = old.payout();
                if (phase == filter) {
                    // Resume pre-Q24 journals with their original delayed filter.
                    if (old.version()==1) {
                        compensate(player, profile, strip, old.kind());
                        payout = normalize(strip.get(2), old.kind());
                    }
                    normalized = true;
                }
                int timer = phase<=14 ? 1 : phase<=18 ? 2 : phase==19 ? 3 : phase==20 ? 4 : 0;
                // Driver decrements freshly assigned positive timers in the same source tick.
                timer = Math.max(0, timer-1);
                phase++;
                boolean paid = old.paid();
                if (phase == 25 && !paid) {
                    if (payout == null) throw new IllegalStateException("Payout not durably normalized before phase25");
                    paid = true;
                    award = true;
                }
                next = new Pending(old.version(),old.kind(),strip,phase,timer,payout,paid);
                complete = phase == 30;
            }
            if (award) pay(profile, next);
            writePending(player,complete ? null : next);
            // Payout+paid are one atomic file replacement; projections occur only after success.
            // Ordinary animation is in-memory. Existing autosave can persist any intermediate
            // phase; a crash otherwise replays that same immutable strip from its last save.
            if (normalized || award) game.players().saveAtomic();
        } catch (IOException | RuntimeException failure) {
            before.restore(); decoded.remove(player.getUUID());
            System.err.println("Case tick retained committed phase: " + failure.getMessage());
            // Pause until the player reopens; a failed disk must not produce per-tick errors.
            active.remove(player.getUUID());
            player.sendSystemMessage(Component.translatable("commands.generic.failed"));
            return;
        }
        if (click) clickSound(player, old.kind());
        if (award) publish(player, next);
        if (complete) forget(player);
    }

    private static void pay(Profile profile, Pending roll) {
        if (roll.isBulk()) for (var reward : roll.batch()) apply(profile, reward);
        else apply(profile, roll.payout());
    }

    // A Santa reel can also contain legacy prizes without quality. Interleave those
    // at the corresponding catalog tiers, without assigning them a displayed quality.
    private record Notice(Payout reward, Token winner, double order) {
        Notice(Payout reward, Token winner) {
            this(reward, winner, winner.seasonal() != null ? winner.seasonal().quality()
                    : switch (winner.tier()) { case 1 -> 10; case 2 -> 100; case 3 -> 200; default -> 500; });
        }
    }

    private void publish(ServerPlayer player, Pending roll) {
        LbcSourceUnlocks.publish(player, profile(player));
        if (roll.isBulk()) {
            // Stable sort only the chat projection. Award order and duplicate compensation
            // remain exactly as committed, including when a match skips the animation.
            var notices = new ArrayList<Notice>(BULK_SIZE);
            for (int i = 0; i < BULK_SIZE; i++) notices.add(new Notice(roll.batch().get(i), roll.strip().get(i)));
            notices.sort(Comparator.comparingDouble(Notice::order));
            for (var notice : notices) announce(player, notice, true);
        } else announce(player, new Notice(roll.payout(), roll.strip().get(2)), false);
        notifySound(player,SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 1, 1);
    }

    // Skip only the animation. Even the winning icons must come from the already
    // accepted strip, independent of the current event or newly acquired unlocks.
    private Pending finalCards(ServerPlayer player, Pending roll) {
        if (roll.isBulk()) {
            var strip = roll.strip().subList(roll.strip().size() - SNAKE.length, roll.strip().size());
            return new Pending(3, roll.kind(), strip, BULK_PAY, 0, null, true, roll.batch());
        }
        var strip = new ArrayList<>(roll.strip());
        for (int phase = roll.phase(); phase <= 20; phase++) shift(strip);
        Payout payout = roll.payout();
        if (roll.version() == 1 && payout == null) {
            // Legacy journals from before the up-front ownership pass.
            compensate(player, profile(player), strip, roll.kind());
            payout = normalize(strip.get(2), roll.kind());
        }
        return new Pending(roll.version(), roll.kind(), strip, 25, 0, payout, true);
    }

    /** Match start and spectator return settle all online reels in a single profile write. */
    public boolean finishBeforeMatch() {
        return finish(game.server().getPlayerList().getPlayers().stream().filter(this::hasPending).toList(), true);
    }

    private boolean finish(List<ServerPlayer> players, boolean notify) {
        if (players.isEmpty()) return true;
        var backups = new ArrayList<MatchValueSnapshot>();
        var awards = new HashMap<ServerPlayer, Pending>();
        try {
            for (var player : players) {
                var profile = profile(player);
                var pending = read(player);
                backups.add(new MatchValueSnapshot(profile));
                if (!pending.paid()) {
                    var roll = finalCards(player, pending);
                    pay(profile, roll);
                    awards.put(player, roll);
                }
                writePending(player, null);
            }
            game.players().saveAtomic();
        } catch (IOException | RuntimeException failure) {
            for (var backup : backups) backup.restore();
            System.err.println("Case settlement retained accepted journals: " + failure.getMessage());
            return false;
        }
        // A disconnected player's native tags/advancements are projected on join.
        // A failed notification can never undo a durable settlement.
        for (var player : players) {
            try {
                if (notify && awards.containsKey(player)) publish(player, awards.get(player));
            } catch (RuntimeException failure) {
                System.err.println("Committed case notification failed: " + failure.getMessage());
            } finally { forget(player); }
        }
        return true;
    }

    // 37 remaining moves + 25 braking ticks. Pay on tick 70, return on tick 80.
    // Only the braking curve changes so in-flight rolls retain their cards and paid marker.
    private static Pending advanceBatch(Pending old) {
        int phase = old.phase();
        int timer = old.timer();
        List<Token> strip = old.strip();
        if (timer > 0) timer--;
        else {
            if (phase < BULK_LAST_MOVE) {
                strip = strip.subList(1, strip.size());
                timer = phase < 26 ? 0 : phase < 33 ? 1 : phase < 36 ? 2 : 3;
            }
            phase++;
        }
        return new Pending(3, old.kind(), strip, phase, timer, null, old.paid() || phase >= BULK_PAY, old.batch());
    }

    /** Pure cache read for the nine-card reel or the snake. */
    public View renderView(ServerPlayer player) {
        if (!hasPending(player)) return null;
        var state = read(player);
        var cached = icons.get(player.getUUID());
        if (cached == null) throw new IllegalStateException("Case view before join/open hydration");
        int size = state.isBulk() ? SNAKE.length : 9;
        var visible = new ArrayList<ItemStack>(size);
        for (int n=0;n<size;n++) {
            var token = state.strip().get(n);
            var icon = cached.get(token);
            if (icon == null) throw new IllegalStateException("Missing immutable case icon");
            // Both currencies use rewardcoin. Only the Pandora slot pays memcoins.
            var card = icon.copy();
            if (state.kind() == 4 && token.family().equals("rewardcoin"))
                OriginalGuiDesign.pandoraCoinIcon(card, token.value());
            visible.add(card);
        }
        return new View(state.kind(),5100+100*state.kind(),state.phase(),state.timer(),List.copyOf(visible),state.isBulk()?0:2,state.paid());
    }

    public void onJoin(ServerPlayer player) {
        forget(player);
        var profile = profile(player);
        var before = new MatchValueSnapshot(profile);
        try {
            if (LbcSourceUnlocks.importLegacy(player,profile)) game.players().saveAtomic();
        } catch (IOException failure) { before.restore(); throw new IllegalStateException("Source unlock migration failed",failure); }
        LbcSourceUnlocks.publish(player,profile);
        if (hasPending(player)) { hydrate(player,read(player)); active.add(player.getUUID()); }
    }

    public void onLeave(ServerPlayer player) {
        if (!hasPending(player) || !finish(List.of(player), false)) forget(player);
    }

    private void forget(ServerPlayer player) {
        active.remove(player.getUUID()); icons.remove(player.getUUID()); decoded.remove(player.getUUID());
    }

    /** Invoke after whole coordinator restored profiles AND native tags/advancements/RNG. */
    public void restored() {
        active.clear(); icons.clear(); decoded.clear();
        for (var player : game.server().getPlayerList().getPlayers()) restored(player);
    }

    /** Delayed rollback login already restored canonical ownership; never import future tags. */
    public void restored(ServerPlayer player) {
        if(game.menus()!=null)game.menus().newDrop().joined(player);
        forget(player);
        LbcSourceUnlocks.publish(player,profile(player));
        if (hasPending(player)) { hydrate(player,read(player)); active.add(player.getUUID()); }
    }

    private PlayerStore.Profile profile(ServerPlayer player) { return game.players().get(player.getUUID()); }

    private void writePending(ServerPlayer player,Pending pending) {
        String serialized=pending==null?"":JSON.toJson(pending);
        profile(player).casePending=serialized;
        if(pending==null)decoded.remove(player.getUUID());
        else decoded.put(player.getUUID(),new Decoded(serialized,pending));
    }

    private Pending read(ServerPlayer player) {
        String serialized=profile(player).casePending;
        var cached=decoded.get(player.getUUID());
        // Identity follows Profile's immutable scalar. Whole-profile restore/string replacement
        // invalidates this derived decode automatically, without JSON parsing every frame.
        if(cached!=null && cached.serialized()==serialized)return cached.pending();
        Pending pending = JSON.fromJson(serialized,Pending.class);
        if (pending==null || pending.kind()<0 || pending.kind()>4 || pending.phase()<3
                || pending.timer()<0 || pending.timer()>3 || !validJournal(pending))
            throw new IllegalStateException("Malformed committed case; retain profile for repair, never reroll/refund");
        decoded.put(player.getUUID(),new Decoded(serialized,pending));
        return pending;
    }

    private static boolean validJournal(Pending pending) {
        if (!pending.isBulk()) return (pending.version()==1 || pending.version()==2)
                && pending.strip().size()==27 && pending.phase()<=29
                && (pending.payout()!=null || pending.version()==1 && !pending.paid());
        int remaining = Math.max(0, BULK_LAST_MOVE - pending.phase());
        return pending.phase() < BULK_END && pending.paid() == (pending.phase() >= BULK_PAY)
                && pending.batch() != null && pending.batch().size() == BULK_SIZE
                && pending.strip().size() == SNAKE.length + remaining;
    }

    private static void shift(List<Token> strip) {
        // Source copies0<-1 ...25<-26. Slot26 remains unchanged, never wrap or append a new roll.
        for (int n=0;n<26;n++) strip.set(n,strip.get(n+1));
    }

    private List<Token> draw(ServerPlayer player,String table) {
        long seed;
        do { seed=player.level().getRandom().nextLong(); } while(seed==0); // native zero seed means unseeded
        return materialize(player,table,seed);
    }

    private List<Token> materialize(ServerPlayer player,String table,long seed) {
        var params=new LootParams.Builder(player.level()).withParameter(LootContextParams.ORIGIN,player.position())
                .withParameter(LootContextParams.THIS_ENTITY,player).create(LootContextParamSets.COMMAND);
        var nativeTable=game.server().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE,Identifier.parse(table)));
        var stacks=nativeTable.getRandomItems(params,seed);
        int expected=table.contains("/have/")?27:1;
        if(stacks.size()!=expected)throw new IllegalStateException("Source case table output cardinality "+table+": "+stacks.size());
        var tokens=new ArrayList<Token>(expected);
        var cache=icons.computeIfAbsent(player.getUUID(),ignored->new HashMap<>());
        for(int n=0;n<stacks.size();n++) {
            var data=LbcFartus.data(stacks.get(n));
            if(data.getStringOr("new_year_reward","").equals(me.skywars2.game.players.NewYearDrops.GIFT_CAGE)) {
                var gift=me.skywars2.game.players.NewYearDrops.Drop.giftCage();
                var token=new Token("skywars2:gift_cage",seed,n,"new_year",0,4,gift);
                cache.put(token,NewYearRewardIcons.drop(player,gift));tokens.add(token);continue;
            }
            String family="";int value=0;
            for(String field:new String[]{"rewardkit","rewardskill","rewardbar","rewardsound","rewardcoin","drop"}) {
                int found=data.getIntOr(field,0);
                if(found!=0) { if(!family.isEmpty())throw new IllegalStateException("Ambiguous source token");family=field;value=found; }
            }
            // In case4 reward is an integer; case0 token dispatch uses a string with the same key.
            int suffix=data.getIntOr("reward",0);
            if(suffix!=0) { if(!family.isEmpty())throw new IllegalStateException("Ambiguous suffix token");family="suffix";value=suffix; }
            int tier=tier(family,value);
            Token token=new Token(table,seed,n,family,value,tier);
            if(stacks.get(n).getHoverName().getString().isBlank())throw new IllegalStateException("Unresolved native case title "+table+"/"+family+"/"+value);
            cache.put(token,stacks.get(n).copy());tokens.add(token);
        }
        return List.copyOf(tokens);
    }

    private void hydrate(ServerPlayer player,Pending pending) {
        // Deterministic native replay only on cache construction, never on animation/render ticks.
        var cached=icons.computeIfAbsent(player.getUUID(),ignored->new HashMap<>());
        for(Token token:pending.strip())if(!cached.containsKey(token)) {
            if(token.seasonal()!=null) {
                boolean artifact=token.family().equals("santofact")&&token.table().equals("skywars2:santofact")
                        &&me.skywars2.game.players.NewYearDrops.ARTIFACT.equals(token.seasonal().kind());
                boolean gift=token.family().equals("new_year")&&token.table().equals("skywars2:gift_cage")
                        &&me.skywars2.game.players.NewYearDrops.GIFT_CAGE.equals(token.seasonal().kind());
                boolean current=token.table().equals("skywars2:seasonal_v3")&&
                        (token.family().equals("new_year")&&token.value()==0&&token.seasonal().depositable()
                        ||token.family().equals("drop")&&token.value()==token.seasonal().requestId());
                if(!artifact&&!gift&&!current)
                    throw new IllegalStateException("Invalid frozen seasonal token; preserve journal");
                cached.put(token,NewYearRewardIcons.drop(player,token.seasonal()));
                continue;
            }
            var replay=materialize(player,token.table(),token.seed());
            if(token.output()<0||token.output()>=replay.size()||!token.equals(replay.get(token.output())))
                throw new IllegalStateException("Committed token differs from registered source; do not reroll");
        }
    }

    private void compensateBatch(ServerPlayer player, Profile profile, List<Token> strip, int kind) {
        var reserved = new java.util.HashSet<String>();
        var pools = new HashMap<Integer, java.util.ArrayDeque<Token>>();
        for (int i = 0; i < strip.size(); i++) {
            Token token = strip.get(i);
            String entitlement = unlock(token);
            // Stackable winter prizes and currencies never reserve an entitlement.
            if (entitlement.isEmpty()) continue;
            boolean owned = token.family().equals("drop")
                    ? LbcDropRequests.collected(player, profile, token.value())
                    : LbcSourceUnlocks.has(player, profile, entitlement);
            // Only winning cards count as ownership for later wins in this batch.
            boolean winner = i >= BULK_SHIFTS && i < BULK_SHIFTS + BULK_SIZE;
            if (!owned && (!winner || reserved.add(entitlement))) continue;
            var pool = pools.computeIfAbsent(token.tier(), ignored -> new java.util.ArrayDeque<>());
            if (pool.isEmpty()) pool.addAll(draw(player, compensationTable(token.tier(), kind == 4)));
            strip.set(i, pool.removeFirst());
        }
        icons.get(player.getUUID()).keySet().retainAll(strip);
    }

    private static String compensationTable(int tier, boolean mem) {
        return "swrg:gui/roll/have/" + (char)('a' + tier - 1) + (mem ? "_m" : "");
    }

    private void compensate(ServerPlayer player,PlayerStore.Profile profile,List<Token> strip,int kind) {
        if(kind==0||kind==1)compensateFamily(player,profile,strip,"rewardkit",4,false);
        if(kind==0||kind==2)compensateFamily(player,profile,strip,"rewardskill",4,false);
        if(kind==0||kind==3) {
            compensateFamily(player,profile,strip,"rewardbar",4,false);
            compensateFamily(player,profile,strip,"rewardsound",4,false);
        }
        if(kind==4) {
            // Source legendary step removes suffix26 AND owned manual-request entitlements before one insert.
            for(int tier=1;tier<=4;tier++)replaceOwned(player,profile,strip,"suffix",tier,true);
        }
        icons.get(player.getUUID()).keySet().retainAll(strip);
    }

    private void compensateFamily(ServerPlayer player,PlayerStore.Profile profile,List<Token> strip,String family,int tiers,boolean mem) {
        for(int tier=1;tier<=tiers;tier++) {
            if(family.equals("rewardbar")&&tier==2)continue; // absent source b branch
            replaceOwned(player,profile,strip,family,tier,mem);
        }
    }

    private void replaceOwned(ServerPlayer player,PlayerStore.Profile profile,List<Token> strip,String family,int tier,boolean mem) {
        for(int n=0;n<strip.size();n++) {
            Token t=strip.get(n);
            boolean matches=t.family().equals(family)||(mem&&tier==4&&t.family().equals("drop"));
            boolean owned=t.family().equals("drop")?LbcDropRequests.collected(player,profile,t.value()):LbcSourceUnlocks.has(player,profile,unlock(t));
            if(matches&&t.tier()==tier&&owned)strip.set(n,null);
        }
        // Each source have step executes the27-output insert even if there are no holes. Preserve RNG draws.
        List<Token> compensation=draw(player,compensationTable(tier,mem));
        int output=0;
        for(int n=0;n<strip.size();n++)if(strip.get(n)==null)strip.set(n,compensation.get(output++));
    }

    private static int tier(String family,int n) {
        return switch(family) {
            case "rewardkit" -> range(n,20,n<=7?1:n<=12?2:n<=17?3:4);
            case "rewardskill" -> range(n,11,n<=4?1:n<=7?2:n<=9?3:4);
            case "rewardbar" -> range(n,20,n<=16?1:n<=19?3:4);
            case "rewardsound" -> range(n,13,n<=7?1:n<=10?2:n==11?3:4);
            case "suffix" -> range(n,26,n<=16?1:n<=22?2:n<=25?3:4);
            case "drop" -> range(n,LbcDropRequests.MAX_ID,4);
            case "rewardcoin" -> range(n,4,n);
            default -> throw new IllegalStateException("Unknown case token family "+family);
        };
    }
    private static int range(int n,int max,int tier) { if(n<1||n>max)throw new IllegalStateException("Out-of-range case token");return tier; }
    public static String unlock(Token token) {
        return switch(token.family()) {
            case "rewardkit" -> "swrg.kit"+token.value();
            case "rewardskill" -> "swrg.skill"+token.value();
            case "rewardbar" -> "swrg.bars"+token.value();
            case "rewardsound" -> "swrg.sound"+token.value();
            case "suffix" -> "swrg:rewards/suffix_"+token.value();
            case "drop" -> LbcDropRequests.earnedKey(token.value());
            default -> "";
        };
    }
    private static Payout normalize(Token token,int kind) {
        if(token.seasonal()!=null&&me.skywars2.game.players.NewYearDrops.REQUEST.equals(token.seasonal().kind()))
            return new Payout(LbcDropRequests.earnedKey(token.seasonal().requestId()),0,0,"new_drop_request",true);
        if(token.seasonal()!=null)return new Payout("new_year_drop:"+JSON.toJson(token.seasonal()),0,0,"skywars2.santofact.received",false);
        if(token.family().equals("rewardcoin"))return new Payout("",kind==4?0:COINS[token.value()],kind==4?COINS[token.value()]:0,kind==4?"reward.memcoin":"reward.coin",false);
        String message=switch(token.family()) { case "rewardkit" -> "reward.kit";case "rewardskill" -> "reward.skill";
            case "rewardbar" -> "reward.bar";case "rewardsound" -> "reward.sound";case "suffix" -> "new_suffix";case "drop" -> "new_drop_request";default -> throw new IllegalStateException(); };
        return new Payout(unlock(token),0,0,message,token.family().equals("drop"));
    }
    private static void apply(PlayerStore.Profile profile,Payout payout) {
        if(payout.unlock().startsWith("new_year_drop:")) {
            me.skywars2.game.players.NewYearDrops.grant(profile,JSON.fromJson(payout.unlock().substring("new_year_drop:".length()),
                    me.skywars2.game.players.NewYearDrops.Drop.class));
            return;
        }
        profile.coins=Math.addExact(profile.coins,payout.coins());
        profile.memcoins=Math.addExact(profile.memcoins,payout.memcoins());
        if(payout.manualClaim()) {
            int id=LbcDropRequests.earnedId(payout.unlock());
            if(id==0)throw new IllegalStateException("Invalid manual entitlement");
            LbcDropRequests.grant(profile,id);return;
        }
        if(!payout.unlock().isEmpty()) {
            if(!LbcSourceUnlocks.valid(payout.unlock()))throw new IllegalStateException("Invalid normalized payout");
            profile.revokedLegacyUnlocks.remove(payout.unlock());
            profile.legacyUnlocks.add(payout.unlock());
        }
    }
    private void announce(ServerPlayer player, Notice notice, boolean bulk) {
        var winner = notice.winner();
        var payout = notice.reward();
        var card = icons.get(player.getUUID()).get(winner);
        String template = payout.message();
        if (winner.seasonal() != null) {
            // The original generic item message reads rarity from the lore and the
            // prize from the title. Do not copy artifact stats into chat or edit the reel.
            card = card.copy();
            double quality = notice.order();
            String rarity = switch (NewYearRewardIcons.tier(quality)) {
                case 0 -> "rare.a";
                case 1 -> "rare.b";
                case 2 -> "rare.c";
                default -> "rare.d";
            };
            card.set(DataComponents.LORE, new ItemLore(List.of(
                    OriginalGuiDesign.sourceMessage(rarity, player, profile(player), game.config()),
                    Component.literal(" (").append(Component.translatableWithFallback("skywars2.new_year.quality",
                            "Quality: %s", SantofactIcons.number(quality))).append(")").withStyle(ChatFormatting.GOLD))));
            String kind = winner.seasonal().kind();
            if (!NewYearDrops.ARTIFACT.equals(kind))
                card.set(DataComponents.CUSTOM_NAME, NewYearRewardIcons.upgraderName(kind).withStyle(card.getHoverName().getStyle()));
            template = "reward.coin";
        } else if (payout.manualClaim()) {
            if (bulk) LbcDropRequests.announceCompact(player);
            else LbcDropRequests.announce(player);
            return;
        } else if (winner.family().equals("suffix")) {
            card = card.copy();
            card.set(DataComponents.CUSTOM_NAME, Component.translatable("skywars2.upgrader.type.suffix", card.getHoverName()));
            template = "reward.coin";
        }
        var message = OriginalGuiDesign.sourceMessage(template, player, profile(player), game.config(), card);
        if (winner.seasonal() != null && NewYearDrops.REQUEST.equals(winner.seasonal().kind()))
            LbcDropRequests.announceCase(player, bulk, message);
        else player.sendSystemMessage(message);
    }
    private static void notifySound(ServerPlayer player,net.minecraft.sounds.SoundEvent sound,SoundSource category,float volume,float pitch){
        var at=LbcFpvDrone.viewpoint(player);
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(net.minecraft.core.Holder.direct(sound),category,at.x,at.y,at.z,volume,pitch,0));
    }
    private static void clickSound(ServerPlayer player,int kind) {
        notifySound(player,SoundEvents.UI_BUTTON_CLICK.value(),kind==3?SoundSource.MASTER:SoundSource.PLAYERS,.5f,1);
    }
}
