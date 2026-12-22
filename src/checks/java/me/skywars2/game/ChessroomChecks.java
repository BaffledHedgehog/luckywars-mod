package me.skywars2.game;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import me.skywars2.SkyWars2;
import me.skywars2.game.entities.LbcDimensionItems;
import me.skywars2.game.match.checkpoints.MatchPlayerCheckpoint;
import me.skywars2.game.world.chess.ChessPosition;
import me.skywars2.game.world.chess.ChessPosition.Move;
import me.skywars2.game.world.chess.ChessPosition.Side;
import me.skywars2.game.world.chess.Chessroom;
import me.skywars2.game.world.terrain.LbcCunnyItems;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class ChessroomChecks {
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final String PIECE = "skywars2.chess.piece";
    private static final String SQUARE = "skywars2.chess.square.";
    private static Scene running;

    private ChessroomChecks() {
    }

    public static void run(GameController game) {
        require(running == null, "exclusive fixture");
        var room = game.server().getLevel(Chessroom.LEVEL);
        require(room != null, "native Chessroom dimension loaded");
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

    private static void closeAfterFailure(AutoCloseable fixture, Throwable failure) {
        try {
            fixture.close();
        } catch (Throwable cleanup) {
            failure.addSuppressed(cleanup);
        }
    }

    public static void tick(GameController game) {
        var scene = running;
        if (scene == null) {
            return;
        }
        try {
            require(scene.game == game, "fixture uses the original game controller");
            if (!scene.step()) {
                return;
            }
            scene.close();
            running = null;
            SkyWars2.LOGGER.info("[check] PASS chessroom (native item, room geometry and light, protected Fabric interactions, Fool's mate and attributed death)");
        } catch (Throwable failure) {
            running = null;
            closeAfterFailure(scene, failure);
            SkyWars2.LOGGER.error("[check] FAIL chessroom", failure);
        }
    }

    private static final class Scene implements AutoCloseable {
        private final GameController game;
        private final WoolBucketChecks.Fixture base;
        private final Chessroom service;
        private final ServerLevel room;
        private final ServerPlayer white;
        private final ServerPlayer black;
        private final MatchPlayerCheckpoint whiteSnapshot;
        private final MatchPlayerCheckpoint blackSnapshot;
        private Vec3 whiteHome;
        private Vec3 blackHome;
        private int started;
        private int inputSequence;
        private int originX;
        private int originZ;
        private int whiteLives;
        private int whiteDeaths;
        private int blackKills;
        private double blackHealth;
        private boolean roomTicked;
        private boolean played;
        private boolean closed;
        private int movesPlayed;
        private String movingSquare;
        private int movePackets;
        private double jumpPeak;
        private double expectedJump;

        private Scene(WoolBucketChecks.Fixture base, ServerLevel room) {
            this.base = base;
            this.room = room;
            game = base.game;
            service = game.chessroom();
            white = base.owner;
            black = base.other;
            whiteSnapshot = new MatchPlayerCheckpoint(game, white);
            blackSnapshot = new MatchPlayerCheckpoint(game, black);
        }

        private void start() {
            require(!game.developerMode(), "ordinary match credits native death and kill counts");
            require(service.view(white) == null && service.view(black) == null, "players start without a chess session");
            base.prepareParticipants();
            black.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_INTERACTION_RANGE).setBaseValue(7);
            black.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_INTERACTION_RANGE).addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(
                    net.minecraft.resources.Identifier.parse("skywars2:chess_test_transient_reach"),2,net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
            black.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ENTITY_INTERACTION_RANGE).setBaseValue(6);
            black.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ENTITY_INTERACTION_RANGE).addPermanentModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(
                    net.minecraft.resources.Identifier.parse("skywars2:chess_test_permanent_reach"),.5,net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            require(!white.hasEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION), "White begins without room vision");
            black.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION, 1200, 1));
            var scoreboard = game.server().getScoreboard();
            var team = scoreboard.addPlayerTeam("chessroom_check");
            scoreboard.addPlayerToTeam(white.getScoreboardName(), team);
            scoreboard.addPlayerToTeam(black.getScoreboardName(), team);
            var held = new ItemStack(LbcCunnyItems.SLABS.get(14), 2);
            require(LbcCunnyItems.variant(held) == 14, "registered Cunny 14 prototype");
            white.setItemInHand(HAND, held);
            white.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.STICK, 3));

            base.move(black, base.home.add(17, 0, 0));
            require(!white.gameMode.useItem(white, base.level, held, HAND).consumesAction()
                            && held.getCount() == 2 && service.view(white) == null,
                    "an opponent outside sixteen blocks cannot start or spend the item");
            base.move(black, base.home.add(12, 0, 0));
            whiteHome = white.position();
            blackHome = black.position();
            if (game.lives(white.getUUID()) < 2) {
                game.addRuneLives(white, 1);
            }
            whiteLives = game.lives(white.getUUID());
            whiteDeaths = game.players().get(white.getUUID()).deaths;
            blackKills = game.players().get(black.getUUID()).kills;
            blackHealth = black.getHealth();

            require(white.gameMode.useItem(white, base.level, held, HAND).consumesAction(),
                    "real native Cunny use admits the nearby same-team player");
            require(white.getMainHandItem().getCount() == 1
                            && white.getOffhandItem().is(Items.STICK) && white.getOffhandItem().getCount() == 3,
                    "exactly one used-hand item is spent");
            var view = service.view(white);
            require(view != null && service.view(black) != null && view.phase().equals("PREPARING"),
                    "both players reserve one pending board before the room loads");
            require(white.level() == base.level && black.level() == base.level,
                    "players stay in the match world during preparation");
            require(!service.begin(white) && !service.begin(black), "pending players cannot start another board");
            started = game.server().getTickCount();
        }

        private boolean step() {
            require(game.server().getTickCount() - started < 400, "bounded native preparation and completion");
            var view = service.view(white);
            if (!played) {
                require(view != null, "chess session remains registered while starting");
                if (!view.phase().equals("ACTIVE")) {
                    return false;
                }
                base.client.acknowledge();
                base.audience.acknowledge();
                if (!roomTicked) {
                    roomTicked = true;
                    return false;
                }
                require(white.level() == room && black.level() == room && LbcDimensionItems.chessroom(room),
                        "both native player bodies enter the Chessroom dimension");
                originX = Math.floorDiv(white.getBlockX(), 22) * 22;
                originZ = Math.floorDiv(white.getBlockZ(), 22) * 22;
                BlockPos roof = floor("d4").above(15);
                if (room.getBrightness(LightLayer.BLOCK, roof.below()) < 14) {
                    return false;
                }
                verifyRoom(view);
                verifyRemoteInput();
                verifyPacketAirInput();
                protections();
                playFoolsMate();
                played = true;
                return false;
            }
            if (view != null || service.view(black) != null) {
                if (view != null && view.animating()) {
                    if(movesPlayed==4)require(room.getBlockState(floor("e1")).is(Blocks.DYED_TERRACOTTA.pick(net.minecraft.world.item.DyeColor.RED)),"checkmate marks threatened king during final move");
                    var display = actors(Display.ItemDisplay.class).get(square(movingSquare));
                    require(display != null, "moving piece remains visible until landing");
                    jumpPeak = Math.max(jumpPeak, display.getY() - 1);
                    require(display.getY() >= 1 && display.getY() <= 1 + expectedJump + 1e-5,
                            "native jump stays within its model-relative parabola");
                    require(moveSounds() == 0, "move sound is not emitted during flight");
                    return false;
                }
                verifyLanding();
                if (movesPlayed == 1) { play(black, "e7", "e5"); trackMove("e5"); }
                else if (movesPlayed == 2) { play(white, "g2", "g4"); trackMove("g4"); }
                else if (movesPlayed == 3) { play(black, "d8", "h4"); trackMove("h4"); }
                else throw new IllegalStateException("Terminal chess party failed to return after landing");
                return false;
            }
            verifyLanding();
            require(white.level() == base.level && black.level() == base.level
                            && white.position().distanceToSqr(whiteHome) < 1e-6
                            && black.position().distanceToSqr(blackHome) < 1e-6,
                    "both native bodies return to their exact pre-duel positions");
            require(white.isDeadOrDying() && game.awaitingRespawn(white.getUUID())
                            && game.lives(white.getUUID()) == whiteLives - 1
                            && game.players().get(white.getUUID()).deaths == whiteDeaths + 1
                            && game.players().get(black.getUUID()).kills == blackKills + 1,
                    "checkmate causes a real loser death and exactly one credited winner kill");
            require(black.isAlive() && black.getHealth() == blackHealth, "winner survives unharmed");
            var blockReach=black.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_INTERACTION_RANGE);
            var entityReach=black.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ENTITY_INTERACTION_RANGE);
            require(blockReach.getBaseValue()==7&&blockReach.getValue()==9&&blockReach.getPermanentModifiers().isEmpty()
                            &&entityReach.getBaseValue()==6&&entityReach.getValue()==9&&entityReach.getPermanentModifiers().size()==1,
                    "winner restores exact reach bases and permanent/transient modifier lifetimes");
            require(base.client.packets().stream().filter(ClientboundSoundPacket.class::isInstance).map(ClientboundSoundPacket.class::cast)
                            .filter(p->p.getSound().value().location().toString().equals("skywars2:chess.check")).count()==1,
                    "check sound plays exactly once on final landing");
            var originalVision = black.getEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION);
            require(originalVision != null && originalVision.getAmplifier() == 1
                            && !originalVision.isInfiniteDuration() && originalVision.getDuration() <= 1200,
                    "winner's original finite vision is restored rather than retaining the room effect");
            require(base.client.packets().stream().filter(net.minecraft.network.protocol.game.ClientboundStopSoundPacket.class::isInstance)
                            .map(net.minecraft.network.protocol.game.ClientboundStopSoundPacket.class::cast)
                            .anyMatch(p -> net.minecraft.resources.Identifier.parse("skywars2:chess.ambience").equals(p.getName())),
                    "completed native party stops participant music");
            require(actors(Interaction.class).isEmpty() && actors(Display.ItemDisplay.class).isEmpty(),
                    "concluded board removed all native piece displays and hitboxes");
            me.skywars2.game.world.chess.ChessBoardUiChecks.run(room,Math.floorDiv(originZ,22)*1024+Math.floorDiv(originX,22));
            return true;
        }

        private void verifyRoom(Chessroom.View view) {
            for (var player : java.util.List.of(white, black)) {
                for(var type:java.util.List.of(net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_INTERACTION_RANGE,net.minecraft.world.entity.ai.attributes.Attributes.ENTITY_INTERACTION_RANGE))
                    require(player.getAttribute(type).getBaseValue()==100&&player.getAttributeValue(type)==64,"room sets requested base100 with native64 cap");
                var vision = player.getEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION);
                require(vision != null && vision.isInfiniteDuration() && vision.getAmplifier() == 0
                                && !vision.isVisible() && !vision.showIcon(), "room maintains hidden night vision I for both participants");
            }
            require(base.client.packets().stream().filter(ClientboundSoundPacket.class::isInstance)
                            .map(ClientboundSoundPacket.class::cast)
                            .filter(p -> p.getSound().value().location().toString().equals("skywars2:chess.ambience")).count() == 1,
                    "native party starts exactly one stereo ambience stream for White");
            var otherView = service.view(black);
            require(otherView != null && Objects.equals(view.id(), otherView.id()) && view.room() == otherView.room()
                            && Objects.equals(view.white(), white.getUUID()) && Objects.equals(view.black(), black.getUUID()),
                    "both players see one board with the item user as White");
            require(inRoom(black), "both players occupy the same twenty by twenty room");
            require(view.position().toFen().equals(ChessPosition.initial().toFen()), "complete initial position");
            require(room.getMinY() == 0 && room.getMaxY() == 15 && room.getHeight() == 16,
                    "native dimension has exactly sixteen buildable blocks");
            require(room.dimensionType().ambientLight() == 1.0F && !room.dimensionType().hasSkyLight(),
                    "full ambient light in the enclosed native dimension");
            require(room.getChunkAt(floor("a1")).getSections().length == 1
                            && room.getChunkAt(floor("h8")).getSections().length == 1,
                    "native room chunks each have one section");

            for (int square = 0; square < 64; square++) {
                BlockPos start = floor(square);
                var color = ((square % 8 + square / 8) % 2 == 0) ? Blocks.DYED_TERRACOTTA.pick(net.minecraft.world.item.DyeColor.BLACK) : Blocks.DYED_TERRACOTTA.pick(net.minecraft.world.item.DyeColor.WHITE);
                require(room.getBlockState(start).is(color) && room.getBlockState(start.east()).is(color)
                                && room.getBlockState(start.south()).is(color) && room.getBlockState(start.east().south()).is(color),
                        "two by two checker geometry at " + ChessPosition.squareName(square));
            }
            require(room.getBlockState(new BlockPos(originX + 1, 0, originZ + 1)).is(Blocks.DYED_TERRACOTTA.pick(net.minecraft.world.item.DyeColor.LIGHT_GRAY))
                            && room.getBlockState(new BlockPos(originX + 20, 1, originZ + 20)).isAir()
                            && room.getBlockState(new BlockPos(originX, 7, originZ + 10)).is(Blocks.DYED_TERRACOTTA.pick(net.minecraft.world.item.DyeColor.GRAY))
                            && room.getBlockState(new BlockPos(originX + 21, 7, originZ + 10)).is(Blocks.DYED_TERRACOTTA.pick(net.minecraft.world.item.DyeColor.GRAY))
                            && room.getBlockState(floor("d4").above(15)).is(Blocks.GLOWSTONE),
                    "enclosed twenty-block room has its border and luminous roof");

            var hitboxes = actors(Interaction.class);
            var displays = actors(Display.ItemDisplay.class);
            require(hitboxes.size() == 32 && displays.size() == 32, "32 native piece figures and 32 associated hitboxes");
            for (int square = 0; square < 64; square++) {
                boolean occupied = view.position().piece(square) != null;
                require(hitboxes.containsKey(square) == occupied && displays.containsKey(square) == occupied,
                        "native piece and hitbox correspond to occupied square " + ChessPosition.squareName(square));
            }
        }

        private void verifyRemoteInput(){
            var hitbox=actors(Interaction.class).get(square("h2"));
            require(white.distanceToSqr(hitbox)>36,"remote selection starts beyond ordinary entity reach");
            var connection=listener(white);connection.handleClientTickEnd(ServerboundClientTickEndPacket.INSTANCE);
            connection.handleInteract(new ServerboundInteractPacket(hitbox.getId(),HAND,new Vec3(0,.5,0),false));
            require(service.view(white).selected()==square("h2"),"native distant entity packet selects figure without walking");
            connection.handleClientTickEnd(ServerboundClientTickEndPacket.INSTANCE);
            connection.handleUseItemOn(new ServerboundUseItemOnPacket(HAND,floorHit(floor("h2")),++inputSequence));
            require(service.view(white).selected()==-1,"native distant floor packet deselects without walking");
            connection.handleClientTickEnd(ServerboundClientTickEndPacket.INSTANCE);
        }

        private void protections() {
            var stone = new ItemStack(Items.STONE, 2);
            white.setItemInHand(HAND, stone);
            standBy(white, "a4", -90);
            BlockPos wall = new BlockPos(originX, 1, originZ + 10);
            require(white.gameMode() == GameType.ADVENTURE && black.gameMode() == GameType.ADVENTURE,
                    "both players use native Adventure mode while on the board");
            require(UseItemCallback.EVENT.invoker().interact(white, room, HAND) != InteractionResult.PASS
                            && stone.getCount() == 2,
                    "native UseItem callback intercepts ordinary held items in the room");
            require(AttackBlockCallback.EVENT.invoker().interact(white, room, HAND, wall, Direction.EAST) == InteractionResult.FAIL,
                    "native AttackBlock callback protects the room");
            var wallHit = new BlockHitResult(Vec3.atCenterOf(wall).add(.5, 0, 0), Direction.EAST, wall, false);
            require(UseBlockCallback.EVENT.invoker().interact(white, room, HAND, wallHit) != InteractionResult.PASS
                            && stone.getCount() == 2 && room.getBlockState(wall.east()).isAir(),
                    "native UseBlock callback cannot place held blocks");
            require(AttackEntityCallback.EVENT.invoker().interact(white, room, HAND, black, null) == InteractionResult.FAIL,
                    "native AttackEntity callback blocks player attacks");
            float health = white.getHealth();
            require(!white.hurtServer(room, white.damageSources().generic(), 4) && white.getHealth() == health,
                    "native damage leaves the Chessroom participant unharmed");
            white.setItemInHand(HAND, ItemStack.EMPTY);
            white.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        }

        private void verifyPacketAirInput() {
            var held = new ItemStack(Items.STICK, 2);
            white.setItemInHand(HAND, held);
            standBy(white, "f2", 90);
            airPacket(white);
            selected("f2", "f3", "f4");
            listener(white).handleClientTickEnd(ServerboundClientTickEndPacket.INSTANCE);

            // The unmodded client can send an air-use fallback after its own use-on prediction.
            var target = floor("f2");
            listener(white).handleUseItemOn(new ServerboundUseItemOnPacket(HAND, floorHit(target), ++inputSequence));
            require(service.view(white).selected() == -1, "actual use-on packet toggles selection off");
            airPacket(white);
            require(service.view(white).selected() == -1 && service.view(white).highlighted().isEmpty(),
                    "air-use fallback from the same press does not toggle the piece again");
            listener(white).handleClientTickEnd(ServerboundClientTickEndPacket.INSTANCE);
            require(white.getMainHandItem().getCount() == 2, "native chess use packets do not debit held items");
        }

        private void playFoolsMate() {
            piecePacket(white, "f2");
            selected("f2", "f3", "f4");
            require(clickPiece(white, "e2").consumesAction(), "native piece callback reselects another pawn");
            selected("e2", "e3", "e4");
            require(clickBlock(white, "e2").consumesAction(), "native floor callback cancels the selected square");
            require(service.view(white).selected() == -1 && service.view(white).highlighted().isEmpty(),
                    "cancellation clears selection and highlights");
            require(clickPiece(white, "f2").consumesAction(), "native piece callback selects again after cancellation");
            clickPiece(black, "f2");
            clickBlock(black, "f3");
            selected("f2", "f3", "f4");
            require(service.view(white).position().moveHistory().isEmpty(),
                    "other player's attempts cannot apply White's highlighted move");

            place(white, "f2f3");
            require(service.view(white).position().sideToMove() == Side.BLACK, "accepted move changes turn to Black");
            require(!actors(Interaction.class).containsKey(square("f2")) && actors(Interaction.class).containsKey(square("f3")),
                    "native piece hitbox moves to the newly occupied square");
            trackMove("f3");
        }

        private void trackMove(String squareName) {
            movingSquare = squareName;
            movePackets = base.client.packets().size();
            jumpPeak = 0;
            expectedJump = actors(Interaction.class).get(square(squareName)).getBbHeight() * 1.5;
            movesPlayed++;
            require(service.view(white).animating(), "accepted move starts native animation");
        }

        private long moveSounds() {
            return base.client.packets().subList(movePackets, base.client.packets().size()).stream()
                    .filter(ClientboundSoundPacket.class::isInstance).map(ClientboundSoundPacket.class::cast)
                    .filter(packet -> packet.getSound().value().location().toString().equals("skywars2:chess.move")).count();
        }

        private void verifyLanding() {
            require(Math.abs(jumpPeak - expectedJump) < 1e-5,
                    "native figure reaches exactly 1.5 times its model height above the board");
            require(moveSounds() == 1, "exactly one custom move sound is emitted on landing");
            var display = actors(Display.ItemDisplay.class).get(square(movingSquare));
            if (display != null) require(display.position().distanceToSqr(new Vec3(floor(movingSquare).getX() + 1,
                    1, floor(movingSquare).getZ() + 1)) < 1e-6, "figure lands exactly at square center");
        }

        private void play(ServerPlayer player, String from, String to) {
            require(clickPiece(player, from).consumesAction(), "native selection " + from);
            place(player, from + to);
        }

        private void place(ServerPlayer player, String uci) {
            blockPacket(player, uci.substring(2));
            var view = service.view(white);
            if (view != null) {
                var history = view.position().moveHistory();
                require(!history.isEmpty() && history.getLast().equals(Move.parseUci(uci)),
                        "native move updates the canonical position " + uci);
            }
        }

        private void selected(String from, String one, String two) {
            var view = service.view(white);
            require(view.selected() == square(from) && view.highlighted().equals(Set.of(square(one), square(two))),
                    "selection publishes only its legal destinations for " + from
                            + " (selected=" + view.selected() + ", highlighted=" + view.highlighted() + ")");
        }

        private InteractionResult clickPiece(ServerPlayer player, String name) {
            var hitbox = actors(Interaction.class).get(square(name));
            require(hitbox != null, "native hitbox exists at " + name);
            standBy(player, name);
            return UseEntityCallback.EVENT.invoker().interact(player, room, HAND, hitbox, null);
        }

        private InteractionResult clickBlock(ServerPlayer player, String name) {
            BlockPos target = floor(name);
            standBy(player, name);
            return UseBlockCallback.EVENT.invoker().interact(player, room, HAND, floorHit(target));
        }

        private void piecePacket(ServerPlayer player, String name) {
            var hitbox = actors(Interaction.class).get(square(name));
            require(hitbox != null, "native hitbox exists at " + name);
            standBy(player, name);
            var connection = listener(player);
            connection.handleClientTickEnd(ServerboundClientTickEndPacket.INSTANCE);
            require(connection.hasClientLoaded() && !player.isChangingDimension(), "native entity packet listener ready");
            require(room.getEntityOrPart(hitbox.getId()) == hitbox,
                    "native entity packet resolves the hitbox through the world index for " + name);
            require(room.getWorldBorder().isWithinBounds(hitbox.blockPosition())
                            && player.isWithinEntityInteractionRange(hitbox.getBoundingBox(), 3.0),
                    "native hitbox meets border and range checks for " + name + " (player " + player.position()
                            + ", hitbox " + hitbox.getBoundingBox() + ")");
            var before = service.view(player);
            require(before.selected() == -1, "entity packet starts from neutral selection (selected="
                    + before.selected() + ", highlighted=" + before.highlighted() + ")");
            connection.handleInteract(new ServerboundInteractPacket(hitbox.getId(), HAND, new Vec3(0, .5, 0), false));
            var after = service.view(player);
            require(after.selected() == square(name), "actual entity packet selected " + after.selected()
                    + " with highlights " + after.highlighted() + ", expected " + name
                    + " (mode " + player.gameMode() + ", hand " + player.getMainHandItem() + ")");
            connection.handleClientTickEnd(ServerboundClientTickEndPacket.INSTANCE);
        }

        private void blockPacket(ServerPlayer player, String name) {
            standBy(player, name);
            var connection = listener(player);
            connection.handleUseItemOn(new ServerboundUseItemOnPacket(HAND, floorHit(floor(name)), ++inputSequence));
            connection.handleClientTickEnd(ServerboundClientTickEndPacket.INSTANCE);
        }

        private void airPacket(ServerPlayer player) {
            listener(player).handleUseItem(new ServerboundUseItemPacket(HAND, ++inputSequence, player.getYRot(), player.getXRot()));
        }

        private ServerGamePacketListenerImpl listener(ServerPlayer player) {
            return client(player).listener();
        }

        private RegenerationBeltChecks.ScheduledClient client(ServerPlayer player) {
            return player == white ? base.client : base.audience;
        }

        private static BlockHitResult floorHit(BlockPos target) {
            return new BlockHitResult(Vec3.atCenterOf(target).add(0, .5, 0), Direction.UP, target, false);
        }

        private void standBy(ServerPlayer player, String name) {
            standBy(player, name, 0);
        }

        private void standBy(ServerPlayer player, String name, float pitch) {
            var target = floor(name);
            require(player.teleportTo(room, target.getX() + .5, 1, target.getZ() + .5, Set.of(), 0, pitch, true),
                    "native short-range click setup");
            client(player).acknowledge();
        }

        private <T extends Entity> Map<Integer, T> actors(Class<T> type) {
            Map<Integer, T> actors = new HashMap<>();
            for (Entity actor : room.getAllEntities()) {
                if (!type.isInstance(actor) || actor.isRemoved() || !actor.entityTags().contains(PIECE) || !inRoom(actor)) {
                    continue;
                }
                var tag = actor.entityTags().stream().filter(value -> value.startsWith(SQUARE)).findFirst().orElseThrow();
                int square = Integer.parseInt(tag.substring(SQUARE.length()));
                require(actors.put(square, type.cast(actor)) == null, "one " + type.getSimpleName() + " at " + square);
            }
            return actors;
        }

        private boolean inRoom(Entity actor) {
            return actor.getX() > originX && actor.getX() < originX + 21
                    && actor.getZ() > originZ && actor.getZ() < originZ + 21;
        }

        private BlockPos floor(String name) {
            return floor(square(name));
        }

        private BlockPos floor(int square) {
            return new BlockPos(originX + 3 + 2 * (square % 8), 0, originZ + 3 + 2 * (square / 8));
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }
            closed = true;
            boolean whiteDied = white.isDeadOrDying();
            boolean blackDied = black.isDeadOrDying();
            try {
                service.cancelAll();
            } finally {
                try {
                    base.close();
                } finally {
                    restoreBodies(whiteDied, blackDied);
                }
            }
        }

        private void restoreBodies(boolean whiteDied, boolean blackDied) {
            var ticks = game.server().tickRateManager();
            boolean frozen = ticks.isFrozen();
            ticks.setFrozen(true);
            try {
                // Wool's scoped restore reinstates scores and health on the old body.
                // A native death still requires the checkpoint's actual replacement.
                if (whiteDied) {
                    white.setHealth(0);
                }
                whiteSnapshot.restoreFrozen();
                if (blackDied) {
                    black.setHealth(0);
                }
                blackSnapshot.restoreFrozen();
            } finally {
                ticks.setFrozen(frozen);
            }
        }
    }

    private static int square(String name) {
        return ChessPosition.parseSquare(name);
    }

    private static void require(boolean passed, String message) {
        if (!passed) {
            throw new IllegalStateException("Chessroom: " + message);
        }
    }
}
