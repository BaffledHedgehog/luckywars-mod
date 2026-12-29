package me.skywars2.game;

import com.google.gson.Gson;
import eu.pb4.sgui.api.ClickType;
import eu.pb4.sgui.api.SguiUtils;
import eu.pb4.sgui.api.gui.SimpleGui;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Objects;
import me.skywars2.game.gui.GameMenus;
import me.skywars2.game.gui.LbcCases;
import me.skywars2.game.gui.NewYearRewardIcons;
import me.skywars2.game.gui.SantofactIcons;
import me.skywars2.game.gui.loadouts.LbcSourceUnlocks;
import me.skywars2.game.match.checkpoints.MatchRandomState;
import me.skywars2.game.match.checkpoints.MatchValueSnapshot;
import me.skywars2.game.players.NewYearDrops;
import me.skywars2.game.players.PlayerStore;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;

/** Synchronous lobby check. Only the case owner and the real SGui are stepped. */
final class BulkCaseChecks {
    private static final Gson JSON = new Gson();
    // Independent copy of the requested route, starting at the first winning cell.
    private static final int[] ROUTE = {
            0,1,2,3,4,5,6,7,8,17,26,35,34,33,24,23,22,31,30,29,20,19,18,27,36,
            45,46,47,48,49,50,51,52,53
    };

    private BulkCaseChecks() {}

    private static void require(boolean passed, String message) {
        if (!passed) throw new IllegalStateException("Bulk cases: " + message);
    }

    private static SimpleGui gui(ServerPlayer player) {
        return (SimpleGui) Objects.requireNonNull(SguiUtils.getCurrentGui(player), "missing native case menu");
    }

    private static ItemStack item(SimpleGui gui, int slot) {
        return Objects.requireNonNull(gui.getGuiElement(slot), "missing case slot " + slot).getItemStack();
    }

    private static void model(SimpleGui gui, int slot, String expected) {
        require(expected.equals(String.valueOf(item(gui, slot).get(DataComponents.ITEM_MODEL))),
                "expected " + expected + " at " + slot);
    }

    private static int checkBoard(SimpleGui gui, LbcCases.View view, LbcCases.Pending pending) {
        require(gui.getVirtualSize() == 54 && view.isBulk() && view.strip().size() == ROUTE.length,
                "54-slot board with 34 visible cards");
        for (int i = 0; i < ROUTE.length; i++) {
            var card = item(gui, ROUTE[i]);
            require(ItemStack.matches(card, view.strip().get(i)),
                    "native card " + i + " at " + ROUTE[i] + " in phase " + view.phase());
            CaseCosmeticChecks.checkCoinModel(pending, i, card);
        }
        for (int slot = 9; slot <= 16; slot++) {
            model(gui, slot, slot == 16 ? "lbc:case_bulk_corner" : "lbc:case_bulk_arrow");
            require(item(gui, slot).has(DataComponents.DYED_COLOR), "tinted arrow " + slot);
        }
        return item(gui, 9).get(DataComponents.DYED_COLOR).rgb();
    }

    private static void checkAwards(LbcCases.Pending accepted, ServerPlayer player, PlayerStore.Profile p) {
        var unlocks = new HashSet<String>();
        for (int i = 0; i < 10; i++) {
            var winner = accepted.strip().get(37 + i);
            var reward = accepted.batch().get(i);
            if (winner.family().equals("rewardcoin")) {
                int amount = new int[]{0, 20, 50, 100, 1000}[winner.value()];
                require(reward.coins() == (accepted.kind() == 4 ? 0 : amount)
                        && reward.memcoins() == (accepted.kind() == 4 ? amount : 0), "coin tier " + i);
            } else if (winner.seasonal() != null && winner.seasonal().depositable()) {
                require(winner.seasonal().equals(NewYearDrops.find(p, winner.seasonal().id())),
                        "frozen Santa copy " + i);
            } else {
                String key = LbcCases.unlock(winner);
                require(!key.isEmpty() && reward.unlock().equals(key) && unlocks.add(key)
                        && p.legacyUnlocks.contains(key) && LbcSourceUnlocks.has(player, p, key),
                        "unique earned unlock " + key + " at " + i);
            }
        }
    }

    private static void checkMessages(LbcCases.Pending paid, LbcCases.View view,
                                      RegenerationBeltChecks.ScheduledClient client, int from) {
        var messages = client.packets().subList(from, client.packets().size()).stream()
                .filter(ClientboundSystemChatPacket.class::isInstance).map(ClientboundSystemChatPacket.class::cast)
                .map(ClientboundSystemChatPacket::content).map(Component::getString).toList();
        require(messages.size() == 10, "one notification per winning slot");
        int[] byTier = {0, 10, 100, 200, 500};
        var expected = java.util.stream.IntStream.range(0, 10).boxed().sorted(Comparator.comparingDouble(i -> {
            var token = paid.strip().get(i);
            return token.seasonal() == null ? byTier[token.tier()] : token.seasonal().quality();
        })).toList();
        for (int line = 0; line < 10; line++) {
            int slot = expected.get(line);
            var token = paid.strip().get(slot);
            var drop = token.seasonal();
            String text = messages.get(line);
            String name = view.strip().get(slot).getHoverName().getString();
            if (drop != null) {
                double quality = drop.quality();
                String rarity = quality >= 500 ? "swrg.rare.d" : quality >= 200 ? "swrg.rare.c"
                        : quality >= 100 ? "swrg.rare.b" : "swrg.rare.a";
                String label = Component.translatableWithFallback("skywars2.new_year.quality",
                        "Quality: %s", SantofactIcons.number(quality)).getString();
                require(text.contains(rarity + " (" + label + ")"), "rarity followed by exact winter quality " + line);
                if (!drop.kind().equals(NewYearDrops.ARTIFACT)) name = NewYearRewardIcons.upgraderName(drop.kind()).getString();
                if (drop.kind().equals(NewYearDrops.REQUEST))
                    require(text.contains("new_drop_request") && text.contains("discord.gg"), "compact claim instructions");
            } else if (token.family().equals("suffix")) {
                name = Component.translatable("skywars2.upgrader.type.suffix", view.strip().get(slot).getHoverName()).getString();
            }
            require(text.contains("skywars2.gui.source.reward.bar.part0") && text.contains(name),
                    "original case design and sorted winner at line " + line + " from slot " + slot + ": " + text);
        }
    }

    private static void roll(GameController game, ServerPlayer player, RegenerationBeltChecks.ScheduledClient client,
                             int kind) {
        var cases = game.cases();
        var p = game.players().get(player.getUUID());
        if (kind == 1) {
            // Owning every kit forces compensation, including tiers with more than 27 holes.
            for (int i = 1; i <= 20; i++) {
                p.revokedLegacyUnlocks.remove("swrg.kit" + i);
                p.legacyUnlocks.add("swrg.kit" + i);
            }
        }
        p.keys[kind] = 10;
        game.menus().open(player, GameMenus.Page.CASES);
        var menu = gui(player);
        var single = item(menu, kind);
        var ten = item(menu, 9 + kind);
        require(ten.getHoverName().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents name
                && name.getKey().equals("skywars2.gui.cases.open_ten") && !ten.getHoverName().getStyle().isItalic(),
                "translated ten-key button " + kind);
        require(ten.is(single.getItem()) && Objects.equals(ten.get(DataComponents.ITEM_MODEL),
                single.get(DataComponents.ITEM_MODEL)), "matching case icon " + kind);
        int coins = p.coins, memcoins = p.memcoins;
        var keys = p.keys.clone();
        keys[kind] -= 10;
        int from = client.packets().size();
        menu.click(9 + kind, ClickType.MOUSE_LEFT, ContainerInput.PICKUP);
        require(cases.hasPending(player) && Arrays.equals(p.keys, keys), "one ten-key debit " + kind);
        var accepted = JSON.fromJson(p.casePending, LbcCases.Pending.class);
        require(accepted.version() == 3 && accepted.isBulk() && accepted.kind() == kind && accepted.phase() == 3
                && !accepted.paid() && accepted.strip().size() == 71 && accepted.batch().size() == 10,
                "frozen opening " + kind);
        if (kind == 1) require(accepted.strip().stream().allMatch(t -> t.family().equals("rewardcoin")),
                "owned kit strip fully compensated");
        int initialColor = checkBoard(gui(player), cases.renderView(player), accepted);
        menu.click(9 + kind, ClickType.MOUSE_LEFT, ContainerInput.PICKUP);
        cases.openTen(player, (kind + 1) % 5);
        require(accepted.equals(JSON.fromJson(p.casePending, LbcCases.Pending.class))
                && Arrays.equals(p.keys, keys), "stale click and overlapping opening retain original roll");
        int coinDelta = accepted.batch().stream().mapToInt(LbcCases.Payout::coins).sum();
        int memDelta = accepted.batch().stream().mapToInt(LbcCases.Payout::memcoins).sum();
        boolean colorChanged = false;
        int previousShift = 0;
        for (int tick = 1; tick <= 80; tick++) {
            int beforeTick = client.packets().size();
            cases.tick();
            gui(player).onTick();
            require(cases.hasPending(player) == (tick < 80), "exact end at tick 80, tick " + tick);
            require(Arrays.equals(p.keys, keys) && p.coins == coins + (tick < 70 ? 0 : coinDelta)
                    && p.memcoins == memcoins + (tick < 70 ? 0 : memDelta), "wallet at tick " + tick);
            if (tick == 80) break;
            var current = JSON.fromJson(p.casePending, LbcCases.Pending.class);
            int shifted = Math.min(37, current.phase() - 3);
            long clicks = client.packets().subList(beforeTick, client.packets().size()).stream()
                    .filter(ClientboundSoundPacket.class::isInstance).map(ClientboundSoundPacket.class::cast)
                    .filter(packet -> packet.getSound().value().location().equals(SoundEvents.UI_BUTTON_CLICK.value().location()))
                    .count();
            require(clicks == shifted - previousShift, "one click per move at tick " + tick);
            previousShift = shifted;
            require((tick > 23 || shifted == tick) && current.batch().equals(accepted.batch())
                    && current.strip().equals(accepted.strip().subList(shifted, 71))
                    && current.paid() == (tick >= 70), "immutable cards at tick " + tick);
            if (tick <= 10 || tick == 70) {
                colorChanged |= initialColor != checkBoard(gui(player), cases.renderView(player), current);
            }
            if (tick == 70) {
                require(current.phase() == 48 && current.strip().subList(0, 10).equals(accepted.strip().subList(37, 47)),
                        "ten accepted winners reach slots 0 through 8 and 17");
                checkAwards(accepted, player, p);
                checkMessages(current, cases.renderView(player), client, beforeTick);
            }
            if (tick == 1 || current.timer() == 3 || tick == 70) {
                String journal = p.casePending;
                cases.onJoin(player);
                require(journal.equals(p.casePending), "crash recovery retains journal at tick " + tick);
                checkBoard(gui(player), cases.renderView(player), current);
            }
        }
        require(colorChanged, "moving arrow color");
        require(gui(player).getVirtualSize() == 27, "return to regular case menu");
        model(gui(player), 9 + kind, "lbc:case_bulk_cross");
        checkAwards(accepted, player, p);
        var packets = client.packets().subList(from, client.packets().size());
        var sounds = packets.stream().filter(ClientboundSoundPacket.class::isInstance)
                .map(ClientboundSoundPacket.class::cast).toList();
        require(sounds.size() == 39 && sounds.getLast().getSound().value().location().equals(SoundEvents.ANVIL_PLACE.location()),
                "38 roll clicks and one payout sound, got " + sounds.size());
        for (var sound : sounds.subList(0, 38)) {
            require(sound.getSound().value().location().equals(SoundEvents.UI_BUTTON_CLICK.value().location())
                    && sound.getSource() == (kind == 3 ? SoundSource.MASTER : SoundSource.PLAYERS)
                    && sound.getVolume() == .5f && sound.getPitch() == 1, "same click as single rolls");
        }
        long messages = packets.stream().filter(ClientboundSystemChatPacket.class::isInstance).count();
        require(messages == 10, "ten payout messages for kind " + kind + ", received " + messages);
        player.closeContainer();
    }

    private static void interrupted(GameController game, ServerPlayer player, RegenerationBeltChecks.ScheduledClient client,
                                    boolean bulk, boolean leaving, int ticks) {
        var cases = game.cases();
        var p = game.players().get(player.getUUID());
        // All kits were acquired above, so a single roll has a measurable guaranteed coin payout.
        int kind = bulk ? 4 : 1;
        p.keys[kind] = bulk ? 10 : 1;
        int coins = p.coins, memcoins = p.memcoins;
        require(bulk ? cases.openTen(player, kind) : cases.open(player, kind), "accept interrupted roll");
        var accepted = JSON.fromJson(p.casePending, LbcCases.Pending.class);
        var awards = bulk ? accepted.batch() : java.util.List.of(accepted.payout());
        coins += awards.stream().mapToInt(LbcCases.Payout::coins).sum();
        memcoins += awards.stream().mapToInt(LbcCases.Payout::memcoins).sum();
        for (int tick = 0; tick < ticks; tick++) cases.tick();
        require(cases.hasPending(player), "roll still active before lifecycle boundary");
        boolean paid = JSON.fromJson(p.casePending, LbcCases.Pending.class).paid();
        int from = client.packets().size();
        if (leaving) cases.onLeave(player);
        else require(cases.finishBeforeMatch(), "match transition accepts settlement");
        var disk = PlayerStore.load().get(player.getUUID());
        require(disk.casePending.isEmpty() && disk.keys[kind] == 0 && disk.coins == coins && disk.memcoins == memcoins,
                "key debit, frozen wallet payout and closed journal survive reload");
        if (bulk) checkAwards(accepted, player, disk);
        long messages = client.packets().subList(from, client.packets().size()).stream()
                .filter(ClientboundSystemChatPacket.class::isInstance).count();
        require(messages == (leaving || paid ? 0 : awards.size()), "one notification per newly paid online award");
        cases.onLeave(player);
        cases.onJoin(player);
        require(cases.finishBeforeMatch(), "repeated settlement succeeds");
        cases.tick();
        require(!cases.hasPending(player) && p.keys[kind] == 0 && p.coins == coins && p.memcoins == memcoins
                && p.newYearDrops.equals(disk.newYearDrops), "rejoin and repeated boundary never repay");
    }

    static void run(GameController game) {
        var player = Objects.requireNonNull(game.server().getPlayerList().getPlayer(GameChecks.offlineUuid("TestAlpha")));
        var cases = game.cases();
        require(game.inLobby() && game.canUseMenus(player)
                && game.server().getPlayerList().getPlayers().stream().noneMatch(cases::hasPending),
                "idle lobby fixture");
        var p = game.players().get(player.getUUID());
        var profile = new MatchValueSnapshot(p);
        var state = new RegenerationBeltChecks.Snapshot(game, player);
        var tags = new HashSet<>(player.entityTags());
        var playerRandom = MatchRandomState.capture(player.getRandom());
        var worldRandom = MatchRandomState.capture(player.level().getRandom());
        boolean newYear = game.config().eventNewYear;
        try (var client = new RegenerationBeltChecks.ScheduledClient(game, player)) {
            game.config().eventNewYear = true;
            Arrays.fill(p.keys, 9);
            game.menus().open(player, GameMenus.Page.CASES);
            var menu = gui(player);
            for (int kind = 0; kind < 5; kind++) {
                model(menu, 9 + kind, "lbc:case_bulk_cross");
                menu.click(9 + kind, ClickType.MOUSE_LEFT, ContainerInput.PICKUP);
                require(!cases.openTen(player, kind) && !cases.hasPending(player) && p.keys[kind] == 9,
                        "nine keys cannot open a batch " + kind);
            }
            for (int kind = 0; kind < 5; kind++) roll(game, player, client, kind);
            interrupted(game, player, client, false, true, 0);
            interrupted(game, player, client, false, false, 14);
            interrupted(game, player, client, true, true, 22);
            interrupted(game, player, client, true, false, 45);
            interrupted(game, player, client, true, false, 70);
        } finally {
            player.closeContainer();
            cases.onLeave(player);
            game.config().eventNewYear = newYear;
            state.restore(game);
            player.entityTags().clear();
            player.entityTags().addAll(tags);
            profile.restore();
            playerRandom.restore(player.getRandom());
            worldRandom.restore(player.level().getRandom());
            game.players().save();
        }
    }
}
