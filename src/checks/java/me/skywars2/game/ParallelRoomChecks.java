package me.skywars2.game;

import eu.pb4.sgui.api.ClickType;
import eu.pb4.sgui.api.SguiUtils;
import eu.pb4.sgui.api.gui.SimpleGui;
import me.skywars2.SkyWars2;
import me.skywars2.game.match.rooms.RoomDirectory;
import me.skywars2.game.match.rooms.RoomHost;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import me.skywars2.game.entities.bots.LbcCarpetBots;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.level.Level;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import me.skywars2.game.match.checkpoints.MatchPlayerCheckpoint;

import java.util.ArrayList;
import java.util.List;

final class ParallelRoomChecks {
    private static long idleClock;
    private static int matchClock;
    private static GameController[] games;

    private static void require(boolean value, String message) {
        if (!value) throw new IllegalStateException(message);
    }

    private static void click(ServerPlayer player, int slot) {
        var gui = (SimpleGui) SguiUtils.getCurrentGui(player);
        require(gui != null, "Room menu visible at slot " + slot);
        gui.click(slot, ClickType.MOUSE_LEFT, ContainerInput.PICKUP);
    }

    private static void solo(String phase, GameController hub) {
        var game=games[1];
        require(hub.roster().size()==6,"Hub population independent of bot count");
        RoomHost.run(game, () -> {
            var owner=game.roster().stream().filter(p -> !LbcCarpetBots.simulated(p))
                    .findFirst().orElseThrow();
            if (phase.equals("rooms-solo")) {
                require(game.inLobby() && game.roster().size()==1,"Hub shortcut does not launch a match");
                game.menus().open(owner);
                click(owner,3);
            } else if (phase.equals("rooms-solo-lost")) {
                int size=game.maps().info(game.config().mapId).playerCapacity();
                require(game.playing() && game.roster().size()==size && game.alivePlayers().size()==size,"Full solo map");
                for(var bot:game.roster()) if(bot!=owner) {
                    require(bot.getScoreboardName().matches("botfurryfemboy[1-9][0-9]?") &&
                            LbcCarpetBots.bot(bot),"Actual Carpet bot in every spare seat");
                }
                SkyWars2.LOGGER.info("[rooms] Solo map={} seats={}",game.config().mapId,size);
                var connection=owner.connection;
                ((MatchPlayerCheckpoint.SimulatedAcknowledgement)connection).skywars2$acknowledgeRestore();
                owner.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                owner.getAbilities().invulnerable=false;
                owner.removeAllEffects();
                owner.setAbsorptionAmount(0);
                owner.setHealth(1);
                owner.setInvulnerableTime(0);
                owner.damageCooldownTime=0;
                require(owner.hurtServer(owner.level(),owner.damageSources().fellOutOfWorld(),100000)
                        && owner.isDeadOrDying() && game.awaitingRespawn(owner.getUUID()),"Native death triggered");
                connection.handleClientCommand(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
                ((MatchPlayerCheckpoint.SimulatedAcknowledgement)connection).skywars2$acknowledgeRestore();
            } else {
                require(game.inLobby() && game.roster().size()==1,"One death finishes the game even with spare lives");
                require(game.server().getPlayerList().getPlayers().size()==7,"All auto-created bots disconnected");
            }
        });
    }

    private static void move(ServerPlayer player, GameController from, int index) {
        var before = from.players().get(player.getUUID());
        RoomHost.packet(player, () -> {
            require(SkyWars2.game() == from, "Packet selected the origin");
            from.menus().open(player);
            if (index > 0) {
                click(player, 0);
                click(player, 9 + index * 2);
            } else click(player, index < 0 ? 1 : 18);
        });
        var to = SkyWars2.game(player);
        require(to != from && (index < 0 || games[index] == to), "Selection transferred " + player.getScoreboardName() + " to " + index);
        require(player.level() == to.maps().level(), "Player actually entered the destination");
        require(!from.roster().contains(player) && to.roster().contains(player), "Roster followed player");
        require(to.players().get(player.getUUID()) == before, "Single persistent profile across rooms");
    }

    private static void sharedTravel() {
        var visitors = new ArrayList<ServerPlayer>();
        var origin = new ArrayList<net.minecraft.world.phys.Vec3>();
        var nether = games[1].server().getLevel(Level.NETHER);
        var end = games[1].server().getLevel(Level.END);
        for (int i=1;i<=3;i++) {
            var game = games[i];
            var p = game.roster().getFirst();
            visitors.add(p);
            origin.add(p.position());
            RoomHost.packet(p, () -> {
                var dimensions = game.items().hedgehogDimensions();
                require(dimensions.destination(game.maps().level(),4) == game.maps().mirror(), "Local mirror");
                require(dimensions.destination(game.maps().mirror(),4) == game.maps().level(), "Mirror return");
                require(dimensions.destination(nether,1) == game.maps().level(), "Nether return");
                require(dimensions.destination(end,1) == game.maps().level(), "End return");
                require(dimensions.destination(game.maps().level(),3) == games[1].items().hedgehogDimensions()
                        .destination(games[1].maps().level(),3), "Single Nexus");
                require(p.teleportTo(nether,0.5,160,0.5,java.util.Set.of(),0,0,true), "Enter shared Nether");
                require(SkyWars2.game(p) == game && RoomHost.portalReturn(nether,p) == game.maps().level(),
                        "Shared world retains match owner");
                var exit = ((net.minecraft.world.level.block.EndPortalBlock)net.minecraft.world.level.block.Blocks.END_PORTAL)
                        .getPortalDestination(end,p,p.blockPosition());
                require(exit != null && exit.newLevel() == game.maps().level(), "Native End exit selects own arena");
            });
        }
        var a = visitors.get(0);
        var b = visitors.get(1);
        require(a.level() == b.level() && a.getTeam()!=b.getTeam(), "Distinct teams in same dimension");
        require(RoomHost.crossMatch(a,b), "Cross-match attribution");
        float hp = a.getHealth();
        RoomHost.packet(b, () -> require(!a.hurtServer(nether,b.damageSources().playerAttack(b),1), "Cross-match hit prevented"));
        require(a.getHealth() == hp, "No cross-match health loss");
        try { sharedDrops(nether); }
        finally { nether.setChunkForced(0,0,false); }
        for (int i=0;i<visitors.size();i++) {
            var p = visitors.get(i);
            var position = origin.get(i);
            var home = games[i+1].maps().level();
            RoomHost.packet(p, () -> require(p.teleportTo(home,position.x,position.y,position.z,java.util.Set.of(),0,0,true),
                    "Return to home"));
        }
    }

    private static void sharedDrops(net.minecraft.server.level.ServerLevel level) {
        require(Boolean.getBoolean("skywars2.testDisposableWorld"), "Disposable fixture only");
        var origin = games[2].itemQueue();
        var neighbor = games[1].itemQueue();
        var drops = new ArrayList<net.minecraft.world.entity.item.ItemEntity>();
        var paper = net.minecraft.world.item.Items.PAPER;
        require(origin.active(level)==0 && neighbor.active(level)==0 && origin.dormant(level)==0,"Clean Nether");
        RoomHost.run(games[2], () -> {
            for(int i=0;i<=me.skywars2.game.items.LbcItemQueue.LIMIT;i++){
                var item=new net.minecraft.world.entity.item.ItemEntity(level,.5,171,.5,new net.minecraft.world.item.ItemStack(paper));
                item.setNoGravity(true);
                item.setNeverPickUp();
                require(level.addFreshEntity(item),"Native Nether drop");
                drops.add(item);
            }
            require(origin.active(level)==1001,"All drops visible to the native manager, indexed="+origin.active(level));
            origin.endTick();
        });
        var id=drops.getFirst().getUUID();
        require(origin.dormant(level)==1 && drops.getFirst().isRemoved(),"Overflow stored by game 2: dormant="
                +origin.dormant(level)+" live="+origin.active(level)+" removed="+drops.getFirst().isRemoved());
        RoomHost.run(games[1], neighbor::endTick);
        require(neighbor.active(level)==0 && origin.dormant(level)==1,"Neighbor cannot revive game 2 drops");
        RoomHost.run(games[2], () -> {
            drops.removeLast().discard();
            origin.endTick();
            var restored=level.getEntity(id);
            require(restored instanceof net.minecraft.world.entity.item.ItemEntity && RoomHost.owns(games[2],restored)
                    && origin.dormant(level)==0 && origin.active(level)==1000, "Owner alone revives one drop");
            restored.discard();
            for(var item:drops)if(!item.isRemoved())item.discard();
            require(origin.active(level)==0 && neighbor.active(level)==0,"No borrowed drop indexes after discard");
        });
    }

    private static void loadArenas(GameController hub) {
        require(Boolean.getBoolean("skywars2.testDisposableWorld"), "Fixture worlds only");
        for (var player : List.copyOf(games[1].roster())) move(player, games[1], 0);
        var visitor = hub.roster().getFirst();
        for (int i = 1; i <= 3; i++) {
            var game = games[i];
            int room = i;
            RoomHost.run(game, () -> {
                require(game.inLobby() && game.roster().isEmpty(), "Empty game before load");
                require(game.mapCapacity(game.maps().info(game.config().mapId), 8), "Eight supported spawns");
                for (int n=0; n<8; n++) {
                    var bot = CarpetBotChecks.connect(game, "bot_R" + room + "_" + n,
                            game.maps().level(), visitor.clientInformation());
                    bot.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
                    require(game.member(bot.getUUID()) == bot && SkyWars2.game(bot) == game && hub.member(bot.getUUID()) == null,
                            "Carpet admission into one room");
                }
                game.requestStart(null, false);
            });
        }
    }

    private static void verifyBots(GameController hub, boolean finish) {
        require(Boolean.getBoolean("skywars2.testDisposableWorld"), "Fixture worlds only");
        for (int i = 1; i <= 3; i++) {
            var game = games[i];
            int room = i;
            RoomHost.run(game, () -> {
                int managed = 0;
                for (var p : game.roster()) {
                    require(SkyWars2.game(p) == game && hub.member(p.getUUID()) == null,
                            "No cross-arena ownership");
                    if (game.carpetBots().managed(p)) {
                        require(p.getScoreboardName().startsWith("bot_R" + room + "_"), "Own bots only");
                        managed++;
                    }
                }
                SkyWars2.LOGGER.info("[rooms] AI arena={} active={} roster={} ticks={} stage={}", room, managed,
                        game.roster().size(), game.matchTicks(), game.stage());
                if (!finish) require(managed == 8 && game.playing(), "Eight active AI players per game");
                else {
                    require(game.matchTicks() > 900, "Arena progressed under concurrent load");
                    for (var p : List.copyOf(game.roster())) {
                        if (p.getScoreboardName().startsWith("bot_R" + room + "_")) {
                            p.connection.onDisconnect(new net.minecraft.network.DisconnectionDetails(
                                    net.minecraft.network.chat.Component.literal("Parallel fixture cleanup")));
                        } else move(p,game,0);
                    }
                    if (game.playing()) game.stopMatch();
                }
            });
        }
        if (!finish) {
            var alpha = hub.member(GameChecks.offlineUuid("TestAlpha"));
            move(alpha,hub,2);
            require(games[2].isObserver(alpha), "Observe traffic from second match");
        }
    }

    private static void counts(String phase) {
        for(int i=1;i<=RoomDirectory.GAMES;i++){
            var maps=games[i].maps();
            SkyWars2.LOGGER.info("[idle-chunks] {} room={} home={} mirror={}",phase,i,
                    maps.level().getChunkSource().getLoadedChunksCount(),
                    maps.mirror().getChunkSource().getLoadedChunksCount());
        }
    }

    private static boolean restoring;
    private static int otherTick;
    private static long time;
    private static ServerPlayer saved, other, departed;
    private static net.minecraft.world.scores.Objective scores;
    private static final BlockPos MARK = new BlockPos(4, 176, 4);

    static void acknowledge() {
        if (!restoring) return;
        var game=games[2];
        require(!game.server().tickRateManager().isFrozen(),"Server remains live");
        for (var player:game.roster()) RoomHost.packet(player, () ->
            ((MatchPlayerCheckpoint.SimulatedAcknowledgement)player.connection).skywars2$acknowledgeRestore());
    }

    private static void rewindTest(String phase) {
        var game=games[2];
        var home=game.maps().level();
        var mirror=game.maps().mirror();
        var nether=game.server().getLevel(Level.NETHER);
        var foreign=games[1].maps().level();
        if (phase.equals("rooms-save")) {
            saved=game.roster().getFirst();
            other=games[1].roster().getFirst();
            departed=games[0].roster().getFirst();
            move(departed,games[0],2);
            var board=game.server().getScoreboard();
            scores=board.addObjective("room_rewind",net.minecraft.world.scores.criteria.ObjectiveCriteria.DUMMY,
                    net.minecraft.network.chat.Component.literal("Checkpoint"),
                    net.minecraft.world.scores.criteria.ObjectiveCriteria.RenderType.INTEGER,false,null);
            for (var player:List.of(saved,other,departed)) board.getOrCreatePlayerScore(player,scores).set(10);
            for(var level:List.of(home,mirror,nether,foreign))
                level.setBlock(MARK,Blocks.GOLD_BLOCK.defaultBlockState(),2);
            nether.setBlock(MARK.east(),Blocks.GOLD_BLOCK.defaultBlockState(),2);
            nether.setBlock(MARK.west(),Blocks.GOLD_BLOCK.defaultBlockState(),2);
            RoomHost.packet(saved,()->{
                require(saved.teleportTo(nether,0.5,160,0.5,java.util.Set.of(),0,0,true),"Visit shared Nether");
                saved.setNoGravity(true);
                saved.getInventory().setItem(12,new ItemStack(Items.DIAMOND,9));
                game.players().get(saved.getUUID()).coins=210;
                require(game.vanity().requestCapture(saved,false),"Room save requested");
            });
        } else if (phase.equals("rooms-rewind")) {
            require(game.vanity().hasSnapshot(),"Ready to rewind");
            move(departed,game,0);
            game.players().get(departed.getUUID()).coins=410;
            var board=game.server().getScoreboard();
            for(var player:List.of(saved,other,departed))board.getOrCreatePlayerScore(player,scores).set(20);
            RoomHost.packet(saved,()->{
                for(var level:List.of(home,mirror,nether)) level.setBlock(MARK,Blocks.DIAMOND_BLOCK.defaultBlockState(),2);
                nether.setBlock(MARK.west(),Blocks.DIAMOND_BLOCK.defaultBlockState(),2);
                saved.getInventory().setItem(12,new ItemStack(Items.IRON_INGOT,55));
                game.players().get(saved.getUUID()).coins=220;
            });
            RoomHost.packet(other,()->{
                foreign.setBlock(MARK,Blocks.EMERALD_BLOCK.defaultBlockState(),2);
                nether.setBlock(MARK.east(),Blocks.EMERALD_BLOCK.defaultBlockState(),2);
                nether.setBlock(MARK.west(),Blocks.EMERALD_BLOCK.defaultBlockState(),2);
                other.getInventory().setItem(12,new ItemStack(Items.IRON_INGOT,33));
                games[1].players().get(other.getUUID()).coins=310;
            });
            otherTick=games[1].matchTicks();
            time=foreign.getGameTime();
            restoring=true;
            RoomHost.run(game,()->require(game.vanity().requestRestoreForCheck(),"Room restore request"));
        } else {
            restoring=false;
            require(!game.vanity().busy()&&game.vanity().hasSnapshot(),"Restore complete");
            require(SkyWars2.game(departed)==games[0] && departed.level()==games[0].maps().level()
                    && game.players().get(departed.getUUID()).coins==410,"No rewind of a hub visitor");
            var board=game.server().getScoreboard();
            require(board.getOrCreatePlayerScore(saved,scores).get()==10
                    && board.getOrCreatePlayerScore(other,scores).get()==20
                    && board.getOrCreatePlayerScore(departed,scores).get()==20,"Per-match scoreboard rows");
            require(foreign.getGameTime()>time && games[1].matchTicks()>otherTick,"Neighbor continued ticking");
            require(game.players().get(saved.getUUID()).coins==210 && games[1].players().get(other.getUUID()).coins==310,"Profile ownership");
            require(saved.level()==nether && saved.getInventory().getItem(12).is(Items.DIAMOND) &&
                    other.getInventory().getItem(12).getCount()==33,"Nether player restored, neighbor unchanged");
            for(var level:List.of(home,mirror,nether))
                require(level.getBlockState(MARK).is(Blocks.GOLD_BLOCK),"Restored terrain "+level.dimension());
            require(foreign.getBlockState(MARK).is(Blocks.EMERALD_BLOCK),"Other arena preserved");
            require(nether.getBlockState(MARK.east()).is(Blocks.EMERALD_BLOCK)
                    &&nether.getBlockState(MARK.west()).is(Blocks.EMERALD_BLOCK),"Other edits preserved");
            RoomHost.packet(saved,()->{
                saved.setNoGravity(false);
                require(saved.teleportTo(home,0.5,150,0.5,java.util.Set.of(),0,0,true),"Return after rewind");
            });
            saved=null;other=null;departed=null;
        }
    }

    static void run(GameController hub, String phase) {
        require(RoomHost.isHub(hub), "parallel dimensions enabled");
        if (phase.equals("rooms-save") || phase.equals("rooms-rewind") || phase.equals("rooms-verify")) rewindTest(phase);
        else if (phase.startsWith("rooms-solo")) solo(phase,hub);
        else if (phase.equals("rooms-load")) loadArenas(hub);
        else if (phase.equals("rooms-ai")) verifyBots(hub, false);
        else if (phase.equals("rooms-end-ai")) verifyBots(hub, true);
        else if (phase.equals("rooms-restart") || phase.equals("rooms-mark")) {
            require(Boolean.getBoolean("skywars2.testDisposableWorld"), "Fixture worlds only");
            var gamesForCheck = new ArrayList<GameController>();
            RoomHost.forEach(hub, gamesForCheck::add);
            if (phase.equals("rooms-restart")) {
                for (String name : List.of("TestAlpha", "TestBeta")) {
                    var player = GameChecks.createBot(hub, name);
                    boolean direct = hub.players().get(player.getUUID()).autoJoinFirstLobby;
                    require(SkyWars2.game(player) == gamesForCheck.get(direct ? 1 : 0), "Persisted entry " + name);
                }
                require(hub.roster().size() == 1 && gamesForCheck.get(1).roster().size() == 1,
                        "Opposite settings survive a restart");
            }
            var position = new net.minecraft.core.BlockPos(623,80,-602);
            var marker = net.minecraft.world.level.block.Blocks.DIAMOND_BLOCK;
            for (int i=1;i<=3;i++) {
                var game = gamesForCheck.get(i);
                for (var level : List.of(game.maps().level(),game.maps().mirror())) {
                    if (phase.equals("rooms-mark")) {
                        require(level.setBlock(position,marker.defaultBlockState(),2), "Place test marker in " + level);
                    } else {
                        var state = level.getBlockState(position);
                        require(i == 1 ? state.is(marker) : state.isAir(), "Persistence " + level + " " + state);
                    }
                }
            }
        } else if (phase.equals("rooms-join")) {
            games = new GameController[RoomDirectory.GAMES + 1];
            var all = new ArrayList<GameController>();
            RoomHost.forEach(hub, all::add);
            all.toArray(games);
            require(all.size() == 4 && games[0] == hub, "One hub and three arenas");
            counts(phase);
            require(hub.roster().isEmpty() && games[1].roster().size() == 2, "New profiles bypass hub");
            var visitors = new ArrayList<>(games[1].roster());
            var first = visitors.getFirst();
            require(first.level() == games[1].maps().level(), "Direct join uses the first arena world");
            RoomHost.packet(first, () -> {
                games[1].menus().open(first);
                click(first, 7);
                click(first, 22);
                for (String expected : List.of("on", "off")) {
                    var gui = (SimpleGui) SguiUtils.getCurrentGui(first);
                    var item = gui.getGuiElement(15).getItemStack();
                    var lore = item.get(net.minecraft.core.component.DataComponents.LORE).lines();
                    require(lore.size() == 1 && lore.getFirst().getContents() instanceof
                            net.minecraft.network.chat.contents.TranslatableContents state
                            && state.getKey().equals(expected), "One auto-join status line " + expected);
                    if (expected.equals("on")) click(first, 15);
                }
            });
            require(!me.skywars2.game.players.PlayerStore.load().get(first.getUUID()).autoJoinFirstLobby
                    && hub.players().get(visitors.get(1).getUUID()).autoJoinFirstLobby,
                    "Saved personal preference, no automatic transfer on toggle");
            for (int i = 2; i < 7; i++) {
                String name = "RoomTest" + i;
                if (i > 2) hub.players().get(GameChecks.offlineUuid(name)).autoJoinFirstLobby = false;
                var visitor = GameChecks.createBot(hub, name);
                require(SkyWars2.game(visitor) == games[i == 2 ? 1 : 0], "Login preference independent of online count");
                visitors.add(visitor);
            }
            for (var visitor : List.copyOf(games[1].roster())) move(visitor, games[1], 0);
            require(hub.roster().size() == 7, "Manual hub return stays in the hub");
            require(!hub.mayControlMatch(first), "Hub cannot be started");
            for (int i = 1; i <= 3; i++) {
                var game = games[i];
                require(game.selectedMapReady() && game.inLobby(), "Arena pre-warmed " + i);
                require(game.maps().level().getGameRules() != hub.maps().level().getGameRules(), "Separate rules");
                require(game.levels() != null && game.maps().mirror() != null, "Imprinted included");
                for (int j = 1; j < i; j++) {
                    require(game.maps().mirror() != games[j].maps().mirror(), "Separate mirror");
                    require(game.maps().level() != games[j].maps().level(), "Separate home");
                }
            }
            // The test teleports and spawns in the same call. The native
            // entity manager starts tracking new chunks on a later tick.
            hub.server().getLevel(Level.NETHER).setChunkForced(0,0,true);
            move(first,hub,2);
            move(visitors.get(1),hub,-1);
            require(games[1].roster().size() == 1 && games[2].roster().size() == 1, "Quick play always selects server one");
            move(visitors.get(1),games[1],0);
            move(visitors.get(1),hub,2);
            move(first,games[2],0);
            move(first,hub,2);
            move(visitors.get(2),hub,1);
            move(visitors.get(3),hub,1);
            move(visitors.get(4),hub,3);
            move(visitors.get(5),hub,3);
            for (int i = 1; i <= 3; i++) {
                var game = games[i];
                require(hub.items().cosmetics().nameplates() == game.items().cosmetics().nameplates(),
                        "Shared scoreboard projections");
                require(game.roster().size() == 2, "Two players per match");
                RoomHost.run(game, () -> game.requestStart(null,false));
            }
        } else if (phase.equals("rooms-play")) {
            for (int i = 1; i <= 3; i++) {
                var game = games[i];
                RoomHost.run(game, () -> {
                    require(game.playing() && game.alivePlayers().size() == 2, "Two alive per match");
                    require(game.maps().level().players().size() == 2, "Private dimension bodies");
                    require(game.member(hub.roster().getFirst().getUUID()) == null, "Hub user excluded");
                    for (var level : List.of(Level.NETHER, Level.END)) {
                        boolean shared = false;
                        for (var world : game.levels()) if (world == game.server().getLevel(level)) shared = true;
                        require(shared, "Shared dimension " + level);
                    }
                });
            }
            sharedTravel();
            require(!hub.maps().level().getWeatherData().isRaining(), "Dry hub");
            var firstWeather = games[1].maps().level().getWeatherData();
            var otherWeather = games[2].maps().level().getWeatherData();
            require(firstWeather != otherWeather, "Separate arena weather");
            if (games[1].config().eventNewYear) {
                require(firstWeather.isRaining() && otherWeather.isRaining(), "Concurrent snow");
            }
            RoomHost.run(games[2], () -> hub.server().setWeatherParameters(0,1200,true,true));
            require(otherWeather.isThundering() && !firstWeather.isThundering(), "Storm confined to room 2");
            var spectator = hub.roster().getFirst();
            move(spectator,hub,-1);
            require(games[1].isObserver(spectator) && games[1].alivePlayers().size()==2,"Quick joins running server one as spectator");
            move(spectator,games[1],0);
            move(spectator,hub,3);
            require(games[3].isObserver(spectator) && games[3].alivePlayers().size() == 2, "Late observer");
            move(spectator,games[3],0);
            matchClock = games[1].matchTicks();
            RoomHost.run(games[2], games[2]::stopMatch);
        } else if (phase.equals("rooms-stop")) {
            if (games[1].config().eventNewYear) {
                require(games[1].maps().level().getWeatherData().isRaining()
                        && !games[2].maps().level().getWeatherData().isRaining(), "Independent snow after stop");
            }
            require(games[2].inLobby() && games[1].matchTicks() > matchClock, "Other match kept ticking");
            require(games[1].alivePlayers().size() == 2 && games[3].alivePlayers().size() == 2, "No cross-room elimination");
            for (var p : List.copyOf(games[2].roster())) move(p,games[2],0);
            RoomHost.run(games[1], games[1]::stopMatch);
            RoomHost.run(games[3], games[3]::stopMatch);
        } else if (phase.equals("rooms-return")) {
            require(games[1].inLobby() && games[3].inLobby(), "All back in lobbies");
            for (var game : List.of(games[1],games[3])) for (var p : List.copyOf(game.roster())) move(p,game,0);
            require(hub.roster().size() == 7, "Seven original users back in hub");
            counts(phase);
            idleClock = games[2].maps().level().getGameTime();
        } else if (phase.equals("rooms-sleep")) {
            counts(phase);
            require(games[2].maps().level().getGameTime() == idleClock, "Empty arena stopped ticking");
            var now=System.nanoTime();
            move(hub.roster().getFirst(),hub,-1);
            require(games[1].roster().size() == 1, "Instant wake on first join");
            SkyWars2.LOGGER.info("[idle-chunks] quick join including menu click took {} us",(System.nanoTime()-now)/1000);
        }
    }
}
