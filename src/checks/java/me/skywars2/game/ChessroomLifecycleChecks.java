package me.skywars2.game;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import me.skywars2.SkyWars2;
import me.skywars2.game.match.checkpoints.MatchPlayerCheckpoint;
import me.skywars2.game.skills.witch.LbcGreed;
import me.skywars2.game.world.chess.ChessPosition;
import me.skywars2.game.world.chess.Chessroom;
import me.skywars2.game.world.chess.ChessroomFairPlayChecks;
import me.skywars2.game.world.chess.fairplay.ChessFairPlay;
import me.skywars2.game.world.chess.fairplay.ChessFairPlayChecks;
import me.skywars2.game.world.terrain.LbcCunnyItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class ChessroomLifecycleChecks {
    private static final Identifier RETURNS = Identifier.parse("skywars2:chessroom_returns");
    private static final Identifier HAMMER_MODEL = Identifier.parse("lbc:banhammer3d");
    private static final Identifier FALL_SOUND = Identifier.parse("minecraft:lbcsounds.supply_fall");
    private static final long FALL_NANOS = 5_160_249_433L;
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static Scene running;

    private ChessroomLifecycleChecks() {
    }

    public static void run(GameController game) {
        require(running == null, "exclusive fixture");
        ServerLevel room = game.server().getLevel(Chessroom.LEVEL);
        require(room != null && game.chessroom().activeCount() == 0, "native Chessroom exists and is empty");
        var base = new WoolBucketChecks.Fixture(game, false);
        Scene scene;
        try {
            scene = new Scene(base, room);
        } catch (RuntimeException | Error failure) {
            closeAfterFailure(base, failure);
            throw failure;
        }
        try {
            scene.start();
            running = scene;
        } catch (RuntimeException | Error failure) {
            closeAfterFailure(scene, failure);
            throw failure;
        }
    }

    public static void tick(GameController game) {
        var scene = running;
        if (scene == null) {
            return;
        }
        try {
            require(scene.game == game, "original controller");
            if (!scene.step()) {
                return;
            }
            scene.close();
            running = null;
            SkyWars2.LOGGER.info("[check] PASS chessroom-lifecycle (Greed at entry, negotiated draw, reset cleanup, native disconnect and automatic targeted timed punishment)");
        } catch (Throwable failure) {
            running = null;
            closeAfterFailure(scene, failure);
            SkyWars2.LOGGER.error("[check] FAIL chessroom-lifecycle", failure);
        }
    }

    private static void closeAfterFailure(AutoCloseable fixture, Throwable failure) {
        try {
            fixture.close();
        } catch (Throwable cleanup) {
            failure.addSuppressed(cleanup);
        }
    }

    private enum Stage {
        WAIT_GREED, GREED_GAME, GREED_RETURN, DRAW_GAME, CANCEL_GAME, DISCONNECT_GAME, HAMMER_GAME, HAMMER_FALL
    }

    private record Arrival(ServerLevel level, Vec3 point, float health, int lives, int kills, int deaths,double blockReach,double entityReach) {
        static Arrival capture(GameController game, ServerPlayer player) {
            var profile = game.players().get(player.getUUID());
            return new Arrival(player.level(), player.position(), player.getHealth(), game.lives(player.getUUID()),
                    profile.kills, profile.deaths,player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_INTERACTION_RANGE),player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ENTITY_INTERACTION_RANGE));
        }

        void atOrigin(ServerPlayer player, String scene) {
            require(player.level() == level && player.position().distanceToSqr(point) < 1e-6,
                    scene + " returns " + player.getScoreboardName() + " to their original dimension and position");
        }

        void combatUnchanged(GameController game, ServerPlayer player, String scene) {
            var profile = game.players().get(player.getUUID());
            require(profile.kills == kills && profile.deaths == deaths,
                    scene + " keeps " + player.getScoreboardName() + " kill and death statistics");
        }

        void survived(GameController game, ServerPlayer player, String scene) {
            require(player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_INTERACTION_RANGE)==blockReach
                            &&player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ENTITY_INTERACTION_RANGE)==entityReach,
                    scene+" restores previous block/entity reach");
            atOrigin(player, scene);
            combatUnchanged(game, player, scene);
            require(player.isAlive() && player.getHealth() == health && game.lives(player.getUUID()) == lives
                            && !game.awaitingRespawn(player.getUUID()),
                    scene + " preserves " + player.getScoreboardName() + " health and lives");
        }
    }

    private static final class Scene implements AutoCloseable {
        private final GameController game;
        private final WoolBucketChecks.Fixture base;
        private final Chessroom service;
        private final ServerLevel room;
        private final ServerPlayer white;
        private final ServerPlayer other;
        private final MatchPlayerCheckpoint whiteSnapshot;
        private final MatchPlayerCheckpoint otherSnapshot;
        private final CompoundTag returnTickets;
        private final List<ServerPlayer> temporary = new ArrayList<>();
        private Stage stage;
        private int started;
        private int roomActiveAt;
        private int packetSequence;
        private ServerPlayer opponent;
        private Arrival whiteOrigin;
        private Arrival opponentOrigin;
        private Vec3 hammerAnchor;
        private long hammerStarted;
        private boolean observedFall;
        private int hammerPackets;
        private UUID hammerGame;
        private boolean closed;
        private int greedPly;
        private int greedMessages;
        private int capturePly,captureMessages;

        private Scene(WoolBucketChecks.Fixture base, ServerLevel room) {
            this.base = base;
            this.room = room;
            game = base.game;
            service = game.chessroom();
            white = base.owner;
            other = base.other;
            whiteSnapshot = new MatchPlayerCheckpoint(game, white);
            otherSnapshot = new MatchPlayerCheckpoint(game, other);
            returnTickets = game.server().getCommandStorage().get(RETURNS).copy();
        }

        private void start() {
            require(!game.developerMode() && !white.entityTags().contains("sin_greed")
                            && !other.entityTags().contains("sin_greed_have_heart"),
                    "ordinary fixture participants without preexisting Greed state");
            base.prepareParticipants();
            if (game.lives(white.getUUID()) < 2) {
                game.addRuneLives(white, 1);
            }
            white.entityTags().add("sin_greed");
            other.entityTags().add("sin_greed_have_heart");
            started = game.server().getTickCount();
            stage = Stage.WAIT_GREED;
        }

        private boolean step() {
            int now = game.server().getTickCount();
            require(now - started < 650, "bounded native lifecycle, stage " + stage);
            if (stage == Stage.WAIT_GREED) {
                if (LbcGreed.active(white)) {
                    open(other, Stage.GREED_GAME);
                }
                return false;
            }
            if (stage == Stage.HAMMER_FALL) {
                return verifyHammer();
            }
            var view = service.view(white);
            if(stage==Stage.GREED_RETURN){
                if(view==null)finishGreedReturn();
                return false;
            }
            require(view != null, "party remains registered in " + stage);
            if (!view.phase().equals("ACTIVE")) {
                return false;
            }
            if(view.animating())return false;
            if (roomActiveAt == -1) {
                roomActiveAt = now;
            }
            if (now - roomActiveAt < 3) {
                return false;
            }
            require(white.level() == room && opponent.level() == room && view.black().equals(opponent.getUUID()),
                    "native bodies enter the same recorded party in " + stage);
            require(white.hasEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION)
                            && opponent.hasEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION),
                    "night vision remains active throughout lifecycle stage " + stage);
            base.client.acknowledge();
            if (opponent == other) {
                base.audience.acknowledge();
            }
            switch (stage) {
                case GREED_GAME -> finishGreedGame();
                case DRAW_GAME -> acceptDraw();
                case CANCEL_GAME -> cancelParty();
                case DISCONNECT_GAME -> disconnectOpponent();
                case HAMMER_GAME -> startHammer();
                default -> throw new IllegalStateException("Unexpected Chessroom stage " + stage);
            }
            return false;
        }

        private void open(ServerPlayer nextOpponent, Stage nextStage) {
            require(service.activeCount() == 0 && white.level() == base.level && nextOpponent.level() == base.level,
                    "prior party closed before starting " + nextStage);
            opponent = nextOpponent;
            whiteOrigin = Arrival.capture(game, white);
            opponentOrigin = Arrival.capture(game, opponent);
            var held = new ItemStack(LbcCunnyItems.SLABS.get(14), 2);
            white.setItemInHand(HAND, held);
            require(white.gameMode.useItem(white, base.level, held, HAND).consumesAction() && held.getCount() == 1,
                    "actual Cunny use starts " + nextStage + " and spends one item");
            var view = service.view(white);
            require(view != null && view.phase().equals("PREPARING") && view.black().equals(opponent.getUUID()),
                    "native admission picks the intended closest participant for " + nextStage);
            stage = nextStage;
            roomActiveAt = -1;
        }

        private void finishGreedGame() {
            require(white.entityTags().contains("sin_greed") && !LbcGreed.active(white),
                    "ordinary Greed effects tick down while its owner is on the board");
            if(greedPly==0)greedMessages=base.client.packets().size();
            switch(greedPly++){
                case 0 -> move(white,"f2","f3");
                case 1 -> move(other,"e7","e5");
                case 2 -> move(white,"g2","g4");
                case 3 -> {move(other,"d8","h4");stage=Stage.GREED_RETURN;}
                default -> throw new IllegalStateException("Unexpected Greed game ply");
            }
        }

        private void finishGreedReturn(){
            bothReturned("Greed checkmate");
            require(LbcGreed.active(white)
                            && received(base.client, greedMessages, "skywars2.chessroom.greed_spared"),
                    "previously active Greed is restored at return and prevents the mate death");
            white.entityTags().remove("sin_greed");
            other.entityTags().remove("sin_greed_have_heart");
            game.items().witchPassives().forget(white);
            white.entityTags().remove("sin_greed_active");
            white.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.HEALTH_BOOST, 600, 1));
            white.setHealth(white.getMaxHealth());
            white.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.ABSORPTION, 600, 1));
            white.setAbsorptionAmount(3.5F);
            white.fallDistance = 7.25;
            open(other, Stage.DRAW_GAME);
        }

        private void acceptDraw() {
            if(capturePly==0)captureMessages=base.client.packets().size();
            String[] moves={"e2e4","a7a6","e4e5","d7d5","e5d6","a6a5","d6e7"};
            if(capturePly<moves.length){var uci=moves[capturePly];move(capturePly%2==0?white:other,uci.substring(0,2),uci.substring(2));capturePly++;return;}
            require(base.client.packets().subList(captureMessages,base.client.packets().size()).stream()
                            .filter(ClientboundSoundPacket.class::isInstance).map(ClientboundSoundPacket.class::cast)
                            .filter(p->p.getSound().value().location().toString().equals("skywars2:chess.capture")).count()==2,
                    "en passant and ordinary capture each emit exactly one distinct landing sound");
            int blackMessages = base.audience.packets().size();
            command(white, "skywars chess draw");
            require(service.view(white) != null
                            && received(base.audience, blackMessages, "skywars2.chessroom.draw_offer"),
                    "registered player's draw command offers the draw to the opponent");
            command(white, "skywars chess draw");
            require(service.view(white) != null, "offering a draw twice cannot accept it");
            command(other, "skywars chess draw");
            bothReturned("negotiated draw");
            require(white.getAbsorptionAmount() == 3.5F && white.fallDistance == 7.25,
                    "draw preserves a partially spent absorption shield and accumulated fall distance");
            white.removeEffect(net.minecraft.world.effect.MobEffects.ABSORPTION);
            white.removeEffect(net.minecraft.world.effect.MobEffects.HEALTH_BOOST);
            white.fallDistance = 0;
            open(other, Stage.CANCEL_GAME);
        }

        private void cancelParty() {
            floorPacket(white, "e2");
            require(!service.view(white).highlighted().isEmpty(), "reset starts with real board highlights");
            service.cancelAll();
            bothReturned("coordinator cancellation");
            var fake = createTemporary();
            open(fake, Stage.DISCONNECT_GAME);
        }

        private void disconnectOpponent() {
            int messages = base.client.packets().size();
            var disconnected = opponent;
            UUID id = disconnected.getUUID();
            disconnected.connection.onDisconnect(new DisconnectionDetails(Component.literal("Chessroom fixture disconnect")));
            require(game.server().getPlayerList().getPlayer(id) == null, "actual listener removes the opponent");
            whiteOrigin.survived(game, white, "opponent disconnect");
            opponentOrigin.combatUnchanged(game, disconnected, "opponent disconnect");
            require(received(base.client, messages, "skywars2.chessroom.opponent_left")
                            && !game.server().getCommandStorage().get(RETURNS).getCompoundOrEmpty(id.toString()).isEmpty(),
                    "survivor sees departure and offline opponent retains a durable return ticket");
            assertClean();

            var rejoined = CarpetBotChecks.connect(game, disconnected.getScoreboardName(), base.level, white.clientInformation());
            temporary.add(rejoined);
            require(rejoined.level() != room
                            && game.server().getCommandStorage().get(RETURNS).getCompoundOrEmpty(id.toString()).isEmpty(),
                    "native rejoin resolves the offline return ticket and cannot strand the opponent");
            disconnectOwned(rejoined);
            var fake = createTemporary();
            open(fake, Stage.HAMMER_GAME);
        }

        private void startHammer() {
            hammerAnchor = opponent.position();
            hammerPackets = base.client.packets().size();
            hammerStarted = System.nanoTime();
            hammerGame = service.view(white).id();
            var high = ChessFairPlayChecks.highSuspicionEvidence();
            ChessroomFairPlayChecks.deliver(service, UUID.randomUUID(), opponent.getUUID(), high);
            ChessroomFairPlayChecks.deliver(service, hammerGame, UUID.randomUUID(), high);
            ChessroomFairPlayChecks.deliver(service, hammerGame, opponent.getUUID(),
                    new ChessFairPlay.Assessment(ChessFairPlay.Status.REVIEW, "native review fixture", high.gameEvidence(), high.evidence()));
            ChessroomFairPlayChecks.deliver(service, hammerGame, opponent.getUUID(),
                    new ChessFairPlay.Assessment(ChessFairPlay.Status.CANCELLED, "native cancelled fixture", high.gameEvidence(), high.evidence()));
            require(service.view(white).phase().equals("ACTIVE"),
                    "review, cancelled results, wrong player and stale game never start a punishment");
            ChessroomFairPlayChecks.deliver(service, hammerGame, opponent.getUUID(), high);
            ChessroomFairPlayChecks.deliver(service, hammerGame, white.getUUID(), high);
            var view = service.view(white);
            require(view != null && view.phase().equals("PUNISHING") && hammer().getY() == 15,
                    "high worker verdict automatically starts one falling native hammer without an OP command");
            require(base.client.packets().subList(hammerPackets, base.client.packets().size()).stream()
                            .filter(ClientboundSoundPacket.class::isInstance)
                            .map(ClientboundSoundPacket.class::cast)
                            .filter(sound -> sound.getSound().value().location().equals(FALL_SOUND)).count() == 1,
                    "one original minimum-duration fall sound is sent to the board");
            var red = new DustParticleOptions(0xff0000, 2);
            require(particles(200).stream().anyMatch(packet -> packet.particle() instanceof DustParticleOptions dust
                            && dust.getColor().equals(red.getColor()) && dust.getScale() == red.getScale()),
                    "original 200 red particles appear at the targeted opponent");
            stage = Stage.HAMMER_FALL;
        }

        private boolean verifyHammer() {
            var view = service.view(white);
            if (view != null) {
                require(view.phase().equals("PUNISHING") && online(opponent) && online(white),
                        "both bodies stay connected while the hammer falls");
                var display = hammer();
                require(display.getX() == hammerAnchor.x && display.getZ() == hammerAnchor.z
                                && white.isAlive() && !white.isNoGravity() && opponent.isNoGravity(),
                        "hammer and stationary hold target only the adjudicated player");
                observedFall |= display.getY() < 14.75 && display.getY() > 3.25;
                return false;
            }
            if (online(opponent)) {
                return false;
            }
            require(observedFall && System.nanoTime() - hammerStarted >= FALL_NANOS,
                    "kick follows visible native descent and the full 5.160-second source interval");
            whiteOrigin.survived(game, white, "administrative punishment");
            opponentOrigin.combatUnchanged(game, opponent, "administrative punishment");
            require(online(white) && online(other) && opponent.isRemoved(), "only the adjudicated body is kicked");
            ChessroomFairPlayChecks.deliver(service, hammerGame, white.getUUID(), ChessFairPlayChecks.highSuspicionEvidence());
            require(service.activeCount() == 0 && online(white), "late verdict after closure cannot punish the survivor");
            require(particles(1000).stream().anyMatch(packet -> packet.particle().getType() == ParticleTypes.FLASH)
                            && particles(1000).stream().anyMatch(packet -> packet.particle().getType() == ParticleTypes.EXPLOSION),
                    "impact publishes the original thousand flash and thousand explosion particles");
            assertClean();
            return true;
        }

        private Display.ItemDisplay hammer() {
            Display.ItemDisplay found = null;
            for (var entity : room.getAllEntities()) {
                if (entity instanceof Display.ItemDisplay display && !display.isRemoved()
                        && HAMMER_MODEL.equals(display.getItemStack().get(DataComponents.ITEM_MODEL))) {
                    require(found == null, "only one administrative hammer display");
                    found = display;
                }
            }
            require(found != null, "native administrative hammer display exists");
            return found;
        }

        private List<ClientboundLevelParticlesPacket> particles(int count) {
            var packets = base.client.packets();
            return packets.subList(hammerPackets, packets.size()).stream()
                    .filter(ClientboundLevelParticlesPacket.class::isInstance)
                    .map(ClientboundLevelParticlesPacket.class::cast)
                    .filter(packet -> packet.count() == count && packet.y() == 1
                            && packet.x() == hammerAnchor.x && packet.z() == hammerAnchor.z)
                    .toList();
        }

        private ServerPlayer createTemporary() {
            String name = "ChessLife" + UUID.randomUUID().toString().substring(0, 6);
            ServerPlayer player = CarpetBotChecks.connect(game, name, base.level, white.clientInformation());
            temporary.add(player);
            require(game.returnFromGameModeCommand(player, GameType.SURVIVAL), "disposable native body enrolls in the real match");
            player.setGameMode(GameType.SURVIVAL);
            player.getInventory().clearContent();
            player.removeAllEffects();
            var at = white.position().add(4, 0, 0);
            require(player.teleportTo(base.level, at.x, at.y, at.z, Set.of(), 0, 0, true), "disposable body moves nearest to White");
            player.setNoGravity(true);
            player.setDeltaMovement(Vec3.ZERO);
            player.hasChangedDimension();
            require(game.allowDamage(player) && online(other), "disposable and regular opponents are eligible");
            return player;
        }

        private boolean online(ServerPlayer player) {
            return game.server().getPlayerList().getPlayer(player.getUUID()) == player;
        }

        private void disconnectOwned(ServerPlayer player) {
            if (online(player)) {
                game.items().indirectKills().clear(player);
                player.connection.onDisconnect(new DisconnectionDetails(Component.literal("Chessroom lifecycle fixture cleanup")));
            }
            require(!online(player), "disposable body is offline after cleanup");
        }

        private void bothReturned(String match) {
            whiteOrigin.survived(game, white, match);
            opponentOrigin.survived(game, opponent, match);
            require(!white.hasEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION)
                            && !opponent.hasEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION),
                    match + " removes temporary room night vision");
            assertClean();
        }

        private void assertClean() {
            require(service.activeCount() == 0 && service.view(white) == null && service.view(opponent) == null,
                    "completed party released both participants");
            for (var entity : room.getAllEntities()) {
                require(entity.isRemoved() || (!entity.entityTags().contains("skywars2.chess.piece")
                                && !entity.entityTags().contains("skywars2.chess.selection")
                                && (!(entity instanceof Display.ItemDisplay display)
                                || !HAMMER_MODEL.equals(display.getItemStack().get(DataComponents.ITEM_MODEL)))),
                        "finished board left no native piece, hitbox or hammer");
            }
        }

        private void command(ServerPlayer player, String command) {
            game.server().getCommands().performPrefixedCommand(player.createCommandSourceStack(), command);
        }

        private void move(ServerPlayer player, String from, String to) {
            floorPacket(player, from);
            require(service.view(player).selected() == ChessPosition.parseSquare(from), "native packet selects " + from);
            floorPacket(player, to);
        }

        private void floorPacket(ServerPlayer player, String name) {
            int square = ChessPosition.parseSquare(name);
            int board = service.view(player).room();
            var block = new BlockPos(board % 1024 * 22 + 3 + square % 8 * 2, 0, board / 1024 * 22 + 3 + square / 8 * 2);
            require(player.teleportTo(room, block.getX() + .5, 1, block.getZ() + .5, Set.of(), 0, 0, true),
                    "stand within actual block packet reach");
            (player == white ? base.client : base.audience).acknowledge();
            var hit = new BlockHitResult(Vec3.atCenterOf(block).add(0, .5, 0), Direction.UP, block, false);
            player.connection.handleUseItemOn(new ServerboundUseItemOnPacket(HAND, hit, ++packetSequence));
            player.connection.handleClientTickEnd(ServerboundClientTickEndPacket.INSTANCE);
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }
            closed = true;
            boolean whiteDied = white.isDeadOrDying();
            boolean otherDied = other.isDeadOrDying();
            Throwable failure = null;
            for (Runnable action : List.<Runnable>of(service::cancelAll, this::retireTemporaryBodies,
                    () -> game.server().getCommandStorage().set(RETURNS, returnTickets.copy()),
                    () -> game.items().witchPassives().forget(white), base::close,
                    () -> restoreBodies(whiteDied, otherDied))) {
                try {
                    action.run();
                } catch (Throwable cleanup) {
                    if (failure == null) {
                        failure = cleanup;
                    } else {
                        failure.addSuppressed(cleanup);
                    }
                }
            }
            if (failure != null) {
                throw new IllegalStateException("Chessroom lifecycle fixture restoration", failure);
            }
        }

        private void retireTemporaryBodies() {
            for (ServerPlayer player : temporary) {
                disconnectOwned(player);
                if (!player.isRemoved()) {
                    player.discard();
                }
            }
        }

        private void restoreBodies(boolean whiteDied, boolean otherDied) {
            var ticks = game.server().tickRateManager();
            boolean frozen = ticks.isFrozen();
            ticks.setFrozen(true);
            try {
                if (whiteDied) {
                    white.setHealth(0);
                }
                whiteSnapshot.restoreFrozen();
                if (otherDied) {
                    other.setHealth(0);
                }
                otherSnapshot.restoreFrozen();
            } finally {
                ticks.setFrozen(frozen);
            }
        }
    }

    private static boolean received(RegenerationBeltChecks.ScheduledClient client, int start, String key) {
        var packets = client.packets();
        return packets.subList(start, packets.size()).stream()
                .filter(ClientboundSystemChatPacket.class::isInstance)
                .map(ClientboundSystemChatPacket.class::cast)
                .anyMatch(packet -> packet.content().getContents() instanceof TranslatableContents text && text.getKey().equals(key));
    }

    private static void require(boolean passed, String message) {
        if (!passed) {
            throw new IllegalStateException("Chessroom lifecycle: " + message);
        }
    }
}
