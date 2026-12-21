package me.skywars2.game;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.*;

import me.skywars2.game.commands.SkyWarsFeedbackCommands;
import me.skywars2.game.entities.mobs.summons.LbcSummons;
import me.skywars2.game.genie.*;
import me.skywars2.game.genie.GenieNative;
import me.skywars2.game.genie.script.*;
import me.skywars2.game.gui.loadouts.LbcLoadouts;
import me.skywars2.game.items.wands.LbcSauvojen;
import me.skywars2.validation.mixin.GenieFixtureAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import me.skywars2.game.effects.magic.LbcMana;

/** Native lamp packets and inventory publication. The model observation is injected at the browser boundary. */
final class GenieLampScriptChecks implements AutoCloseable {
    private record Call(boolean second, boolean stack, boolean repair, JsonObject contract, String nativeVariant,
                        CompletableFuture<GenieScriptModel.Observation> response) {}
    private final GameController game;
    private final WoolBucketChecks.Fixture base;
    private final GenieService service;
    private final GenieScriptModel model, previous;
    private final GenieFixtureAccess.Service access;
    private final BlockingQueue<Call> requests = new LinkedBlockingQueue<>();
    private ServerPlayer secondPlayer;
    private Call firstWish, secondWish;
    private ItemEntity returnedLamp;
    private int phase, when, sequence = 900;

    GenieLampScriptChecks(GameController game, WoolBucketChecks.Fixture base) {
        this.game = game;
        this.base = base;
        service = game.items().genie();
        access = (GenieFixtureAccess.Service) (Object) service;
        previous = access.validation$scriptModel();
        model = new GenieScriptModel(new GenieScriptModel.Transport() {
            @Override public boolean independentConversations() { return true; }
            @Override public GenieScriptModel.Observation run(String prompt, String knowledge, String contract, byte[] verifier)
                    throws Exception {
            require(prompt.contains("LuckyWars script lamp witness"), "real player input reaches the scripted wish prompt");
            require(prompt.contains("item.loot_table")&&prompt.contains("item.count=64")&&prompt.contains("never substitute a renamed vanilla item"),
                    "model receives canonical gift source and actual stack-count instructions");
            require(!game.server().isSameThread(), "model runs away from the tick thread");
            require(new String(verifier, StandardCharsets.UTF_8).contains(GenieScriptReply.VERIFIER_VERSION), "actual versioned checker is packaged");
            // Game reference data includes every loaded table and locale. It is not a VM program.
            JsonObject facts = com.google.gson.JsonParser.parseString(knowledge).getAsJsonObject();
            GenieRemoteChatTransportChecks.verify(knowledge, contract, verifier);
            String exchange = System.getProperty("skywars2.check.genie.exchange");
            if (exchange != null) {
                var output = java.nio.file.Path.of(exchange);
                java.nio.file.Files.createDirectories(output);
                java.nio.file.Files.writeString(output.resolve("knowledge.json"), knowledge);
                java.nio.file.Files.writeString(output.resolve("contract.json"), contract);
                java.nio.file.Files.writeString(output.resolve("prompt.txt"), prompt);
                java.nio.file.Files.write(output.resolve("verify_genie_program.py"), verifier);
            }
            var nativeAbilities = facts.getAsJsonArray("native_abilities");
            require(nativeAbilities.size() > 100 && prompt.contains("item.native_abilities"),
                    "the provider sees the shared live native property catalog and how to attach a variant");
            String nativeVariant = nativeAbilities.asList().stream().map(JsonElement::getAsJsonObject)
                    .filter(row -> row.get("id").getAsString().equals("native/component/unbreakable"))
                    .findFirst().orElseThrow().getAsJsonArray("variants").get(0).getAsJsonObject().get("variant").getAsString();
            var player = facts.getAsJsonObject("requesting_player");
            var mana = player.getAsJsonObject("mana");
            require(mana.get("current").getAsInt() == (prompt.contains("second player") ? -222 : 1337)
                            && mana.has("maximum") && mana.has("base_regen_per_tick")
                            && mana.has("effective_regen_per_tick") && mana.has("wand_overdraft"),
                    "the asynchronous provider receives only the requesting player's mana snapshot");
            require(player.getAsJsonArray("mutable_player_counter_ids").contains(new JsonPrimitive("swordcharged2"))
                            && player.getAsJsonArray("player_counter_ids").contains(new JsonPrimitive("manaregen_visual"))
                            && !player.getAsJsonArray("mutable_player_counter_ids").contains(new JsonPrimitive("manaregen_visual"))
                            && contract.contains("\"lbc.change_counter\"") && contract.contains("\"entity.change_attribute\""),
                    "provider contract and live catalog advertise executable resource and attribute mutations");
            require(facts.getAsJsonArray("logical_luckywars_items").size() > 1000 && !facts.has("constructor_schema"),
                "the new request carries the actual index without the old rule budget");
            require(facts.getAsJsonArray("script_grimoires").contains(new com.google.gson.JsonPrimitive("skywars2:tesla_instant_grimoire"))
                && facts.getAsJsonArray("script_launchable_entity_types").contains(new com.google.gson.JsonPrimitive("minecraft:creeper")),
                "the model receives the executable definitions of real factory types and spells");
            require(facts.getAsJsonArray("script_targeted_casts").asList().stream().anyMatch(value ->
                    value.getAsJsonObject().get("id").getAsString().equals(GenieNative.ORESHNIK.toString()))
                    && prompt.contains("lbc.cast_at") && contract.contains("\"lbc.cast_at\""),
                "the model receives the native Oreshnik binding in the prompt, index and executable contract");
            var tables = facts.getAsJsonObject("loot_tables");
            var registry = game.server().reloadableRegistries().lookup().lookupOrThrow(net.minecraft.core.registries.Registries.LOOT_TABLE);
            var ids = registry.listElementIds().map(key -> key.identifier().toString()).collect(java.util.stream.Collectors.toSet());
            require(tables.keySet().equals(ids), "the model sees all loaded loot table IDs");
            require(tables.asMap().values().stream().noneMatch(table -> table.getAsJsonObject().has("contents_unavailable")),
                "all loaded loot tables were decoded for the model");
            for (var expected : Map.of(
                    "lbc:items/aimbob_boots", "minecraft:iron_boots",
                    "lbc:items/add_mana_potion", "skywars2:mana_potion",
                    "lbc:items/tmt", "factory/tmt").entrySet()) {
                var entry = tables.getAsJsonObject(expected.getKey()).getAsJsonArray("items").get(0).getAsJsonObject();
                require(entry.get("type").getAsString().equals("skywars2:uniform_item")
                        && entry.get("domain").getAsString().equals("custom") && entry.has("slot"),
                        "loaded uniform wrapper exposes its exact logical slot: " + expected.getKey());
                var slot = entry.get("slot");
                require(facts.getAsJsonArray("logical_luckywars_items").asList().stream()
                        .map(JsonElement::getAsJsonArray).anyMatch(row -> row.size() == 3 && row.get(2).equals(slot)
                                && row.get(0).getAsString().equals(expected.getKey())
                                && row.get(1).getAsString().equals(expected.getValue())),
                        "the slot resolves to its canonical table and carrier or factory: " + expected.getKey());
                if (expected.getValue().equals("factory/tmt"))
                    require(slot.getAsString().equals("factory/tmt"), "TMT remains a factory selection");
            }
            var loadouts = facts.getAsJsonObject("loadouts");
            for (var kind : LbcLoadouts.Kind.values()) {
                var rows = loadouts.getAsJsonArray(kind.name().toLowerCase(java.util.Locale.ROOT));
                var live = LbcLoadouts.catalog(kind);
                require(rows.size() == live.size(), "every selection has a description in " + kind);
                for (int i = 0; i < rows.size(); i++) {
                    var row = rows.get(i).getAsJsonObject();
                    var entry = live.get(i);
                    require(row.get("id").getAsInt() == entry.id()
                            && tables.has(row.get("menu_table").getAsString())
                            && !row.getAsJsonArray("name_keys").isEmpty() && !row.getAsJsonArray("lore_keys").isEmpty()
                            && (!row.has("grant_table") || tables.has(row.get("grant_table").getAsString())),
                            "index connects native selection, descriptions and loaded tables for " + kind + "/" + entry.id());
                }
            }
            var rerollMachine = loadouts.getAsJsonArray("kits").asList().stream().map(JsonElement::getAsJsonObject)
                    .filter(row -> row.get("id").getAsInt() == 25).findFirst().orElseThrow();
            require(rerollMachine.get("menu_table").getAsString().equals("lbc:gui/page/9000/24")
                    && rerollMachine.get("grant_table").getAsString().equals("lbc:kit/reroll_machine"),
                    "actual menu alias is resolved separately from the kit grant");
            require(facts.getAsJsonArray("script_targeted_casts").size() == GenieNative.TargetedCast.values().length
                    && facts.getAsJsonArray("script_directed_casts").contains(new com.google.gson.JsonPrimitive("skywars2:terra_razor")),
                    "the prompt exposes all additional native script bindings");
            var statuses = facts.getAsJsonObject("script_custom_statuses");
            require(statuses.keySet().equals(SkyWarsFeedbackCommands.effectIds()) && prompt.contains("lbc.apply_status"),
                    "model receives exactly the live native custom-status catalog and its callable operation");
            SkyWarsFeedbackCommands.effects().forEach((id, status) -> {
                var row = statuses.getAsJsonObject(id);
                require(row.get("ticks_per_unit").getAsInt() == status.ticksPerUnit()
                                && row.get("harmful").getAsBoolean() == status.harmful()
                                && row.get("arena_only").getAsBoolean() == status.arenaOnly(),
                        "model uses the native cadence, role and immunity category for " + id);
            });
            require(facts.getAsJsonArray("script_targeted_casts").asList().stream()
                    .map(JsonElement::getAsJsonObject).map(row -> row.get("id").getAsString())
                    .collect(java.util.stream.Collectors.toSet())
                    .containsAll(Set.of("skywars2:gohei_spellcard", "skywars2:gohei_spellcard_full", "skywars2:hakurei_bomb"))
                    && facts.getAsJsonArray("script_directed_casts").contains(new com.google.gson.JsonPrimitive("skywars2:danmaku_homing_card")),
                    "the prompt advertises native Fantasy Seal variants and Danmaku projectiles");
            require(facts.getAsJsonArray("script_targeted_casts").asList().stream()
                    .map(JsonElement::getAsJsonObject).map(row -> row.get("id").getAsString())
                    .collect(java.util.stream.Collectors.toSet())
                    .containsAll(Set.of("skywars2:exoperso", "skywars2:academy_exoperso"))
                    && prompt.contains("skywars2:academy_exoperso (180 ticks)"),
                    "the prompt and callable index both expose the original Exoperso rituals");
            require(facts.getAsJsonArray("script_targeted_casts").asList().stream()
                    .map(JsonElement::getAsJsonObject)
                    .filter(row -> row.get("id").getAsString().contains("ice_wand_"))
                    .filter(row -> row.getAsJsonArray("names").get(1).getAsString().startsWith("Вечная Мерзлота"))
                    .count()==2 && prompt.contains("Нешак Хераль Шель Халитаа Хааруа"),
                    "the actual provider input preserves original Russian staff names");
            var payloads = facts.getAsJsonObject("script_sauvojen_payloads");
            var directed = facts.getAsJsonArray("script_directed_casts");
            for (String id : List.of("danmaku_volley", "danmaku_offhand_volley",
                    "academy_danmaku_volley", "academy_danmaku_offhand_volley")) {
                String spell = "skywars2:" + id;
                require(directed.contains(new com.google.gson.JsonPrimitive(spell)) && prompt.contains(spell),
                        "the actual model receives the complete native Gohei pattern: " + spell);
            }
            require(directed.contains(new com.google.gson.JsonPrimitive("skywars2:polymorph_ray"))
                    && directed.contains(new com.google.gson.JsonPrimitive("skywars2:academy_polymorph_ray"))
                    && facts.getAsJsonArray("script_targeted_casts").asList().stream().anyMatch(value ->
                        value.getAsJsonObject().get("id").getAsString().equals("skywars2:succubus_black_hole"))
                    && prompt.contains("60 seconds"),
                    "the model receives the real Polymorph and Succubus bindings");
            require(directed.contains(new com.google.gson.JsonPrimitive("skywars2:unstable_prism_charge"))
                    && directed.contains(new com.google.gson.JsonPrimitive("skywars2:academy_prism_ray"))
                    && prompt.contains("stabilizes on contact with glass"), "both native Prism casts are discoverable");
            require(facts.getAsJsonArray("script_targeted_casts").asList().stream()
                    .map(JsonElement::getAsJsonObject).map(row -> row.get("id").getAsString())
                    .collect(java.util.stream.Collectors.toSet()).containsAll(Set.of("skywars2:psycho_area",
                            "skywars2:psycho_sound", "skywars2:psycho_screamer", "skywars2:psycho_look_back", "skywars2:psycho_scare"))
                    && prompt.contains("native unarmed ghost"), "the model knows all five callable Psycho Wand area effects");
            for (String id : List.of("falling_stars", "academy_falling_stars", "falling_stars_big", "falling_stars_fire_rain",
                    "wall", "academy_wall", "wall_horizontal", "wall_dismantle", "wall_stairs",
                    "advanced_ender", "academy_advanced_ender", "advanced_ender_top", "advanced_ender_clip",
                    "snow_wand", "academy_snow_wand", "ice_wand", "academy_ice_wand",
                    "fartus_wand", "fartus_banana_volley", "fartus_label_volley", "academy_fartus_wand",
                    "ruby_wand", "academy_ruby_wand", "ruby_compression", "ruby_cutting_ray",
                    "stone_wand", "academy_stone_wand", "stone_shield", "stone_bridge", "stone_spikes")) {
                String spell = "skywars2:" + id;
                require(directed.contains(new com.google.gson.JsonPrimitive(spell)) && prompt.contains(spell),
                        "actual model request describes the native directed spell " + spell);
            }
            require(prompt.contains("Сваргия Маника") && prompt.contains("Анантакала"),
                    "provider receives the in-game Russian names of both terrain staffs");
            for (var pattern : List.of("wand", "caustic", "gatling", "rifle")) {
                String id="skywars2:awakened_acid_"+pattern;
                require(prompt.contains(id) && prompt.contains("_ignited")
                                && directed.contains(new JsonPrimitive(id)) && directed.contains(new JsonPrimitive(id+"_ignited")),
                        "the model receives the original acid pattern and its burning variant " + id);
            }
            for (var ice : List.of(GenieNative.TargetedCast.ICE_WAND_DETONATE, GenieNative.TargetedCast.ACADEMY_ICE_WAND_SHATTER)) {
                require(facts.getAsJsonArray("script_targeted_casts").asList().stream().anyMatch(value ->
                                value.getAsJsonObject().get("id").getAsString().equals(ice.id.toString()))
                                && prompt.contains(ice.id.toString()), "Permafrost targeted id is documented and callable " + ice.id);
            }
            var targeted = facts.getAsJsonArray("script_targeted_casts").asList().stream()
                    .map(JsonElement::getAsJsonObject).toList();
            for (int level = 1; level <= 5; level++) {
                String id = level == 1 ? "skywars2:void_arcanum" : "skywars2:void_arcanum_level_" + level;
                String name = "Око вечной тьмы, уровень " + level;
                require(prompt.contains(id) && targeted.stream().anyMatch(row -> row.get("id").getAsString().equals(id)
                                && row.getAsJsonArray("names").get(1).getAsString().equals(name)),
                        "the actual provider knows the exact native Void Arcanum tier " + id);
            }
            var fireblazeNames = java.util.Map.of(
                    "fireblaze_wand", "Акфер Уасан Сахриатан Била'умен Фи Лалами",
                    "academy_fireblaze_world", "Акфер Уасан Сахриатан: Бесконечная дальность",
                    "academy_fireblaze_mega", "Акфер Уасан Сахриатан: Мощные взрывы",
                    "academy_fireblaze_pillars", "Акфер Уасан Сахриатан: Лавовые колонны",
                    "academy_fireblaze_kiuas", "Акфер Уасан Сахриатан: Всемирный Холокост");
            fireblazeNames.forEach((id, name) -> {
                String spell = "skywars2:" + id;
                require(prompt.contains(spell) && targeted.stream().anyMatch(row -> row.get("id").getAsString().equals(spell)
                                && row.getAsJsonArray("names").get(1).getAsString().equals(name)),
                        "the actual provider receives the Fireblaze mode with its intact Russian name " + spell);
            });
            require(prompt.contains(fireblazeNames.get("fireblaze_wand")), "Fireblaze prompt name is intact");
            for (String spell : List.of("skywars2:music_staff", "skywars2:academy_music_staff")) {
                require(directed.contains(new JsonPrimitive(spell)) && prompt.contains(spell) && prompt.contains("Посох 52"),
                        "the actual provider can name and call a native Staff 52 shot " + spell);
            }
            int payloadCount = 0;
            require(payloads.size() == 9, "all native Sauvojen families appear in the request");
            for (var branch : LbcSauvojen.Kind.values()) {
                var rows = payloads.getAsJsonArray(branch.name().toLowerCase(java.util.Locale.ROOT));
                require(rows.size() == branch.modes() + 1 && rows.asList().stream().allMatch(directed::contains),
                        "each native payload in " + branch + " has a callable script identifier");
                payloadCount += rows.size();
            }
            require(payloadCount == 89 && contract.contains("\"lbc.cast\""),
                    "model receives all 9 base and 80 Academy mode identifiers and their host operation");
            var summons = facts.getAsJsonObject("script_summons");
            require(summons.size() == 22 && contract.contains("\"lbc.summon\"") && prompt.contains("UUIDs for all live entities")
                    && summons.getAsJsonObject("skywars2:david_dolphin").get("family").getAsString().equals("dolphin")
                    && summons.getAsJsonObject("skywars2:sad_ghost").get("family").getAsString().equals("sad_ghost")
                    && prompt.contains("It can attack its summoner."),
                    "model receives the native formations and the applicable script operation");
            for (var entry : LbcSummons.scriptSummons()) {
                var row = summons.getAsJsonObject(entry.id().toString());
                require(row.get("roots").getAsInt() == entry.roots()
                        && row.get("source_item").getAsString().equals(entry.sourceItem().toString())
                        && facts.getAsJsonObject("item_names").has(entry.sourceItem().toString()),
                        "summon descriptor uses actual content and name reference for " + entry.id());
            }
            String boots = tables.get("lbc:ported/moisei_boots").toString();
            require(boots.contains("skywars2:moisei_boots") && boots.contains("\"translate\":\"moisei_boots\""),
                "a named loot entry includes its carrier and original translation key");
            var names = facts.getAsJsonObject("item_names");
            require(names.size() == net.minecraft.core.registries.BuiltInRegistries.ITEM.keySet().size()
                && names.get("minecraft:diamond_sword").getAsJsonObject().get("translate").getAsString().equals("item.minecraft.diamond_sword"),
                "the model sees display names for all registered items, including vanilla");
            var locales = facts.getAsJsonObject("item_name_translations");
            require(locales.getAsJsonObject("en_us").get("item.minecraft.diamond_sword").getAsString().equals("Diamond Sword"),
                "vanilla translations are human-readable without an external locale file");
            if (Boolean.getBoolean("skywars2.check.genie.locales")) {
                me.skywars2.SkyWars2.LOGGER.info("[check] Genie content reference: {} loot tables, {} names, {} locales, {} characters",
                    tables.size(), names.size(), locales.size(), knowledge.length());
                require(locales.getAsJsonObject("ru_ru").get("moisei_boots").getAsString().equals("Сапоги Моисея"),
                    "the resource-pack translation is attached by its exact key");
            }
            var response = new CompletableFuture<GenieScriptModel.Observation>();
            requests.add(new Call(prompt.contains("second player"),prompt.contains("canonical lucky stack"),
                    prompt.contains("technical item-constructor error"),ScriptJson.parse(contract),nativeVariant,response));
            return response.get(8, TimeUnit.SECONDS);
            }
        });
        access.validation$scriptModel(model);
    }

    private static void require(boolean ok, String reason) {
        if (!ok) throw new IllegalStateException("Genie scripted lamp: " + reason);
    }

    private void use() {
        base.client.acknowledge();
        base.owner.connection.handleClientTickEnd(new ServerboundClientTickEndPacket());
        base.owner.connection.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, sequence++,
            base.owner.getYRot(), base.owner.getXRot()));
    }

    void submit() {
        submit("LuckyWars script lamp witness");
    }
    private void submit(String wish) {
        base.owner.getInventory().setSelectedSlot(0);
        base.owner.getInventory().setItem(10, ItemStack.EMPTY);
        base.owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(GenieItems.LAMP));
        base.owner.getMainHandItem().set(DataComponents.CUSTOM_NAME, Component.literal("Лампа из проверки"));
        int from = base.client.packets().size();
        use();
        var content = GenieChecks.lampDialog(base.client, from);
        require(content.common().body().getFirst() instanceof PlainMessage warning
                && warning.contents().getStyle().getColor().equals(net.minecraft.network.chat.TextColor.fromLegacyFormat(ChatFormatting.RED))
                && warning.contents().getString().lines().count() == 2, "warning is two red lines of plain text");
        var input = new CompoundTag();input.putString("wish", wish);
        submitWithMana(base.owner, GenieChecks.lampReply(content), input, 1337);
        var lamp = base.owner.getMainHandItem();
        require(service.locked(base.owner, lamp), "a scripted request reserves the specific lamp");
        require(lamp.getHoverName().getContents() instanceof TranslatableContents translated
                && translated.getKey().equals("genie.lamp.thinking")
                && Identifier.parse("lbc:tier_q").equals(lamp.get(DataComponents.TOOLTIP_STYLE)),
                "thinking lamp uses the independent translation and Q tooltip");
        base.owner.getInventory().setItem(10, lamp);
        base.owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.APPLE, 3));
        when = game.server().getTickCount();
    }

    private void submitWithMana(ServerPlayer player, Identifier id, CompoundTag input, int value) {
        var mana = game.items().mana();
        int previous = mana.get(player);
        try {
            mana.set(player, value);
            player.connection.handleCustomClickAction(new ServerboundCustomClickActionPacket(id, Optional.of(input)));
        } finally {
            mana.set(player, previous);
        }
    }

    private static GenieScriptModel.Observation grant(Call request, boolean witnessed) {
        var contract = request.contract;
        var program = ScriptJson.parse("""
            {"version":1,"state":{"counter":0},"handlers":{"USE":"main"},"functions":{
            "main":{"parameters":["event"],"code":[["load","state"],["const","counter"],["const",1],["put"],["return"]]}}}
            """);
        var receipt = new JsonObject();
        receipt.addProperty("ok", true);receipt.addProperty("verifier", GenieScriptReply.VERIFIER_VERSION);
        receipt.addProperty("program_sha256", ScriptJson.digest(program));receipt.addProperty("contract_sha256", ScriptJson.digest(contract));
        receipt.addProperty("functions", 1);receipt.addProperty("instructions", 5);
        var item = new JsonObject();item.addProperty("icon", "minecraft:stick");
        item.addProperty("name", "One-count stick");item.addProperty("description", "It counts up to one.");
        var ability = new JsonObject();
        ability.addProperty("variant", request.nativeVariant);
        var abilities = new com.google.gson.JsonArray();
        abilities.add(ability);
        item.add("native_abilities", abilities);
        if(request.stack){
            item.remove("native_abilities");
            item.addProperty("icon","minecraft:sponge");
            if(request.repair){
                item.addProperty("loot_table","lbc:ported/lucky_block");item.addProperty("count",64);
            }else{
                var components=new JsonObject();components.addProperty("minecraft:count",64);item.add("components",components);
            }
        }
        var reply = new JsonObject();reply.addProperty("decision", "grant");reply.add("item", item);
        reply.addProperty("answer", "A simple count! It might fit on one finger.");reply.addProperty("twist", "one-count ceiling");
        reply.add("program", program);reply.add("receipt", receipt);
        return new GenieScriptModel.Observation(reply.toString(), witnessed ? List.of(receipt) : List.of());
    }

    private void startParallelWishes() {
        secondPlayer = CarpetBotChecks.connect(game, "TestDelta", base.owner.level(), base.owner.clientInformation());
        require(game.returnFromGameModeCommand(secondPlayer, GameType.SURVIVAL), "second participant may play");
        secondPlayer.setGameMode(GameType.SURVIVAL);
        secondPlayer.hasChangedDimension();
        secondPlayer.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        secondPlayer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(GenieItems.LAMP));
        try (var client = new RegenerationBeltChecks.ScheduledClient(game, secondPlayer)) {
            int from = client.packets().size();
            require(service.open(secondPlayer, InteractionHand.MAIN_HAND), "second player opens an independent dialog");
            var input = new CompoundTag();
            input.putString("wish", "LuckyWars script lamp witness for the second player");
            submitWithMana(secondPlayer, GenieChecks.lampReply(GenieChecks.lampDialog(client, from)), input, -222);
        }
        var lamp = secondPlayer.getMainHandItem();
        require(service.locked(secondPlayer, lamp), "second player's request locks only their lamp");
        secondPlayer.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        secondPlayer.containerMenu.setCarried(lamp);
        submit();
    }

    private void settleParallelWishes() {
        var second = secondPlayer;
        var bounds = second.getBoundingBox().inflate(4);
        var existing = second.level().getEntitiesOfClass(ItemEntity.class, bounds);
        second.removeAllEffects();
        second.getAbilities().invulnerable = false;
        second.setAbsorptionAmount(0);
        second.setHealth(1);
        second.setInvulnerableTime(0);
        second.damageCooldownTime = 0;
        require(second.hurtServer(second.level(), second.damageSources().fellOutOfWorld(), 100000),
                "second player's actual native death occurs with an open wish on the cursor");
        var lamps = second.level().getEntitiesOfClass(ItemEntity.class, bounds,
                entity -> !existing.contains(entity) && GenieItems.lamp(entity.getItem()));
        require(lamps.size() == 1 && lamps.getFirst().getItem().getCount() == 1
                        && GenieItems.IDLE.equals(lamps.getFirst().getItem().get(DataComponents.ITEM_MODEL))
                        && second.containerMenu.getCarried().isEmpty(),
                "native death leaves one unactivated lamp and clears the old cursor");
        returnedLamp = lamps.getFirst();
        secondWish.response.complete(grant(secondWish, true));
        firstWish.response.complete(grant(firstWish, true));
    }

    boolean tick() {
        require(game.server().getTickCount() - when < 120, "model and code completion have a bounded fixture deadline");
        if (phase == 0 || phase == 2) {
            Call request = requests.poll();
            if (request == null) return false;
            request.response.complete(grant(request, phase == 2));phase++;return false;
        }
        var item = base.owner.getInventory().getItem(10);
        if (phase == 1) {
            if (service.locked(base.owner, item)) return false;
            require(item.is(GenieItems.LAMP) && !GenieScriptItem.matches(item) && base.owner.getMainHandItem().getCount() == 3,
                "an unwitnessed grant returns the moved lamp without punishing the player");
            require(item.getHoverName().getString().equals("Лампа из проверки"),"the original custom name is restored after the request");
            submit();phase = 2;return false;
        }
        if (phase == 3) {
            if (service.locked(base.owner, item)) return false;
            require(item.is(Items.STICK) && GenieScriptItem.matches(item) && item.has(DataComponents.UNBREAKABLE)
                            && base.owner.getMainHandItem().getCount() == 3,
                "verified code replaces the exact moved lamp with a native scripted item");
            base.owner.getInventory().setItem(10, ItemStack.EMPTY);
            base.owner.setItemInHand(InteractionHand.MAIN_HAND, item);
            use();phase = 4;return false;
        }
        if (phase == 4) {
            if (GenieScriptItem.state(base.owner.getMainHandItem()).get("counter").getAsInt() != 1) return false;
            startParallelWishes();
            phase = 5;
            return false;
        }
        if (phase == 5) {
            for (Call call; (call = requests.poll()) != null;) {
                if (call.second) secondWish = call;
                else firstWish = call;
            }
            if (firstWish == null || secondWish == null) return false;
            settleParallelWishes();
            phase = 6;
            return false;
        }
        if(phase==6){
            if (service.locked(base.owner, item)) return false;
            require(GenieScriptItem.matches(item) && returnedLamp.isAlive() && GenieItems.lamp(returnedLamp.getItem()),
                    "second player's cancelled reply cannot consume their ground lamp or affect the surviving player's reward");
            me.skywars2.SkyWars2.LOGGER.info("[check] Two independent Genie wishes reached the provider; native cursor death returned one idle lamp");
            submit("LuckyWars script lamp witness: canonical lucky stack");phase=7;return false;
        }
        if(phase==7||phase==8){
            var request=requests.poll();if(request==null)return false;
            require(request.stack&&request.repair==(phase==8),"one technical metadata correction reaches the provider");
            if(phase==8)checkGiftMetadata(request);
            request.response.complete(grant(request,true));phase++;return false;
        }
        if(service.locked(base.owner,item))return false;
        var canonical=game.lbc().rollTable(base.level,base.owner.position(),base.owner,"lbc:ported/lucky_block").getFirst();
        require(item.is(canonical.getItem())&&item.getCount()==64&&GenieScriptItem.matches(item),
                "invalid minecraft:count response is repaired into 64 REAL canonical lucky blocks, not renamed sponges");
        for(var component:List.of(DataComponents.ITEM_MODEL,DataComponents.BLOCK_STATE))
            require(java.util.Objects.equals(item.get(component),canonical.get(component)),"canonical block components retained: "+component);
        var source=canonical.getOrDefault(DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.EMPTY).copyTag();
        var actual=item.getOrDefault(DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.EMPTY).copyTag();
        for(var key:source.keySet())require(java.util.Objects.equals(actual.get(key),source.get(key)),"canonical item identity retained: "+key);
        require(Identifier.parse("lbc:tier_q").equals(item.get(DataComponents.TOOLTIP_STYLE)),"canonical gift gains Q presentation");
        base.owner.getInventory().setItem(10,ItemStack.EMPTY);
        int count=64;
        for(var hand:InteractionHand.values()){
            base.owner.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);base.owner.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);
            base.owner.setItemInHand(hand,item);
            var support=net.minecraft.core.BlockPos.containing(base.owner.position()).offset(hand==InteractionHand.MAIN_HAND?2:-2,0,2);
            base.set(support,net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());base.set(support.above(),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            var hit=new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(support).add(0,.5,0),net.minecraft.core.Direction.UP,support,false);
            require(base.owner.gameMode.useItemOn(base.owner,base.level,item,hand,hit).consumesAction(),"canonical gift places a native lucky block from "+hand);
            require(base.level.getBlockState(support.above()).getBlock().asItem()==canonical.getItem()&&item.getCount()==--count,
                    "placed the actual lucky block and debited exactly one from the gift stack "+hand);
        }
        me.skywars2.SkyWars2.LOGGER.info("[check] Genie repaired invalid count metadata; granted 64 canonical lucky blocks and placed them from both hands");
        return true;
    }

    private static void checkGiftMetadata(Call request){
        var observation=grant(request,true);var valid=ScriptJson.parse(observation.reply());
        var parsed=(GenieScriptReply.Grant)GenieScriptReply.read(valid.toString(),observation.executions(),request.contract);
        require(parsed.count()==64&&parsed.lootTable().equals("lbc:ported/lucky_block"),"source/count metadata parsed independently of the executable program");
        for(String count:List.of("0","-1","1.5","true","\"64\"","null","2147483648")){
            var invalid=valid.deepCopy();invalid.getAsJsonObject("item").add("count",com.google.gson.JsonParser.parseString(count));
            try{GenieScriptReply.read(invalid.toString(),observation.executions(),request.contract);throw new IllegalStateException("invalid native quantity accepted: "+count);}
            catch(GenieScriptReply.ItemFormatFailure expected){}
        }
    }

    @Override public void close() {
        service.cancel(base.owner);
        if (secondPlayer != null) service.cancel(secondPlayer);
        if (returnedLamp != null) returnedLamp.discard();
        model.close();
        access.validation$scriptModel(previous);
    }
}
