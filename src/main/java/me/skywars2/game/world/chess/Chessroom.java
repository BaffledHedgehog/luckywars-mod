package me.skywars2.game.world.chess;

import com.mojang.math.Transformation;
import eu.pb4.sgui.api.elements.GuiElementBuilder;
import eu.pb4.sgui.api.gui.SimpleGui;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import me.skywars2.SkyWars2;
import me.skywars2.game.GameController;
import me.skywars2.game.entities.bots.LbcCarpetBots;
import me.skywars2.game.entities.LbcDimensionItems;
import me.skywars2.game.skills.witch.LbcGreed;
import me.skywars2.game.world.chess.ChessPosition.Move;
import me.skywars2.game.world.chess.ChessPosition.PieceType;
import me.skywars2.game.world.chess.ChessPosition.Side;
import me.skywars2.game.world.chess.fairplay.ChessFairPlay;
import me.skywars2.game.world.maps.NativeChunkLoad;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** XIV owns only a party and its board. Match participants, inventories and ordinary worlds remain native. */
public final class Chessroom implements AutoCloseable {
    public static final ResourceKey<Level> LEVEL=ResourceKey.create(Registries.DIMENSION,Identifier.parse("skywars2:chessroom"));
    private static final Identifier RETURNS=Identifier.parse("skywars2:chessroom_returns");
    private static final TicketType TICKET=new TicketType(0,TicketType.FLAG_LOADING|TicketType.FLAG_KEEP_DIMENSION_ACTIVE);
    // Measured original supply_fall.ogg: 227567 samples at 44100 Hz, pitch 1.
    static final long HAMMER_SOUND_NANOS=5_160_249_433L;
    private static final Identifier FALL_SOUND=Identifier.parse("minecraft:lbcsounds.supply_fall");
    private static final Identifier MOVE_SOUND=Identifier.parse("skywars2:chess.move");
    private static final Identifier CHECK_SOUND=Identifier.parse("skywars2:chess.check");
    private static final Identifier CAPTURE_SOUND=Identifier.parse("skywars2:chess.capture");
    private final GameController game;
    private final Map<UUID,Party> parties=new LinkedHashMap<>();
    private final Map<UUID,Party> members=new HashMap<>();
    private final Map<UUID,Integer> targetedInputs=new HashMap<>();
    private final PriorityQueue<Integer> reusable=new PriorityQueue<>();
    private final ChessFairPlay fairPlay=ChessFairPlay.configured();
    private final java.util.function.LongSupplier clockTime;
    private final java.util.concurrent.ScheduledThreadPoolExecutor musicClock=new java.util.concurrent.ScheduledThreadPoolExecutor(1,r->{
        var thread=new Thread(r,"skywars-chess-music");thread.setDaemon(true);thread.setPriority(Thread.MIN_PRIORITY);return thread;});
    private final NativeChunkLoad.Leases leases=new NativeChunkLoad.Leases(TICKET);
    private int nextRoom;
    private boolean closing;
    public record View(UUID id,UUID white,UUID black,int room,ChessPosition position,int selected,Set<Integer> highlighted,String phase,boolean animating){}
    private enum Phase { PREPARING, ACTIVE, PUNISHING, CLOSED }

    public Chessroom(GameController game){this(game,System::nanoTime);}
    Chessroom(GameController game,java.util.function.LongSupplier clockTime){this.game=game;this.clockTime=clockTime;musicClock.setRemoveOnCancelPolicy(true);musicClock.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);}
    public static void register(){ChessroomGenerator.register();Registry.register(BuiltInRegistries.TICKET_TYPE,Identifier.parse("skywars2:chessroom"),TICKET);}
    public static boolean world(Level level){return level!=null&&level.dimension().equals(LEVEL);}
    public static boolean protectedEntity(Entity entity){
        if(entity==null)return false;if(world(entity.level()))return true;
        var current=SkyWars2.game();return current!=null&&entity instanceof ServerPlayer player&&current.chessroom().contains(player);
    }
    public boolean contains(ServerPlayer player){return members.containsKey(player.getUUID());}
    public int activeCount(){return parties.size();}
    public View view(ServerPlayer player){var party=members.get(player.getUUID());return party==null?null:party.view();}
    private boolean candidate(ServerPlayer player){return player.isAlive()&&!player.isRemoved()&&!player.isSpectator()
            &&!game.isObserver(player)&&game.canUseGameplayItems(player)&&!contains(player)&&LbcDimensionItems.ordinary(player);}
    public boolean begin(ServerPlayer white){
        if(closing||!game.playing()||game.stage()==GameController.Stage.ENDING||game.maps().busy()
                ||game.supernovaMapTransition()||game.runeRestarting()||!candidate(white))return false;
        var black=white.level().players().stream().filter(other->other!=white&&candidate(other)&&white.distanceToSqr(other)<=256)
                .min(Comparator.<ServerPlayer>comparingDouble(white::distanceToSqr).thenComparing(ServerPlayer::getUUID)).orElse(null);
        if(black==null){message(white,"skywars2.chessroom.no_opponent");return false;}
        var destination=game.server().getLevel(LEVEL);
        if(destination==null){message(white,"skywars2.chessroom.unavailable");SkyWars2.LOGGER.error("Chessroom dimension is missing; XIV was not consumed");return false;}
        int room=reusable.isEmpty()?me.skywars2.game.match.rooms.RoomHost.chessSlot(game,nextRoom++):reusable.remove();
        if(room<0||room/1024*22>=29_000_000){message(white,"skywars2.chessroom.unavailable");return false;}
        var party=new Party(white,black,destination,room);
        parties.put(party.id,party);members.put(white.getUUID(),party);members.put(black.getUUID(),party);
        try{party.prepare();}catch(RuntimeException error){cancel(party,false);SkyWars2.LOGGER.error("Cannot prepare Chessroom",error);return false;}
        message(white,"skywars2.chessroom.preparing");message(black,"skywars2.chessroom.preparing");return true;
    }
    public boolean clickEntity(ServerPlayer player,Entity entity){
        var party=members.get(player.getUUID());if(party==null||party.phase!=Phase.ACTIVE)return false;
        targetedInputs.put(player.getUUID(),game.server().getTickCount());
        int square=party.board.square(entity);return square>=0&&clickSquare(player,square);
    }
    public boolean clickBlock(ServerPlayer player,BlockHitResult hit){
        var party=members.get(player.getUUID());if(party==null||party.phase!=Phase.ACTIVE)return false;
        targetedInputs.put(player.getUUID(),game.server().getTickCount());
        int square=party.board.square(hit.getBlockPos());return square>=0&&clickSquare(player,square);
    }
    public boolean clickAir(ServerPlayer player,InteractionHand hand){
        if(hand!=InteractionHand.MAIN_HAND)return false;
        var party=members.get(player.getUUID());if(party==null||party.phase!=Phase.ACTIVE)return false;
        // The client may already have queued UseItem after its local block prediction returned PASS.
        // A server-side SUCCESS cannot retract that packet; do not toggle the same selection twice.
        if(targetedFallback(player))return true;
        var start=player.getEyePosition();var end=start.add(player.getLookAngle().scale(player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_INTERACTION_RANGE)));
        var wall=player.level().clip(new ClipContext(start,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,player));
        var limit=wall.getType()==HitResult.Type.MISS?end:wall.getLocation();
        Entity closest=null;double distance=start.distanceToSqr(limit);
        for(var entity:party.board.entities())if(entity instanceof net.minecraft.world.entity.Interaction){
            var contact=entity.getBoundingBox().clip(start,limit);
            if(contact.isPresent()&&start.distanceToSqr(contact.get())<distance){closest=entity;distance=start.distanceToSqr(contact.get());}
        }
        return closest!=null?clickEntity(player,closest):wall.getType()==HitResult.Type.BLOCK&&clickBlock(player,wall);
    }
    public boolean clickSquare(ServerPlayer player,int square){
        var party=members.get(player.getUUID());
        if(party==null||party.phase!=Phase.ACTIVE||square<0||square>=64||!world(player.level())||!party.board.contains(player.position()))return false;
        if(party.board.animating()||party.terminal!=null)return false;
        if(party.position.sideToMove()!=party.side(player)){message(player,"skywars2.chessroom.not_your_turn");return false;}
        var piece=party.position.piece(square);
        if(piece!=null&&piece.side()==party.side(player)){
            party.selected=party.selected==square?-1:square;party.board.highlight(party.selected,party.position);return true;
        }
        if(party.selected<0)return false;
        var choices=party.position.legalMoves().stream().filter(move->move.from()==party.selected&&move.to()==square).toList();
        if(choices.isEmpty())return false;
        if(choices.size()>1){promotion(player,party,choices);return true;}
        move(party,player,choices.getFirst());return true;
    }
    public boolean targetedFallback(ServerPlayer player){var tick=targetedInputs.get(player.getUUID());return tick!=null&&game.server().getTickCount()-tick<40;}
    public void endInput(ServerPlayer player){targetedInputs.remove(player.getUUID());}
    private void promotion(ServerPlayer player,Party party,List<Move> moves){
        var position=party.position;
        var gui=new SimpleGui(MenuType.GENERIC_9x1,player,false);gui.setTitle(Component.translatable("skywars2.chessroom.promotion"));
        int slot=1;
        for(var type:List.of(PieceType.QUEEN,PieceType.ROOK,PieceType.BISHOP,PieceType.KNIGHT)){
            var move=moves.stream().filter(candidate->candidate.promotion()==type).findFirst().orElseThrow();
            var stack=new ItemStack(Items.PAPER);stack.set(DataComponents.ITEM_MODEL,Identifier.parse("skywars2:chess/"+party.side(player).name().toLowerCase(Locale.ROOT)+"_"+type.name().toLowerCase(Locale.ROOT)));
            gui.setSlot(slot,new GuiElementBuilder(stack).setName(Component.translatable("skywars2.chessroom.piece."+type.name().toLowerCase(Locale.ROOT)))
                    .setCallback(()->{gui.close();if(members.get(player.getUUID())==party&&party.phase==Phase.ACTIVE&&party.position==position&&party.side(player)==position.sideToMove())move(party,player,move);}));
            slot+=2;
        }
        gui.open();
    }
    private void move(Party party,ServerPlayer player,Move move){
        long acceptedAt=clockTime.getAsLong();
        if(party.updateClock(acceptedAt))return;
        var before=party.position;long thought=System.nanoTime()-party.turnBegan;
        boolean capture=before.piece(move.to())!=null||(before.piece(move.from()).type()==ChessPosition.PieceType.PAWN&&(move.from()&7)!=(move.to()&7));
        var after=before.apply(move);party.board.move(before,move,after);party.position=after;party.selected=-1;party.drawOffer=null;party.turnBegan=System.nanoTime();party.updateBar();
        party.captureLanding=capture?party.board.square(move.to()):null;
        party.checkSoundPending=after.inCheck();
        party.clock.moved(acceptedAt);
        var sample=new ChessFairPlay.MoveSample(party.id,player.getUUID(),before.toFen(),move.uci(),before.legalMoves().size(),before.inCheck(),thought);
        fairPlay.submit(sample).thenAccept(assessment->game.executeInMatch(()->assessment(party.id,player.getUUID(),assessment)));
        var result=after.result();if(result.terminal())party.terminal=result;
    }
    void assessment(UUID gameId,UUID player,ChessFairPlay.Assessment assessment){
        var party=parties.get(gameId);
        // Analysis is asynchronous: never apply an old party's verdict to a new board,
        // a departed player, or an opponent already being punished.
        if(party==null||party.phase!=Phase.ACTIVE||members.get(player)!=party
                ||!online(party.white)||!online(party.black))return;
        var evidence=assessment.evidence();
        if(assessment.status()==ChessFairPlay.Status.HIGH_SUSPICION){
            var target=party.white.getUUID().equals(player)?party.white:party.black;
            SkyWars2.LOGGER.warn("Chess fair-play AUTO game={} player={} games={} qualified={} matched={}",
                    gameId,player,evidence.qualifyingGames(),evidence.qualifyingDecisions(),evidence.engineMatches());
            adjudicate(target);
        }else if(assessment.status()==ChessFairPlay.Status.REVIEW){
            SkyWars2.LOGGER.warn("Chess fair-play REVIEW game={} player={} games={} qualified={} matched={}",
                    gameId,player,evidence.qualifyingGames(),evidence.qualifyingDecisions(),evidence.engineMatches());
        }
    }
    public boolean resign(ServerPlayer player){var party=members.get(player.getUUID());if(party==null||party.phase!=Phase.ACTIVE||party.terminal!=null)return false;
        finish(party,party.opponent(player),player,true,"skywars2.chessroom.resigned");return true;}
    public boolean draw(ServerPlayer player){var party=members.get(player.getUUID());if(party==null||party.phase!=Phase.ACTIVE||party.terminal!=null)return false;
        if(party.drawOffer!=null&&!party.drawOffer.equals(player.getUUID())){finish(party,null,null,false,"skywars2.chessroom.draw");return true;}
        party.drawOffer=player.getUUID();message(party.opponent(player),"skywars2.chessroom.draw_offer");return true;}
    public boolean claimDraw(ServerPlayer player,String intended){var party=members.get(player.getUUID());if(party==null||party.phase!=Phase.ACTIVE||party.terminal!=null||party.side(player)!=party.position.sideToMove())return false;
        boolean available=intended==null? !party.position.claimableDraws().isEmpty(): !party.position.claimableDraws(Move.parseUci(intended)).isEmpty();
        if(!available){message(player,"skywars2.chessroom.draw_unavailable");return false;}
        finish(party,null,null,false,"skywars2.chessroom.draw");return true;
    }
    /** Explicit adjudication uses the same targeted punishment, without harming the opponent. */
    public boolean adjudicate(ServerPlayer player){var party=members.get(player.getUUID());if(party==null||party.phase!=Phase.ACTIVE)return false;
        party.phase=Phase.PUNISHING;party.board.restoreHighlights();party.selected=-1;party.cheater=player.getUUID();party.hammerBegan=System.nanoTime();
        party.hammerAnchor=player.position();party.hammer=new Hammer(party.level);party.hammer.setItemTransform(ItemDisplayContext.NONE);
        var stack=new ItemStack(Items.PAPER);stack.set(DataComponents.ITEM_MODEL,Identifier.parse("lbc:banhammer3d"));party.hammer.setItemStack(stack);
        party.hammer.setTransformation(new Transformation(new Vector3f(),new Quaternionf(),new Vector3f(4),new Quaternionf()));
        party.hammer.setPos(party.hammerAnchor.x,15,party.hammerAnchor.z);party.hammer.setNoGravity(true);party.hammer.setPosRotInterpolationDuration(1);
        party.hammer.setViewRange(2);party.hammer.setBrightnessOverride(new net.minecraft.util.Brightness(15,15));
        if(!party.level.addFreshEntity(party.hammer)){cancel(party,false);return false;}
        party.level.sendParticles(new DustParticleOptions(0xff0000,2),player.getX(),1,player.getZ(),200,4,4,4,0);
        var sound=new ClientboundSoundPacket(Holder.direct(SoundEvent.createVariableRangeEvent(FALL_SOUND)),SoundSource.MASTER,player.getX(),1,player.getZ(),5,1,0);
        party.white.connection.send(sound);party.black.connection.send(sound);return true;
    }
    public void leave(ServerPlayer player){var party=members.get(player.getUUID());if(party==null)return;
        finish(party,party.opponent(player),player,false,"skywars2.chessroom.opponent_left");
        // A disconnect may save the player before the LEAVE event; retain recovery until their next JOIN.
        saveReturn(player.getUUID(),party.origin(player));
    }
    public void recover(ServerPlayer player){
        var all=game.server().getCommandStorage().get(RETURNS);var saved=all.getCompoundOrEmpty(player.getUUID().toString());
        if(saved.isEmpty())return;
        if(world(player.level()))ChessReturn.decode(saved).restore(player);
        removeReturn(player.getUUID());
    }
    public void tick(){
        targetedInputs.values().removeIf(tick->game.server().getTickCount()-tick>=40);
        if(parties.isEmpty())return;
        if(closing||!game.playing()||game.stage()==GameController.Stage.ENDING||game.vanity().busy()
                ||game.supernovaMapTransition()||game.runeRestarting()||game.maps().busy()){cancelAll();return;}
        for(var party:List.copyOf(parties.values())){
            if(!party.epoch.equals(game.items().epoch())){cancel(party,false);continue;}
            if(!online(party.white)||!online(party.black)){leave(!online(party.white)?party.white:party.black);continue;}
            try{
                if(party.phase==Phase.PREPARING){
                    if(party.tickets.values().stream().anyMatch(NativeChunkLoad::failed)){cancel(party,true);continue;}
                    if(party.tickets.values().stream().allMatch(CompletableFuture::isDone))party.enter();
                }
                if(party.phase==Phase.ACTIVE||party.phase==Phase.PUNISHING){
                    for(var at:party.board.tick()){
                        boolean capture=party.captureLanding!=null&&at.distanceToSqr(party.captureLanding)<1e-10;
                        var sound=new ClientboundSoundPacket(Holder.direct(SoundEvent.createVariableRangeEvent(capture?CAPTURE_SOUND:MOVE_SOUND)),SoundSource.BLOCKS,at.x,at.y,at.z,.8f,1,0);
                        if(capture)party.captureLanding=null;
                        party.white.connection.send(sound);party.black.connection.send(sound);
                    }
                    if(party.phase==Phase.ACTIVE&&party.updateClock())continue;
                    if(party.checkSoundPending&&!party.board.animating()){
                        party.checkSoundPending=false;
                        var at=party.board.entry(ChessPosition.Side.WHITE).lerp(party.board.entry(ChessPosition.Side.BLACK),.5);
                        var sound=new ClientboundSoundPacket(Holder.direct(SoundEvent.createVariableRangeEvent(CHECK_SOUND)),SoundSource.BLOCKS,at.x,at.y,at.z,1,1,0);
                        party.white.connection.send(sound);party.black.connection.send(sound);
                    }
                    for(var player:List.of(party.white,party.black)){
                        if(player.gameMode()!=GameType.ADVENTURE)player.setGameMode(GameType.ADVENTURE);
                        party.origin(player).hold(player);
                        if(!world(player.level())||!party.board.contains(player.position()))party.place(player);
                    }
                }
                if(party.phase==Phase.PUNISHING)party.fall();
                else if(party.terminal!=null&&!party.board.animating()){
                    var result=party.terminal;
                    if(result.winner()!=null)finish(party,party.player(result.winner()),party.player(result.winner().opposite()),true,"skywars2.chessroom.checkmate");
                    else finish(party,null,null,false,"skywars2.chessroom.draw");
                }
            }catch(RuntimeException error){SkyWars2.LOGGER.error("Chess party {} cancelled safely",party.id,error);cancel(party,party.phase==Phase.PREPARING);}
        }
    }
    private boolean online(ServerPlayer player){return !player.isRemoved()&&game.member(player.getUUID())==player;}
    private void finish(Party party,ServerPlayer winner,ServerPlayer loser,boolean killLoser,String reason){
        if(party.phase==Phase.CLOSED)return;
        try{for(var player:List.of(party.white,party.black)){
            if(!online(player)){saveReturn(player.getUUID(),party.origin(player));continue;}
            try{party.origin(player).restore(player);removeReturn(player.getUUID());message(player,reason);}
            catch(RuntimeException failure){
                saveReturn(player.getUUID(),party.origin(player));
                SkyWars2.LOGGER.error("Chess return retained for recovery, player={}",player.getUUID(),failure);
                // One failed teleport must never prevent the other participant's return.
                game.executeInMatch(()->{try{recover(player);}catch(RuntimeException retry){SkyWars2.LOGGER.error("Chess return needs operator recovery, player={}",player.getUUID(),retry);}});
            }
        }}finally{release(party);}
        if(winner!=null)message(winner,"skywars2.chessroom.won");
        if(loser!=null&&killLoser&&loser.isAlive()&&!world(loser.level())){
            if(LbcGreed.active(loser)){message(loser,"skywars2.chessroom.greed_spared");return;}
            var damage=loser.level().damageSources().source(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL,winner);
            if(winner!=null)damage=game.items().indirectKills().captureDamage(damage,game.items().indirectKills().wildCause(winner));
            loser.setHealth(0);loser.die(damage);
        }
    }
    private void cancel(Party party,boolean refund){
        boolean preparing=party.phase==Phase.PREPARING;
        finish(party,null,null,false,"skywars2.chessroom.cancelled");fairPlay.cancelGame(party.id);
        if(refund&&preparing&&online(party.white)&&game.playing()){
            var item=new ItemStack(me.skywars2.game.world.terrain.LbcCunnyItems.SLABS.get(14));
            party.white.getInventory().placeItemBackInInventory(item,net.minecraft.util.Prediction.SERVER_ONLY);
        }
    }
    private void release(Party party){
        party.phase=Phase.CLOSED;parties.remove(party.id);members.remove(party.white.getUUID(),party);members.remove(party.black.getUUID(),party);
        party.music.close();
        party.clockFace.close();
        party.bar.removeAllPlayers();party.board.close();if(party.hammer!=null)party.hammer.discard();
        for(var area:party.areas.values())area.close();
        party.areas.clear();party.tickets.clear();reusable.add(party.board.room);
    }
    public void cancelAll(){for(var party:List.copyOf(parties.values()))cancel(party,false);}
    @Override public void close(){closing=true;try{cancelAll();}finally{musicClock.shutdownNow();fairPlay.close();}}
    private void saveReturn(UUID player,ChessReturn origin){var all=game.server().getCommandStorage().get(RETURNS).copy();all.put(player.toString(),origin.encode());game.server().getCommandStorage().set(RETURNS,all);}
    private void removeReturn(UUID player){var all=game.server().getCommandStorage().get(RETURNS).copy();all.remove(player.toString());game.server().getCommandStorage().set(RETURNS,all);}
    private static void message(ServerPlayer player,String key){player.sendSystemMessage(Component.translatable(key).withStyle(ChatFormatting.WHITE));}
    private record Held(ServerLevel level,ChunkPos at){}
    private final class Party {
        final UUID id=UUID.randomUUID();final ServerPlayer white,black;final ServerLevel level;final ChessBoard board;
        final ChessMusic music;
        final ChessClock clock=new ChessClock();final ChessClockFace clockFace;
        final String epoch=game.items().epoch();final ChessReturn whiteOrigin,blackOrigin;
        final Map<Held,CompletableFuture<?>> tickets=new LinkedHashMap<>();
        final Map<ServerLevel,NativeChunkLoad.Leases.Area> areas=new HashMap<>();
        final ServerBossEvent bar=new ServerBossEvent(id,Component.translatable("skywars2.chessroom.preparing"),BossEvent.BossBarColor.WHITE,BossEvent.BossBarOverlay.PROGRESS);
        ChessPosition position=ChessPosition.initial();Phase phase=Phase.PREPARING;int selected=-1;long turnBegan;
        ChessPosition.Result terminal;
        boolean checkSoundPending;
        Vec3 captureLanding;
        UUID drawOffer,cheater;Hammer hammer;long hammerBegan;Vec3 hammerAnchor;
        Party(ServerPlayer white,ServerPlayer black,ServerLevel level,int room){
            this.white=white;this.black=black;this.level=level;board=new ChessBoard(level,room);whiteOrigin=ChessReturn.capture(white);blackOrigin=ChessReturn.capture(black);
            clockFace=new ChessClockFace(level,room);
            var whiteConnection=white.connection;var blackConnection=black.connection;
            music=new ChessMusic(musicClock,packet->{if(whiteConnection.isAcceptingMessages())whiteConnection.send(packet);if(blackConnection.isAcceptingMessages())blackConnection.send(packet);});}
        View view(){return new View(id,white.getUUID(),black.getUUID(),board.room,position,selected,board.highlights(),phase.name(),board.animating());}
        Side side(ServerPlayer player){return player.getUUID().equals(white.getUUID())?Side.WHITE:Side.BLACK;}
        ServerPlayer player(Side side){return side==Side.WHITE?white:black;}
        ServerPlayer opponent(ServerPlayer player){return player==white?black:white;}
        ChessReturn origin(ServerPlayer player){return player==white?whiteOrigin:blackOrigin;}
        void holdChunk(ServerLevel world,ChunkPos at){var key=new Held(world,at);if(tickets.containsKey(key))return;
            areas.computeIfAbsent(world,leases::area).hold(at);tickets.put(key,leases.snapshot(world).get(at).load);}
        void prepare(){
            int minX=ChessBoard.originX(board.room)>>4,maxX=(ChessBoard.originX(board.room)+21)>>4;
            int minZ=ChessBoard.originZ(board.room)>>4,maxZ=(ChessBoard.originZ(board.room)+21)>>4;
            for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++)holdChunk(level,new ChunkPos(x,z));
            for(var player:List.of(white,black)){holdChunk(player.level(),player.chunkPosition());player.stopUsingItem();player.closeContainer();}
        }
        void place(ServerPlayer player){var at=board.entry(side(player));
            if(!player.teleportTo(level,at.x,at.y,at.z,Set.of(),side(player)==Side.WHITE?0:180,15,true))throw new IllegalStateException("Chessroom teleport rejected");
            player.setDeltaMovement(Vec3.ZERO);player.setNoGravity(false);player.fallDistance=0;player.onUpdateAbilities();}
        void enter(){
            saveReturn(white.getUUID(),whiteOrigin);saveReturn(black.getUUID(),blackOrigin);
            board.start(position);
            for(var player:List.of(white,black)){player.stopRiding();player.setGameMode(GameType.ADVENTURE);origin(player).hold(player);place(player);bar.addPlayer(player);message(player,"skywars2.chessroom.instructions");}
            phase=Phase.ACTIVE;turnBegan=System.nanoTime();updateBar();music.start();clockFace.show(600,600);
        }
        boolean updateClock(){
            return updateClock(clockTime.getAsLong());
        }
        boolean updateClock(long now){
            clock.update(now,position.sideToMove(),board.animating());
            clockFace.show(clock.seconds(Side.WHITE),clock.seconds(Side.BLACK));
            var loser=clock.expired();if(loser==null)return false;
            finish(this,player(loser.opposite()),player(loser),true,"skywars2.chessroom.timeout");return true;
        }
        void updateBar(){bar.setName(Component.translatable(position.sideToMove()==Side.WHITE?"skywars2.chessroom.white_turn":"skywars2.chessroom.black_turn")
                .append(position.inCheck()?Component.translatable("skywars2.chessroom.check"):Component.empty()));}
        void fall(){var target=player(cheater.equals(white.getUUID())?Side.WHITE:Side.BLACK);
            if(target.position().distanceToSqr(hammerAnchor)>.0001)target.teleportTo(level,hammerAnchor.x,hammerAnchor.y,hammerAnchor.z,Set.of(),target.getYRot(),target.getXRot(),true);
            target.setDeltaMovement(Vec3.ZERO);target.setNoGravity(true);
            double progress=Math.min(1,(double)(System.nanoTime()-hammerBegan)/HAMMER_SOUND_NANOS);
            hammer.setPos(hammerAnchor.x,15-12*progress,hammerAnchor.z);
            if(progress<1)return;
            level.sendParticles(ParticleTypes.EXPLOSION,hammerAnchor.x,1,hammerAnchor.z,1000,5,.5,5,0);
            level.sendParticles(ColorParticleOption.create(ParticleTypes.FLASH,0xffff1919),hammerAnchor.x,1,hammerAnchor.z,1000,1,1,1,0);
            finish(this,opponent(target),target,false,"skywars2.chessroom.cheat_result");
            var reason=Component.translatableWithFallback("skywars2.chessroom.cheat_kick","вы были забанены за шахматные читы");
            if(!LbcCarpetBots.disconnectFake(target,reason))target.connection.disconnect(reason);
        }
    }
    private static final class Hammer extends Display.ItemDisplay {
        Hammer(ServerLevel level){super(EntityTypes.ITEM_DISPLAY,level);}
        @Override public boolean shouldBeSaved(){return false;}
    }
}
