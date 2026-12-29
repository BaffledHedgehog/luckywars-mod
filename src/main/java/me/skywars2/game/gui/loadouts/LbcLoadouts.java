package me.skywars2.game.gui.loadouts;

import com.google.gson.JsonParser;

import me.skywars2.game.GameController;
import me.skywars2.game.core.config.GameConfig;
import me.skywars2.game.effects.ItemEffectLevels;
import me.skywars2.game.effects.LbcParasite;
import me.skywars2.game.entities.LbcDimensionItems;
import me.skywars2.game.gui.OriginalGuiDesign;
import me.skywars2.game.match.checkpoints.MatchPlayerCheckpoint;
import me.skywars2.game.players.PlayerStore;
import me.skywars2.game.skills.levelups.LbcResolvedLevelups;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.LootParams;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import me.skywars2.game.skills.LbcInventorySkills;
import me.skywars2.game.skills.LbcSkills;
import me.skywars2.game.skills.levelups.LbcManaLevelups;
import me.skywars2.game.skills.levelups.LbcRandomStatLevelup;

/** LBC selection, initial grants and attribute cleanup; no legacy tick/function engine. */
public final class LbcLoadouts {
    public enum Kind { KITS, SKILLS, LEVELUPS, TRINKETS }
    public record CatalogEntry(int id, String menuTable, String grantTable, List<String> names, List<String> lore) {}

    public static List<CatalogEntry> catalog(Kind kind) {
        return CATALOG.get(kind).stream().map(entry -> {
            var text = OriginalGuiDesign.loadoutText(entry.page(), entry.slot());
            return new CatalogEntry(entry.id(), text.menuTable(), entry.table(), text.names(), text.lore());
        }).toList();
    }

    /** Physical sources only, without menu text, unlock gates or a player selection. */
    public static List<String> grantTables(Kind kind) {
        return CATALOG.get(kind).stream().map(Entry::table)
                .filter(table -> table != null && !table.isBlank()).distinct().toList();
    }

    private record Modifier(Holder<Attribute> attribute, AttributeModifier value) {}
    private record UnlockNotification(String subtitle, List<String> requiresAll) {}
    private record Entry(int id, int page, int slot, String table, String gate,
                         String lockedKey, List<Modifier> modifiers) {}
    private static final EnumMap<Kind, List<Entry>> CATALOG = readCatalog();
    private static final EnumMap<Kind, Map<Integer,Entry>> BY_ID = indexIds();
    private static final Map<String, UnlockNotification> UNLOCK_NOTIFICATIONS = readUnlockNotifications();
    private final GameController game;
    private final GameConfig config;
    private final PlayerStore players;
    private final LbcResolvedLevelups resolvedLevelups;
    private final java.util.Map<java.util.UUID, ServerPlayer> resistanceOwners = new java.util.HashMap<>();
    private int skillTickCounter;
    private final Set<java.util.UUID> inventorySkillsChanging=new java.util.HashSet<>();
    private final Set<java.util.UUID> pendingInventorySkills=new java.util.LinkedHashSet<>();
    // Сетевое отображение читает только опубликованный снимок, не изменяемые профили/файлы с Netty-потока.
    private final java.util.concurrent.ConcurrentMap<java.util.UUID, Boolean> artifactReaders = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.ConcurrentMap<java.util.UUID, Boolean> knowledgeViews = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile Set<String> knowledgeChatSenders = Set.of();

    public LbcLoadouts(GameController game, GameConfig config, PlayerStore players) {
        this.game = game; this.config = config; this.players = players;
        resolvedLevelups = new LbcResolvedLevelups(game);
    }

    /** Резервная сверка косметического доступа после команд/внешних правок профиля, без изменения предметов. */
    public void tick() {
        if(!pendingInventorySkills.isEmpty())for(var id:List.copyOf(pendingInventorySkills)){
            var player=game.server().getPlayerList().getPlayer(id);
            if(player==null){pendingInventorySkills.remove(id);continue;}
            inventoryChanged(player);
        }
        if (++skillTickCounter < 20) return;
        skillTickCounter = 0;
        tickSecond();
    }

    /** Периодическая сверка только флагов; инвентари и сущности отправляются лишь при изменившемся доступе. */
    public void tickSecond() {
        refreshArtifactViews();
        refreshKnowledgeViews();
        artifactReaders.keySet().removeIf(id -> game.server().getPlayerList().getPlayer(id) == null);
        knowledgeViews.keySet().removeIf(id -> game.server().getPlayerList().getPlayer(id) == null);
    }

    /** Netty/Polymer читают только опубликованные флаги, без профилей, scoreboard и мира. */
    public boolean hidesKnowledge(ServerPlayer player) {
        return !game.balanceLegacy() && player != null && knowledgeViews.getOrDefault(player.getUUID(), false);
    }

    public boolean isKnowledgeChatSender(Component name) { return knowledgeChatSenders.contains(name.getString()); }

    private void refreshKnowledgeViews() {
        var names = new java.util.HashSet<String>();
        for (var player : game.server().getPlayerList().getPlayers()) {
            names.add(player.getDisplayName().getString());
            names.add(player.getName().getString());
            refreshKnowledgeView(player);reconcileReactiveSkills(player);
        }
        knowledgeChatSenders = Set.copyOf(names);
    }

    public void refreshKnowledgeView(ServerPlayer player) {
        boolean hidden = !game.balanceLegacy() && players.get(player.getUUID()).lbcChallenge == 1;
        boolean wasHidden = knowledgeViews.getOrDefault(player.getUUID(), false);
        if (hidden == wasHidden) return;
        if (hidden) {
            // Очищаем ранее показанный UI до включения фильтра, иначе клиент сохранит его старые строки.
            game.attributeHud().clear(player);
            player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket(Component.empty()));
            var objectives = new java.util.HashSet<net.minecraft.world.scores.Objective>();
            var board = game.server().getScoreboard();
            for (var slot : net.minecraft.world.scores.DisplaySlot.values()) {
                var objective = board.getDisplayObjective(slot);
                if (objective != null) objectives.add(objective);
                player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket(slot, null));
            }
            for (var objective : objectives)
                player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetObjectivePacket(objective, 1));
        }
        knowledgeViews.put(player.getUUID(), hidden);
        LbcSkills.refreshKnowledgeViewer(player);
        game.items().invalidateHud(player);
        game.items().refreshHud(player);
        if (!hidden) {
            var board = game.server().getScoreboard();
            var objectives = new java.util.HashSet<net.minecraft.world.scores.Objective>();
            for (var slot : net.minecraft.world.scores.DisplaySlot.values()) {
                var objective = board.getDisplayObjective(slot);
                if (objective != null && objectives.add(objective))
                    for (var packet : board.getStartTrackingPackets(objective)) player.connection.send(packet);
            }
        }
    }

    public void joined(ServerPlayer player) {
        knowledgeViews.remove(player.getUUID());
        refreshKnowledgeViews();
    }

    public void left(ServerPlayer player) {
        if (!resolvedLevelups.rebuilding()) resolvedLevelups.forget(player.getUUID());
        pendingInventorySkills.remove(player.getUUID());
        knowledgeViews.remove(player.getUUID());
        artifactReaders.remove(player.getUUID());
    }
    public boolean readsArtifacts(ServerPlayer player) { return artifactReaders.getOrDefault(player.getUUID(), false); }
    public void refreshArtifactViews() {
        for (ServerPlayer player : game.server().getPlayerList().getPlayers()) refreshArtifactView(player);
    }
    public void refreshArtifactView(ServerPlayer player) {
        boolean enabled = skillsEnabled() && players.get(player.getUUID()).lbcSkill == 3;
        var previous = artifactReaders.put(player.getUUID(), enabled);
        if (enabled != Boolean.TRUE.equals(previous)) LbcSkills.refreshViewer(player);
    }

    private static Map<String, UnlockNotification> readUnlockNotifications() {
        try (var input = LbcLoadouts.class.getResourceAsStream("/skywars2/lbc_unlock_notifications.json")) {
            if (input == null) throw new IllegalStateException("Missing LBC unlock notification map");
            var root = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
            var notifications = new HashMap<String, UnlockNotification>();
            for (var entry : root.getAsJsonObject("notifications").entrySet()) {
                var value = entry.getValue().getAsJsonObject();
                var requirements = new ArrayList<String>();
                if (value.has("requires_all")) for (var id : value.getAsJsonArray("requires_all")) {
                    requirements.add(id.getAsString());
                }
                notifications.put(entry.getKey(), new UnlockNotification(value.get("subtitle").getAsString(), List.copyOf(requirements)));
            }
            return Map.copyOf(notifications);
        } catch (Exception failure) {
            throw new IllegalStateException("Invalid LBC unlock notification map", failure);
        }
    }

    /** Source subtitle for mapping audits; null means this advancement has no restored gain notification. */
    public static Component sourceSubtitle(AdvancementHolder advancement) {
        var notification = UNLOCK_NOTIFICATIONS.get(advancement.id().toString());
        return notification == null ? null : Component.translatable(notification.subtitle);
    }

    /** Called after a native criterion award; emits only a newly completed, source-mapped unlock. */
    public boolean advancementAwarded(ServerPlayer player, AdvancementHolder advancement) {
        if (game.isObserver(player)) return false;
        var notification = UNLOCK_NOTIFICATIONS.get(advancement.id().toString());
        if (notification == null || !player.getAdvancements().getOrStartProgress(advancement).isDone()) return false;
        for (String requiredId : notification.requiresAll) {
            var required = game.server().getAdvancements().get(Identifier.parse(requiredId));
            if (required == null || !player.getAdvancements().getOrStartProgress(required).isDone()) return false;
        }
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(Component.literal(" ")));
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket(Component.translatable(notification.subtitle)));
        return true;
    }

    private static EnumMap<Kind, List<Entry>> readCatalog() {
        var catalog = new EnumMap<Kind, List<Entry>>(Kind.class);
        try (var input = LbcLoadouts.class.getResourceAsStream("/skywars2/lbc_loadouts.json")) {
            if (input == null) throw new IllegalStateException("Missing LBC catalog");
            var json = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
            for (Kind kind : Kind.values()) {
                var entries = new ArrayList<Entry>();
                for (var element : json.getAsJsonArray(kind.name().toLowerCase(java.util.Locale.ROOT))) {
                    var entry = element.getAsJsonObject();
                    var modifiers = new ArrayList<Modifier>();
                    if (entry.has("modifiers")) for (var raw : entry.getAsJsonArray("modifiers")) {
                        var m = raw.getAsJsonObject();
                        var holder = BuiltInRegistries.ATTRIBUTE.get(Identifier.parse(m.get("attribute").getAsString())).orElseThrow();
                        modifiers.add(new Modifier(holder, new AttributeModifier(Identifier.parse(m.get("key").getAsString()),
                                m.get("amount").getAsDouble(), AttributeModifier.Operation.valueOf(m.get("operation").getAsString().toUpperCase(java.util.Locale.ROOT)))));
                    }
                    entries.add(new Entry(entry.get("id").getAsInt(), entry.get("page").getAsInt(), entry.get("slot").getAsInt(),
                            entry.has("table") ? entry.get("table").getAsString() : null,
                            entry.has("gate") ? entry.get("gate").getAsString() : null,
                            entry.has("lockedKey") ? entry.get("lockedKey").getAsString() : null, List.copyOf(modifiers)));
                }
                catalog.put(kind, List.copyOf(entries));
            }
            return catalog;
        } catch (Exception failure) {
            throw new IllegalStateException("Invalid prepared LBC loadout catalog", failure);
        }
    }

    private static EnumMap<Kind,Map<Integer,Entry>> indexIds(){
        var index=new EnumMap<Kind,Map<Integer,Entry>>(Kind.class);
        for(var kind:Kind.values()){
            var ids=new HashMap<Integer,Entry>();for(var entry:CATALOG.get(kind))ids.putIfAbsent(entry.id,entry);
            index.put(kind,Map.copyOf(ids));
        }
        return index;
    }
    private static Entry byId(Kind kind, int id) {return BY_ID.get(kind).get(id);}

    private static Entry bySlot(Kind kind, int page, int slot) {
        return CATALOG.get(kind).stream().filter(entry -> entry.page == page && entry.slot == slot).findFirst().orElse(null);
    }

    /** Presets share the live catalog and ownership gates; they cannot unlock a perk. */
    int selectableId(ServerPlayer player, Kind kind, int id) {
        var entry = byId(kind, id);
        return entry != null && allowed(player, entry) ? id : 0;
    }

    public net.minecraft.world.item.ItemStack preview(ServerPlayer player, Kind kind, int id) {
        var entry = byId(kind, id);
        return entry == null ? new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BARRIER)
                : OriginalGuiDesign.button(player, "lbc", entry.page, entry.slot, players.get(player.getUUID()), config);
    }

    private void changeSkill(ServerPlayer player, PlayerStore.Profile profile, int id) {
        if (profile.lbcSkill != id) { game.items().phoenix().forget(player); game.items().cinema().forget(player); }
        game.items().rainbowAura().clear(player); game.items().psychblindSkill().clear(player.getUUID());
        game.items().godClaw().clear(player); game.items().expansionSkill().clear(player);
        game.items().stoneGolemSkill().clear(player); game.items().championSkill().clear(player);
        game.items().symbioteSkill().clear(player); game.items().zeusSkill().clear(player);
        game.items().machinegunSkill().clear(player); game.items().containedSkills().clear(player);
        profile.lbcSkill = id; refreshArtifactView(player);
        LbcParasite.beforeEffects(player); game.items().containedSkills().beforeEffects(player);
    }

    public void restoreSelection(ServerPlayer player, int kit, int skill, int[] levelups, int[] trinkets) {
        var profile = players.get(player.getUUID());
        profile.lbcKit = selectableId(player, Kind.KITS, kit);
        changeSkill(player, profile, selectableId(player, Kind.SKILLS, skill));
        java.util.Arrays.fill(profile.levelups, 0); java.util.Arrays.fill(profile.trinkets, 0);
        java.util.Arrays.fill(profile.santofactSlots,null);
        int used = 0; var seen = new java.util.HashSet<Integer>();
        for (int id : levelups) if (used < Math.min(config.lbcLevelupLimit, profile.levelups.length)
                && selectableId(player, Kind.LEVELUPS, id) != 0 && seen.add(id)) profile.levelups[used++] = id;
        profile.lbcLevelupSlot = used % Math.max(1, config.lbcLevelupLimit);
        used = 0;
        for (int id : trinkets) if (used < Math.min(config.lbcTrinketLimit, profile.trinkets.length)
                && selectableId(player, Kind.TRINKETS, id) != 0) profile.trinkets[used++] = id;
        profile.lbcTrinket = used == 0 ? 0 : profile.trinkets[used - 1];
        profile.lbcTrinketSlot = used % Math.max(1, config.lbcTrinketLimit);
        inventoryChanged(player); reconcileReactiveSkills(player); game.selectedSkillChanged(player);
    }

    public static Set<String> unlockIds() {
        return CATALOG.values().stream().flatMap(List::stream).map(Entry::gate)
                .filter(java.util.Objects::nonNull).collect(Collectors.toUnmodifiableSet());
    }

    /** Explicit administrative migration grant; ordinary selection never grants itself access. */
    public boolean unlock(ServerPlayer player, String advancement) {
        if (!game.canUseMenus(player) || !unlockIds().contains(advancement)) return false;
        players.get(player.getUUID()).lbcUnlocks.add(advancement);
        players.save();
        return true;
    }

    private boolean allowed(ServerPlayer player, Entry entry) {
        return config.ranked || game.debugPerks(player) || entry.gate == null || hasUnlock(player, entry.gate);
    }

    /** Shared live skill admission; immunity checks never advance clocks or query suppressors. */
    public boolean skillsEnabled(){return config.lbcSkills&&!game.balanceLegacy();}
    public void reconcileReactiveSkills(ServerPlayer player){
        game.items().projectileLevelups().reconcile(player);
        int selected=players.get(player.getUUID()).lbcSkill;
        game.items().rainbowAura().selected(player,selected==32);
        if(selected==36||game.items().psychblindSkill().enrolled(player))game.items().psychblindSkill().reconcile(player);
    }

    public boolean hasSkill(ServerPlayer player,int skill){
        if(game.balanceLegacy()||!skillsEnabled()||players.get(player.getUUID()).lbcSkill!=skill)return false;
        var entry=byId(Kind.SKILLS,skill);
        return entry!=null&&allowed(player,entry)&&game.playing()&&game.stage()!=GameController.Stage.ENDING
                &&player.isAlive()&&!player.isRemoved()&&player.level()==game.maps().level()
                &&game.canUseGameplayItems(player)&&!game.isObserver(player)&&LbcDimensionItems.ordinary(player)
                &&(game.items().wands().validRoleTarget(player,false)
                    ||skill==19&&player.isSpectator()&&game.items().edibleSpells().polymorphed(player)
                    &&java.util.Collections.disjoint(player.entityTags(),java.util.Set.of("spectator","rcdenyalways","strict_map_object","magic_academy","sauvojen_tuntija")));
    }

    /** Event-only permanent item upgrades; no inventory polling and no jammer admission. */
    public void inventoryChanged(ServerPlayer player){
        var id=player.getUUID();if(inventorySkillsChanging.contains(id))return;
        var profile=players.get(id);int skill=profile.lbcSkill;
        var entry=byId(Kind.SKILLS,skill);
        if(!skillsEnabled()||(skill!=4&&skill!=8&&skill!=11)||entry==null||!allowed(player,entry)
                ||!game.playing()||game.stage()==GameController.Stage.ENDING||!player.isAlive()||player.isRemoved()
                ||!game.canUseGameplayItems(player)||game.isObserver(player)
                ||!LbcDimensionItems.ordinary(player)||!game.items().wands().validRoleTarget(player,false)){
            pendingInventorySkills.remove(id);return;
        }
        if(game.server().tickRateManager().isFrozen()||!game.server().tickRateManager().runsNormally()
                ||game.items().timeStop().stopped(player.level())||game.items().wands().inputTimeStopped(player)){
            pendingInventorySkills.add(id);return;
        }
        pendingInventorySkills.remove(id);inventorySkillsChanging.add(id);
        try{if(LbcInventorySkills.apply(player,skill))player.getInventory().setChanged();}
        finally{inventorySkillsChanging.remove(id);}
    }

    public boolean hasUnlock(ServerPlayer player, String gate) {
        if (players.get(player.getUUID()).lbcUnlocks.contains(gate)) return true;
        // Нативное достижение либо явный административный grant открывает исходный перк.
        var advancement = game.server().getAdvancements().get(Identifier.parse(gate));
        return advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    public boolean challengeRewardAvailable(ServerPlayer player) {
        return config.ranked || game.debugPerks(player) || hasUnlock(player, "lbc:challenges/no_knowledge");
    }

    /** В одной исходной ячейке два разных выбора: испытание до достижения, набор после него. */
    public boolean selectChallenge(ServerPlayer player, int slot) {
        if (!game.canUseMenus(player) || game.items().actionsBlocked(player)) return false;
        var profile = players.get(player.getUUID());
        switch (slot) {
            case 0 -> {
                if (challengeRewardAvailable(player)) profile.lbcChallengeKit = 1;
                else {
                    if (!hasUnlock(player, "lbc:true_advancements/legends/academy/root")) {
                        player.sendSystemMessage(Component.translatable("lbc.adv.academy_upgraded.lore"));
                        return false;
                    }
                    profile.lbcChallenge = 1;
                }
            }
            case 24 -> { profile.lbcChallenge = 0; profile.lbcChallengeProgress = 0; }
            case 25 -> profile.lbcChallengeKit = 0;
            default -> { return false; }
        }
        players.saveDeferred();
        refreshKnowledgeView(player);
        return true;
    }

    public boolean challengeSelected(ServerPlayer player) {
        if(game.balanceLegacy())return false;
        var profile = players.get(player.getUUID());
        return challengeRewardAvailable(player) ? profile.lbcChallengeKit == 1
                : profile.lbcChallenge == 1 && hasUnlock(player, "lbc:true_advancements/legends/academy/root");
    }

    /** Считаем только состоявшееся повышение у NPC, а не готовность к нему или повторный клик. */
    public void academyPromoted(ServerPlayer player) {
        var profile = players.get(player.getUUID());
        if (profile.lbcChallenge != 1 || !game.playing() || !game.canUseGameplayItems(player)) return;
        if (++profile.lbcChallengeProgress >= 20) {
            profile.lbcChallenge = 0;
            profile.lbcChallengeProgress = 0;
            game.items().mana().award(player, "lbc:challenges/no_knowledge");
            refreshKnowledgeView(player);
            player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(Component.literal(" ")));
            player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket(
                    Component.translatable("challenge_completed")));
        }
        players.save();
    }

    /** Locked loadouts expose the actual advancement description on right click. */
    public void describeLocked(ServerPlayer player, Kind kind, int page, int slot) {
        var entry=bySlot(kind,page,slot);
        if(entry==null||allowed(player,entry)||entry.gate==null)return;
        var advancement=game.server().getAdvancements().get(Identifier.parse(entry.gate));
        if(advancement!=null)advancement.value().display().ifPresent(display ->
                player.sendSystemMessage(display.description()));
    }

    public boolean select(ServerPlayer player, Kind kind, int page, int slot) {
        if (!game.canUseMenus(player)) return false;
        Entry entry = bySlot(kind, page, slot);
        if (entry == null) {
            player.sendSystemMessage(Component.translatable("skywars2.lbc.pending"));
            return false;
        }
        if (!allowed(player, entry)) {
            player.sendSystemMessage(Component.translatable(entry.lockedKey));
            return false;
        }
        var profile = players.get(player.getUUID());
        switch (kind) {
            case KITS -> profile.lbcKit = entry.id;
            case SKILLS -> changeSkill(player, profile, entry.id);
            case TRINKETS -> {
                int limit = Math.max(1, config.lbcTrinketLimit);
                int slotIndex = Math.floorMod(profile.lbcTrinketSlot, limit);
                profile.trinkets[slotIndex] = entry.id;
                profile.lbcTrinketSlot = (slotIndex + 1) % limit;
                profile.lbcTrinket = entry.id;
            }
            case LEVELUPS -> {
                // Each selected upgrade is unique; duplicate clicks do not consume another slot.
                for (int selected : profile.levelups) if (selected == entry.id) return false;
                int slotIndex = Math.floorMod(profile.lbcLevelupSlot, config.lbcLevelupLimit);
                profile.levelups[slotIndex] = entry.id;
                profile.santofactSlots[slotIndex] = null;
                profile.lbcLevelupSlot = (slotIndex + 1) % config.lbcLevelupLimit;
            }
        }
        players.saveDeferred();
        if(kind==Kind.SKILLS){inventoryChanged(player);reconcileReactiveSkills(player);game.selectedSkillChanged(player);}
        return true;
    }

    public boolean selectSantofact(ServerPlayer player,String id) {
        if(!game.canUseMenus(player))return false;
        var profile=players.get(player.getUUID());
        var drop=me.skywars2.game.players.NewYearDrops.find(profile,id);
        if(drop==null || !me.skywars2.game.players.NewYearDrops.ARTIFACT.equals(drop.kind()))return false;
        for(var selected:profile.santofactSlots)if(id.equals(selected))return false;
        int limit=Math.clamp(config.lbcLevelupLimit,1,profile.levelups.length);
        int slot=Math.floorMod(profile.lbcLevelupSlot,limit);
        profile.levelups[slot]=0;profile.santofactSlots[slot]=id;
        profile.lbcLevelupSlot=(slot+1)%limit;
        players.saveDeferred();return true;
    }

    /** Build restoration grants no inventory: only currently owned artifact identities fit empty shared slots. */
    public void restoreSantofacts(ServerPlayer player,String[] ids) {
        if(ids==null)return;
        var profile=players.get(player.getUUID());var seen=new java.util.HashSet<String>();
        int limit=Math.clamp(config.lbcLevelupLimit,1,profile.levelups.length);
        for(var id:ids) {
            if(id==null || !seen.add(id))continue;
            var drop=me.skywars2.game.players.NewYearDrops.find(profile,id);
            if(drop==null || !me.skywars2.game.players.NewYearDrops.ARTIFACT.equals(drop.kind()))continue;
            for(int slot=0;slot<limit;slot++)if(profile.levelups[slot]==0 && profile.santofactSlots[slot]==null) {
                profile.santofactSlots[slot]=id;profile.lbcLevelupSlot=(slot+1)%limit;break;
            }
        }
    }

    public boolean selected(PlayerStore.Profile profile, Kind kind, int page, int slot) {
        return selectedCount(profile,kind,page,slot)>0;
    }

    public int selectedCount(PlayerStore.Profile profile, Kind kind, int page, int slot) {
        Entry entry = bySlot(kind, page, slot);
        if (entry == null) return 0;
        return switch (kind) {
            case KITS -> profile.lbcKit == entry.id ? 1 : 0;
            case SKILLS -> profile.lbcSkill == entry.id ? 1 : 0;
            case TRINKETS -> (int)java.util.Arrays.stream(profile.trinkets, 0, Math.min(config.lbcTrinketLimit, profile.trinkets.length))
                    .filter(id -> id == entry.id).count();
            case LEVELUPS -> (int)java.util.Arrays.stream(profile.levelups, 0, Math.min(config.lbcLevelupLimit, profile.levelups.length))
                    .filter(id -> id == entry.id).count();
        };
    }

    /** Accepted initial choices, independent of later debug edits and respawn reapplication. */
    public java.util.Map<String, List<Integer>> statisticsChoices(ServerPlayer player) {
        var profile = players.get(player.getUUID());
        var choices = new java.util.LinkedHashMap<String, List<Integer>>();
        var kit = byId(Kind.KITS, profile.lbcKit);
        if (config.lbcKits && kit != null && allowed(player, kit)) choices.put("kit", List.of(kit.id));
        var skill = byId(Kind.SKILLS, profile.lbcSkill);
        if (skillsEnabled() && skill != null && allowed(player, skill)) choices.put("skill", List.of(skill.id));
        var trinkets = new ArrayList<Integer>();
        for (int n = 0; n < Math.min(config.lbcTrinketLimit, profile.trinkets.length); n++) {
            var entry = byId(Kind.TRINKETS, profile.trinkets[n]);
            if (entry != null && allowed(player, entry)) trinkets.add(entry.id);
        }
        choices.put("trinket", List.copyOf(trinkets));
        var levelups = new ArrayList<Integer>();
        if (config.lbcLevelups) for (int n = 0; n < Math.min(config.lbcLevelupLimit, profile.levelups.length); n++) {
            var entry = byId(Kind.LEVELUPS, profile.levelups[n]);
            if (entry != null && allowed(player, entry)) levelups.add(entry.id);
        }
        choices.put("levelup", List.copyOf(levelups));
        if(config.lbcLevelups&&java.util.Arrays.stream(profile.santofactSlots,0,
                Math.clamp(config.lbcLevelupLimit,0,profile.santofactSlots.length)).anyMatch(java.util.Objects::nonNull)) {
            var owned=me.skywars2.game.players.NewYearDrops.read(profile).stream()
                    .filter(drop->me.skywars2.game.players.NewYearDrops.ARTIFACT.equals(drop.kind()))
                    .map(me.skywars2.game.players.NewYearDrops.Drop::id).collect(java.util.stream.Collectors.toSet());
            for(int n=0;n<Math.min(config.lbcLevelupLimit,profile.santofactSlots.length);n++) {
                String id=profile.santofactSlots[n];
                if(id!=null&&owned.contains(id))choices.put(LbcPerkStatistics.santofactCategory(id),List.of(1));
            }
        }
        if (config.lbcChallenges && profile.lbcChallengeKit == 1 && challengeRewardAvailable(player))
            choices.put("x_kit", List.of(1));
        if (profile.lbcChallenge == 1) choices.put("challenge", List.of(1));
        if (config.vanillaKits && profile.kit > 0 && profile.kit <= VanillaKitSelections.MAX && profile.kit != 19
                && OriginalGuiDesign.unlocked(player, "swrg", 3000, profile.kit - 1, profile, config))
            choices.put("swrg_kit", List.of(profile.kit));
        if (config.vanillaSkills && profile.skill > 0 && profile.skill <= 14
                && OriginalGuiDesign.unlocked(player, "swrg", 4000, profile.skill - 1, profile, config))
            choices.put("swrg_skill", List.of(profile.skill));
        return java.util.Map.copyOf(choices);
    }

    /** Called only at start/respawn. Registry tables preserve source names, models and components. */
    public void apply(ServerPlayer player) {
        apply(player, true, true, true);
    }

    public void apply(ServerPlayer player, boolean grantTrinkets) {
        apply(player, grantTrinkets, true, false);
    }

    /** Debug selection updates native bonuses immediately without reissuing an unrelated kit. */
    public void refreshDebugSelection(ServerPlayer player, Kind kind) {
        if (game.balanceLegacy() || !game.debugPerks(player)) return;
        var profile = players.get(player.getUUID());
        if (kind == Kind.KITS || kind == Kind.TRINKETS) {
            var entry = byId(kind, kind == Kind.KITS ? profile.lbcKit : profile.lbcTrinket);
            if (entry != null && allowed(player, entry)) grant(player, entry);
        } else apply(player, false, false, false);
    }

    /** New native life reattaches the same match upgrades; choices and startup challenges do not reroll. */
    public void applyBedwarsRespawn(ServerPlayer player) {
        if (resolvedLevelups.rebuilding() || MatchPlayerCheckpoint.restoring(player)) return;
        clear(player);
        var profile=players.get(player.getUUID());
        if(config.lbcKits){var kit=byId(Kind.KITS,profile.lbcKit);if(kit!=null&&allowed(player,kit))grant(player,kit);}
        for(int n=0;n<Math.min(config.lbcTrinketLimit,profile.trinkets.length);n++){
            var trinket=byId(Kind.TRINKETS,profile.trinkets[n]);if(trinket!=null&&allowed(player,trinket))grant(player,trinket);
        }
        applyLevelups(player, profile);
        var skill=byId(Kind.SKILLS,profile.lbcSkill);
        if(skillsEnabled()&&skill!=null&&skill.table!=null&&allowed(player,skill))grant(player,skill);
        if(skillsEnabled()&&skill!=null&&skill.id==5&&allowed(player,skill)){
            for(int amplifier=0;amplifier<4;amplifier++)player.addEffect(ItemEffectLevels.create(MobEffects.RESISTANCE,(50-amplifier*10)*20,amplifier));
            resistanceOwners.put(player.getUUID(),player);
        }
        game.items().govnomancer().effectsChanged(player);LbcParasite.beforeEffects(player);game.items().containedSkills().beforeEffects(player);
        inventoryChanged(player);reconcileReactiveSkills(player);player.setHealth(player.getMaxHealth());
    }

    private void apply(ServerPlayer player, boolean grantTrinkets, boolean grantKits, boolean matchStart) {
        if (game.balanceLegacy() || resolvedLevelups.rebuilding() || MatchPlayerCheckpoint.restoring(player)) return;
        // При старте и возрождении сначала снимаются старые бонусы, затем выдаются комплект и выбранные улучшения.
        clear(player);
        var profile = players.get(player.getUUID());
        // Награды испытаний включаются отдельно от наборов и повторяются на новой жизни, как в source.
        if (grantKits && config.lbcChallenges && profile.lbcChallengeKit == 1 && challengeRewardAvailable(player))
            grantTable(player, "lbc:ported/academy_token");
        if (grantKits && config.lbcKits) {
            Entry kit = byId(Kind.KITS, profile.lbcKit);
            if (kit != null && allowed(player, kit)) {
                grant(player, kit);
                if(matchStart&&kit.id==22)game.items().startRocketKit(player);
            }
        }
        if (grantTrinkets) for (int index = 0; index < Math.min(config.lbcTrinketLimit, profile.trinkets.length); index++) {
            Entry trinket = byId(Kind.TRINKETS, profile.trinkets[index]);
            if (trinket != null && allowed(player, trinket)) grant(player, trinket);
        }
        applyLevelups(player, profile);
        Entry skill = byId(Kind.SKILLS, profile.lbcSkill);
        // Item-bearing ordinary skills grant only on a new life, never bonus reapplication.
        if(grantKits&&skillsEnabled()&&skill!=null&&skill.table!=null&&allowed(player,skill))grant(player,skill);
        if (skillsEnabled() && skill != null && skill.id == 5 && allowed(player, skill)) {
            // Native hidden-effect chain reproduces I -> II -> III -> IV application order.
            for (int amplifier = 0; amplifier < 4; amplifier++) {
                player.addEffect(ItemEffectLevels.create(MobEffects.RESISTANCE, (50 - amplifier * 10) * 20, amplifier));
            }
            resistanceOwners.put(player.getUUID(), player);
        }
        game.items().govnomancer().effectsChanged(player);
        LbcParasite.beforeEffects(player);
        game.items().containedSkills().beforeEffects(player);
        inventoryChanged(player);reconcileReactiveSkills(player);
        player.setHealth(player.getMaxHealth());
    }

    /** Reattach owned effects to the current body without repeating match choices. */
    private void applyLevelups(ServerPlayer player, PlayerStore.Profile profile) {
        long effective = resolvedLevelups.resolve(player, profile.levelups, config.lbcLevelupLimit,
                config.lbcLevelups, id -> {
                    var entry = byId(Kind.LEVELUPS, id);
                    return entry != null && allowed(player, entry);
                });
        for (int id = 1; id <= 44; id++) {
            if (!LbcResolvedLevelups.contains(effective, id)) continue;
            Entry levelup = byId(Kind.LEVELUPS, id);
            // Every real random outcome shares the native catalog owner without its selection gate.
            if (levelup == null) throw new IllegalStateException("Missing native levelup outcome " + id);
            for (Modifier modifier : levelup.modifiers) {
                var attribute = player.getAttribute(modifier.attribute);
                if (attribute == null) continue;
                // Same source modifier ID means duplicates do not multiply the bonus.
                attribute.removeModifier(modifier.value.id());
                attribute.addTransientModifier(modifier.value);
            }
        }
        resolvedLevelups.applyRandomStats(player);
        LbcManaLevelups.apply(game, player, LbcResolvedLevelups.ids(effective));
        me.skywars2.game.skills.levelups.SantofactEffects.apply(game,player,profile,
                config.lbcLevelupLimit,config.lbcLevelups,LbcResolvedLevelups.contains(effective,32));
        game.items().projectileLevelups().reconcile(player);
    }

    private void grant(ServerPlayer player, Entry entry) {
        grantTable(player, entry.table);
    }

    /** Общая нативная выдача таблицы: используется наборами и проверками отдельных перенесённых предметов. */
    public void grantTable(ServerPlayer player, String tableId) {
        boolean trinket=CATALOG.get(Kind.TRINKETS).stream().anyMatch(entry->entry.table.equals(tableId));
        for (var stack : rollTable(player.level(), player.position(), player, tableId)) {
            if(trinket)insertTrinket(player,stack);
            player.getInventory().placeItemBackInInventory(stack, net.minecraft.util.Prediction.SERVER_ONLY);
        }
    }
    /** Legacy inventory.4 is native slot13; subsequent trinkets fill to its right. */
    private static void insertTrinket(ServerPlayer player,net.minecraft.world.item.ItemStack stack){
        var inventory=player.getInventory();
        int maximum=Math.min(stack.getMaxStackSize(),inventory.getMaxStackSize());
        for(int index=0;index<36&&!stack.isEmpty();index++){
            int slot=trinketSlot(index);
            var existing=inventory.getItem(slot);
            if(!existing.isEmpty()&&net.minecraft.world.item.ItemStack.isSameItemSameComponents(existing,stack)){
                int count=Math.min(stack.getCount(),maximum-existing.getCount());
                if(count>0){var updated=existing.copyWithCount(existing.getCount()+count);inventory.setItem(slot,updated);stack.shrink(count);}
            }
        }
        for(int index=0;index<36&&!stack.isEmpty();index++){
            int slot=trinketSlot(index);
            if(inventory.getItem(slot).isEmpty())inventory.setItem(slot,stack.split(Math.min(maximum,stack.getCount())));
        }
        inventory.setChanged();
    }

    private static int trinketSlot(int index){return index<23?13+index:index<27?9+index-23:index-27;}

    /** Перенесённые loot conditions, включая /loot, читают прежний score; настройкой владеет config. */
    public void syncRanked() {
        syncSourceFlag("ranked",config.ranked);
        syncSourceFlag("halloween",config.eventHalloween);
        syncSourceFlag("new_year",config.eventNewYear);
        syncSourceFlag("november",config.eventNovember);
        syncSourceFlag("tournament",config.eventTournament);
    }
    /** Imported native loot providers read these holders; config remains the persistent authority. */
    private void syncSourceFlag(String name,boolean enabled){
        var score=game.items().mana().score(net.minecraft.world.scores.ScoreHolder.forNameOnly(name),"lbc.event");
        int wanted=enabled?1:0;if(score.get()!=wanted)score.set(wanted);
    }

    public List<net.minecraft.world.item.ItemStack> rollTable(net.minecraft.server.level.ServerLevel level,
            net.minecraft.world.phys.Vec3 origin, net.minecraft.world.entity.Entity source, String tableId) {
        syncRanked();
        var table = game.server().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, Identifier.parse(tableId)));
        var params = new LootParams.Builder(level).withOptionalParameter(LootContextParams.THIS_ENTITY, source)
                .withParameter(LootContextParams.ORIGIN, origin).create(LootContextParamSets.COMMAND);
        return table.getRandomItems(params);
    }

    /** Gameplay consumers use active resolved effects; selection/menu/persistence retain raw IDs. */
    public boolean hasLevelup(ServerPlayer player, int id) {
        return config.lbcLevelups && !game.balanceLegacy() && resolvedLevelups.has(player, id);
    }
    public long effectiveLevelupMask(ServerPlayer player) {
        return config.lbcLevelups && !game.balanceLegacy() ? resolvedLevelups.mask(player) : 0;
    }
    public LbcResolvedLevelups resolvedLevelups() { return resolvedLevelups; }
    public void resetLevelupMatch() { resolvedLevelups.resetMatch(); }

    /** Remove only this catalog's modifiers, including old persistent copies after a restart. */
    public void clear(ServerPlayer player) {
        if (resolvedLevelups.rebuilding() || MatchPlayerCheckpoint.restoring(player)) return;
        game.items().projectileLevelups().clear(player.getUUID());
        resolvedLevelups.deactivate(player);
        LbcManaLevelups.clear(game,player);
        me.skywars2.game.skills.levelups.SantofactEffects.clear(player);
        pendingInventorySkills.remove(player.getUUID());
        LbcRandomStatLevelup.clear(player);
        if (resistanceOwners.remove(player.getUUID(), player)) player.removeEffect(MobEffects.RESISTANCE);
        for (Entry entry : CATALOG.get(Kind.LEVELUPS)) for (Modifier modifier : entry.modifiers) {
            var attribute = player.getAttribute(modifier.attribute);
            if (attribute != null) attribute.removeModifier(modifier.value.id());
        }
        if (player.getHealth() > player.getMaxHealth()) player.setHealth(player.getMaxHealth());
    }

    /** Outgoing UI policy; only published snapshots are read, including from network threads. */
    public boolean shouldFilterKnowledgePacket(ServerPlayer player, net.minecraft.network.protocol.Packet<?> packet) {
        if (!hidesKnowledge(player)) return false;
        // Player chat also carries signature/acknowledgement state and must reach the client intact.
        if (packet instanceof net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket chat) {
            return !isKnowledgeChatSender(chat.chatType().name());
        }
        return packet instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket
                || packet instanceof net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket
                || packet instanceof net.minecraft.network.protocol.game.ClientboundSetObjectivePacket
                || packet instanceof net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket
                || packet instanceof net.minecraft.network.protocol.game.ClientboundSetScorePacket
                || packet instanceof net.minecraft.network.protocol.game.ClientboundResetScorePacket;
    }
}
