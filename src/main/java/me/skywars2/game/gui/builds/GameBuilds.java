package me.skywars2.game.gui.builds;

import com.google.gson.Gson;

import me.skywars2.game.GameController;
import me.skywars2.game.core.config.GameConfig;
import me.skywars2.game.gui.LbcCosmetics;
import me.skywars2.game.gui.OriginalGuiDesign;
import me.skywars2.game.players.PlayerStore;
import me.skywars2.game.players.PlayerStore.Profile;
import me.skywars2.game.players.NewYearDrops;
import me.skywars2.game.gui.SantofactIcons;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.ItemLore;

import java.io.IOException;
import java.util.*;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dialog.*;
import net.minecraft.server.dialog.action.CustomAll;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.dialog.body.DialogBody;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.server.dialog.input.TextInput;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import me.skywars2.game.gui.loadouts.LbcLoadouts;

/** The original 24 personal build slots, using native client dialogs and the canonical player store. */
public final class GameBuilds {
    static final int SLOTS = 24;
    private static final Gson JSON = new Gson();
    private final GameController game;
    private final PlayerStore players;
    // Weak player-body keys retire disconnected/replaced bodies without a polling task.
    private final Map<ServerPlayer, Session> sessions = new WeakHashMap<>();
    private record Session(String token, int saveSlot, String epoch) {}
    public record Build(String name, int kit, int skill, int lbcKit, int lbcSkill,
                 int challenge, int challengeKit, int[] levelups, int[] trinkets,
                 int sound, int cage, int suffix, int winEffect, int killEffect, String[] santofacts,int nameFrame) {
        public Build(String name,int kit,int skill,int lbcKit,int lbcSkill,int challenge,int challengeKit,
                     int[] levelups,int[] trinkets,int sound,int cage,int suffix,int winEffect,int killEffect,String[] santofacts) {
            this(name,kit,skill,lbcKit,lbcSkill,challenge,challengeKit,levelups,trinkets,sound,cage,suffix,winEffect,killEffect,santofacts,0);
        }
        public Build(String name,int kit,int skill,int lbcKit,int lbcSkill,int challenge,int challengeKit,
                     int[] levelups,int[] trinkets,int sound,int cage,int suffix,int winEffect,int killEffect) {
            this(name,kit,skill,lbcKit,lbcSkill,challenge,challengeKit,levelups,trinkets,sound,cage,suffix,winEffect,killEffect,null);
        }
    }

    public GameBuilds(GameController game, PlayerStore players) { this.game = game; this.players = players; }

    private boolean allowed(ServerPlayer player) {
        return game.server().getPlayerList().getPlayer(player.getUUID()) == player
                && game.canUseMenus(player) && !game.items().actionsBlocked(player);
    }

    public static Build[] read(PlayerStore.Profile profile) {
        if (profile.savedBuilds == null || profile.savedBuilds.isBlank()) return new Build[SLOTS];
        var records = JSON.fromJson(profile.savedBuilds, Build[].class);
        return records == null ? new Build[SLOTS] : Arrays.copyOf(records, SLOTS);
    }

    /** A damaged loadout must never turn protected items into eligible bulk deposits. */
    public static Set<String> savedSantofacts(Profile profile) {
        if (profile.savedBuilds == null || profile.savedBuilds.isBlank()) return Set.of();
        var saved = new HashSet<String>();
        for (var build : com.google.gson.JsonParser.parseString(profile.savedBuilds).getAsJsonArray()) {
            if (build.isJsonNull()) continue;
            var slots = build.getAsJsonObject().get("santofacts");
            if (slots == null || slots.isJsonNull()) continue;
            for (var slot : slots.getAsJsonArray()) {
                if (slot.isJsonNull()) continue;
                String id = slot.getAsString();
                if (!slot.getAsJsonPrimitive().isString() || !UUID.fromString(id).toString().equals(id))
                    throw new IllegalStateException("Invalid saved Santofact identity");
                saved.add(id);
            }
        }
        return Set.copyOf(saved);
    }

    public static void removeSantofact(PlayerStore.Profile profile,String id) {
        removeSeasonalSelections(profile,Set.of(id),Map.of());
    }
    /** Losing the last counted cage copy also retires its saved selections. */
    public static void removeCage(PlayerStore.Profile profile,int id) {
        removeSeasonalSelection(profile,"cage",id);
    }
    /** This cleanup participates in the same inventory-debit transaction. */
    public static void removeSeasonalSelection(PlayerStore.Profile profile,String field,int id) {
        removeSeasonalSelections(profile,Set.of(),Map.of(field,Set.of(id)));
    }

    /** One edit of the original JSON for the entire debit, including any unknown build fields. */
    public static void removeSeasonalSelections(Profile profile,Set<String> spent,Map<String,Set<Integer>> retired) {
        if(!Set.of("cage","killEffect","winEffect","nameFrame","sound","suffix").containsAll(retired.keySet()))
            throw new IllegalArgumentException("Unknown selection");
        if(profile.savedBuilds==null||profile.savedBuilds.isBlank())return;
        var builds=com.google.gson.JsonParser.parseString(profile.savedBuilds).getAsJsonArray();boolean changed=false;
        for(var value:builds)if(!value.isJsonNull()) {
            var build=value.getAsJsonObject();
            var slots=build.get("santofacts");
            if(!spent.isEmpty()&&slots!=null&&!slots.isJsonNull()) {
                var ids=slots.getAsJsonArray();
                for(int i=0;i<ids.size();i++)if(!ids.get(i).isJsonNull()&&spent.contains(ids.get(i).getAsString())) {
                    ids.set(i,com.google.gson.JsonNull.INSTANCE);changed=true;
                }
            }
            for(var selection:retired.entrySet()) {
                var field=selection.getKey();
                if(build.has(field)&&selection.getValue().contains(build.get(field).getAsInt())) {
                    build.addProperty(field,0);changed=true;
                }
            }
        }
        if(changed)profile.savedBuilds=JSON.toJson(builds);
    }

    private Session session(ServerPlayer player, int saveSlot) {
        var session = new Session(UUID.randomUUID().toString(), saveSlot, game.items().epoch());
        sessions.put(player, session); return session;
    }

    private static Identifier action(Session session, String verb, int slot) {
        return Identifier.parse("skywars2:build/" + session.token + "/" + verb + "/" + slot);
    }

    private static ActionButton button(Component label, Component tooltip, int width, Identifier id) {
        return new ActionButton(new CommonButtonData(label, Optional.ofNullable(tooltip), width),
                Optional.of(new StaticAction(new ClickEvent.Custom(id, Optional.empty()))));
    }

    private static CommonDialogData common(String title, List<DialogBody> body, List<Input> inputs) {
        return new CommonDialogData(Component.translatable(title), Optional.empty(), true, false,
                DialogAction.CLOSE, body, inputs);
    }

    public void open(ServerPlayer player) {
        if (!allowed(player)) return;
        final Build[] records;
        try { records = read(players.get(player.getUUID())); }
        catch (RuntimeException invalid) { failure(player, invalid); return; }
        var session = session(player, -1); var actions = new ArrayList<ActionButton>();
        for (int slot = 0; slot < SLOTS; slot++) {
            var build = records[slot];
            actions.add(button(build == null ? Component.translatable("empty") : Component.literal(build.name),
                    build == null ? null : preview(player, build), 150, action(session, "open", slot)));
            actions.add(button(Component.translatable("delete"), Component.translatable("delete_tooltip"),
                    20, action(session, "delete", slot)));
        }
        player.openDialog(Holder.direct(new MultiActionDialog(common("build_manager", List.of(), List.of()),
                actions, Optional.of(button(Component.translatableWithFallback("close", "Close"), null, 150, action(session, "back", 0))), 6)));
    }

    private void saveDialog(ServerPlayer player, int slot) {
        var session = session(player, slot); var build = capture(player, "");
        var body = new ArrayList<DialogBody>();
        for (var row : rows(player, build)) {
            // Native dialog item rows render the original model, including custom kit icons.
            var icon = eu.pb4.polymer.core.api.item.PolymerItemUtils.getPolymerItemStack(row.item,
                    net.minecraft.world.item.TooltipFlag.NORMAL, player.connection.getPacketContext(), player.registryAccess());
            body.add(new ItemBody(ItemStackTemplate.fromNonEmptyStack(icon, 1),
                    Optional.of(new PlainMessage(row.label(), 280)), false, true, 16, 16));
        }
        var input = new Input("build_name", new TextInput(300, Component.translatable("build_name"), true,
                "", 64, Optional.empty()));
        var save = new ActionButton(new CommonButtonData(Component.translatable("save"), 120),
                Optional.of(new CustomAll(action(session, "save", slot), Optional.empty())));
        player.openDialog(Holder.direct(new MultiActionDialog(common("build_manager_save", body, List.of(input)),
                List.of(save), Optional.of(button(Component.translatableWithFallback("close", "Close"), null, 150, action(session, "main", 0))), 1)));
    }

    /** Handles only an action from the currently issued personal dialog, once. */
    public void click(ServerPlayer player, Identifier id, Optional<Tag> payload) {
        if (!allowed(player)) { sessions.remove(player); return; }
        var session = sessions.get(player); if (session == null) return;
        if (!game.items().currentEpoch(session.epoch)) { sessions.remove(player); return; }
        String prefix = "build/" + session.token + "/";
        if (!id.getNamespace().equals("skywars2") || !id.getPath().startsWith(prefix)) return;
        String[] path = id.getPath().substring(prefix.length()).split("/", -1);
        if (path.length != 2) return;
        final int slot;
        try { slot = Integer.parseInt(path[1]); } catch (NumberFormatException invalid) { return; }
        if (slot < 0 || slot >= SLOTS || !Set.of("open", "save", "delete", "main", "back").contains(path[0])) return;
        if (path[0].equals("save") && session.saveSlot != slot) return;
        if (!path[0].equals("save") && !path[0].equals("main") && session.saveSlot >= 0) return;
        sessions.remove(player);
        try {
            var profile = players.get(player.getUUID()); var records = read(profile);
            switch (path[0]) {
                case "open" -> { if (records[slot] == null) saveDialog(player, slot); else { apply(player, records[slot]); open(player); } }
                case "delete" -> { records[slot] = null; persist(profile, records); open(player); }
                case "save" -> {
                    if (records[slot] != null) { open(player); return; }
                    String name = payload.orElse(null) instanceof CompoundTag tag ? tag.getString("build_name").orElse("").strip() : "";
                    name = name.replaceAll("[\\p{Cntrl}]", "");
                    if (name.isBlank()) name = "build_" + (slot + 1);
                    if (name.length() > 64) name = name.substring(0, 64);
                    records[slot] = capture(player, name); persist(profile, records); open(player);
                }
                case "main" -> open(player);
                case "back" -> game.menus().open(player);
            }
        } catch (IOException | RuntimeException error) { failure(player, error); }
    }

    private void persist(PlayerStore.Profile profile, Build[] records) throws IOException {
        String previous = profile.savedBuilds; profile.savedBuilds = JSON.toJson(records);
        try { players.saveAtomic(); } catch (IOException | RuntimeException error) { profile.savedBuilds = previous; throw error; }
    }

    private Build capture(ServerPlayer player, String name) {
        var p = players.get(player.getUUID());
        return new Build(name, p.kit, p.skill, p.lbcKit, p.lbcSkill, p.lbcChallenge, p.lbcChallengeKit,
                p.levelups.clone(), p.trinkets.clone(), p.killSound, p.cage, p.suffix, p.winEffect, p.killEffect,
                Arrays.stream(p.santofactSlots).map(id->{var drop=NewYearDrops.find(p,id);
                    return drop!=null&&NewYearDrops.ARTIFACT.equals(drop.kind())?id:null;}).toArray(String[]::new),p.nameFrame);
    }

    private static int vanilla(ServerPlayer player, PlayerStore.Profile p, GameConfig config, int page, int id, int max) {
        return id > 0 && id <= max && (page != 3000 || id != 19)
                && OriginalGuiDesign.unlocked(player, "swrg", page, id - 1, p, config) ? id : 0;
    }

    private void apply(ServerPlayer player, Build build) {
        var p = players.get(player.getUUID()); var config = game.config();
        int kit=me.skywars2.game.gui.loadouts.VanillaKitSelections.migratedKit(build.kit,build.lbcSkill);
        p.kit = vanilla(player, p, config, 3000, kit, me.skywars2.game.gui.loadouts.VanillaKitSelections.MAX);
        p.skill = vanilla(player, p, config, 4000, build.skill, 14);
        game.lbc().restoreSelection(player, build.lbcKit,
                me.skywars2.game.gui.loadouts.VanillaKitSelections.migratedSkill(build.lbcSkill),
                build.levelups == null ? new int[0] : build.levelups, build.trinkets == null ? new int[0] : build.trinkets);
        game.lbc().restoreSantofacts(player,build.santofacts);
        p.lbcChallengeKit = build.challengeKit == 1 && game.lbc().challengeRewardAvailable(player) ? 1 : 0;
        p.lbcChallenge = build.challenge == 1 && !game.lbc().challengeRewardAvailable(player)
                && game.lbc().hasUnlock(player, "lbc:true_advancements/legends/academy/root") ? 1 : 0;
        p.lbcChallengeProgress = 0;
        var cosmetics = game.items().cosmetics();
        p.killSound = cosmetic(player, LbcCosmetics.Kind.SOUND, build.sound);
        p.cage = cosmetic(player, LbcCosmetics.Kind.CAGE, build.cage);
        p.suffix = cosmetic(player, LbcCosmetics.Kind.SUFFIX, build.suffix);
        p.winEffect = cosmetic(player, LbcCosmetics.Kind.WIN, build.winEffect);
        p.killEffect = cosmetic(player, LbcCosmetics.Kind.KILL, build.killEffect);
        p.nameFrame = NewYearDrops.ownsFrame(p,build.nameFrame)?build.nameFrame:0;
        players.saveDeferred(); game.lbc().refreshKnowledgeView(player); cosmetics.refreshSuffixes(List.of(player));
        if (game.menus().debugAccess(player) && game.playing()) {
            game.events().giveDebugKit(player); game.events().giveSkill(player);
            game.lbc().refreshDebugSelection(player, LbcLoadouts.Kind.SKILLS);
            game.lbc().refreshDebugSelection(player, LbcLoadouts.Kind.LEVELUPS);
        }
    }

    private int cosmetic(ServerPlayer player, LbcCosmetics.Kind kind, int id) {
        return game.items().cosmetics().unlocked(player, kind, id) ? id : 0;
    }

    private Component preview(ServerPlayer player, Build build) {
        var result = Component.empty();
        for (var row : rows(player, build)) {
            result.append(row.label()).append("\n");
            if(row.artifact)for(var line:row.item.getOrDefault(DataComponents.LORE,ItemLore.EMPTY).lines())
                result.append(line.copy()).append("\n");
        }
        return result;
    }

    private record Row(ItemStack item, int count, boolean trinket,boolean artifact) {
        Component label() {
            var label = Component.empty();
            if (trinket) label.append(Component.literal("x" + count + " ").withColor(0x55ff55));
            return label.append(item.getDisplayName());
        }
    }

    private List<Row> rows(ServerPlayer player, Build build) {
        var rows = new ArrayList<Row>();
        var sound=NewYearDrops.deathSound(build.sound);
        if(sound!=null&&NewYearDrops.count(players.get(player.getUUID()),sound.kind())>0)
            rows.add(new Row(me.skywars2.game.gui.NewYearRewardIcons.entry(sound.kind(),sound.quality(),1),1,false,true));
        if(build.suffix==NewYearDrops.IGOR_ID&&NewYearDrops.count(players.get(player.getUUID()),NewYearDrops.IGOR)>0)
            rows.add(new Row(me.skywars2.game.gui.NewYearRewardIcons.entry(NewYearDrops.IGOR,NewYearDrops.entry(NewYearDrops.IGOR).quality(),1),1,false,true));
        if(build.winEffect==NewYearDrops.GINGERBREAD_ID&&NewYearDrops.count(players.get(player.getUUID()),NewYearDrops.GINGERBREAD)>0)
            rows.add(new Row(me.skywars2.game.gui.NewYearRewardIcons.entry(NewYearDrops.GINGERBREAD,NewYearDrops.entry(NewYearDrops.GINGERBREAD).quality(),1),1,false,true));
        if(NewYearDrops.ownsFrame(players.get(player.getUUID()),build.nameFrame))
            rows.add(new Row(me.skywars2.game.gui.NewYearRewardIcons.entry(NewYearDrops.frameKind(build.nameFrame),NewYearDrops.entry(NewYearDrops.frameKind(build.nameFrame)).quality(),1),1,false,true));
        int kit=me.skywars2.game.gui.loadouts.VanillaKitSelections.migratedKit(build.kit,build.lbcSkill);
        if (kit > 0) add(rows, OriginalGuiDesign.button(player, "swrg", 3000, kit - 1), 1, false);
        if (build.skill > 0) add(rows, OriginalGuiDesign.button(player, "swrg", 4000, build.skill - 1), 1, false);
        if (build.lbcKit > 0) add(rows, game.lbc().preview(player, LbcLoadouts.Kind.KITS, build.lbcKit), 1, false);
        int lbcSkill=me.skywars2.game.gui.loadouts.VanillaKitSelections.migratedSkill(build.lbcSkill);
        if (lbcSkill > 0) add(rows, game.lbc().preview(player, LbcLoadouts.Kind.SKILLS, lbcSkill), 1, false);
        if (build.levelups != null) for (int id : build.levelups) if (id != 0)
            add(rows, game.lbc().preview(player, LbcLoadouts.Kind.LEVELUPS, id), 1, false);
        var seen=new HashSet<String>();
        if(build.santofacts!=null)for(var id:build.santofacts)if(id!=null&&seen.add(id)) {
            var drop=NewYearDrops.find(players.get(player.getUUID()),id);
            if(drop!=null&&NewYearDrops.ARTIFACT.equals(drop.kind()))
                rows.add(new Row(SantofactIcons.artifact(player,drop),1,false,true));
        }
        var counts = new LinkedHashMap<Integer, Integer>();
        if (build.trinkets != null) for (int id : build.trinkets) if (id != 0) counts.merge(id, 1, Integer::sum);
        counts.forEach((id, count) -> add(rows, game.lbc().preview(player, LbcLoadouts.Kind.TRINKETS, id), count, true));
        return rows;
    }

    private static void add(List<Row> rows, ItemStack item, int count, boolean trinket) {
        if (item != null && !item.isEmpty()) rows.add(new Row(item, count, trinket,false));
    }

    private static void failure(ServerPlayer player, Exception error) {
        me.skywars2.SkyWars2.LOGGER.error("Cannot process personal build for {}", player.getUUID(), error);
        player.sendSystemMessage(Component.translatableWithFallback("skywars2.gui.builds.save_failed", "Could not save or load this build.").withColor(0xff5555));
    }
}
