package me.skywars2.game.match.checkpoints;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import me.skywars2.game.GameController;
import me.skywars2.game.effects.FullInvisibility;
import me.skywars2.game.effects.SignedEffectVisuals;
import me.skywars2.game.match.rooms.RoomHost;
import me.skywars2.game.players.MatchPlayerProgress;
import me.skywars2.mixin.players.PlayerCheckpointAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Native player-body component. Full Vanity still requires world/core/actor/queue coordination. */
public final class MatchPlayerCheckpoint {
    /** Socketless Carpet players have no client to acknowledge their restored world. */
    public interface SimulatedAcknowledgement {
        void skywars2$acknowledgeRestore();
        boolean skywars2$waitingForRespawn();
        void skywars2$beginRespawn();
    }
    private record Restore(GameController game,UUID id) { }
    private static final ThreadLocal<Restore> RESTORING=new ThreadLocal<>();
    public static boolean restoring(ServerPlayer player) {
        var current=RESTORING.get();return current!=null&&current.game.server()==player.level().getServer()&&current.id.equals(player.getUUID())
                &&(player.isRemoved()||RoomHost.owner(player,current.game)==current.game);
    }

    private final GameController game;
    private final String epoch;
    private final UUID id;
    private final ServerPlayer capturedBody;
    private final boolean observer;
    private final ServerLevel level;
    private final CompoundTag nbt;
    private final Vec3 position,motion;
    private final float yaw,pitch;
    private final net.minecraft.world.entity.player.Input input;
    private final List<ItemStack> crafting=new ArrayList<>();
    private final ItemStack cursor;
    private final List<Identifier> postEffects;
    private final MatchEntityState body;
    private final MatchPlayerProgress progress;
    private final Map<Identifier,Object> cooldowns;
    private final int cooldownTick;

    public MatchPlayerCheckpoint(GameController game,ServerPlayer player) {
        if(!game.server().isSameThread()||game.member(player.getUUID())!=player||!game.playing())
            throw new IllegalStateException("Capture a current match player on the native server thread");
        MatchPlayerViews.validateMenu(player);
        this.game=game;capturedBody=player;observer=game.isObserver(player);id=player.getUUID();epoch=game.items().epoch();level=player.level();
        body=new MatchEntityState(game,player);nbt=body.nbt;
        position=body.position;motion=body.motion;yaw=body.yaw;pitch=body.pitch;input=player.getLastClientInput();
        for(int n=0;n<player.inventoryMenu.getCraftSlots().getContainerSize();n++)crafting.add(player.inventoryMenu.getCraftSlots().getItem(n).copy());
        cursor=player.inventoryMenu.getCarried().copy();
        postEffects=List.copyOf(player.getPostEffects());
        progress=new MatchPlayerProgress(player);
        var cd=(PlayerCheckpointAccess.Cooldowns)player.getCooldowns();cooldownTick=cd.skywars2$tick();cooldowns=new LinkedHashMap<>(cd.skywars2$cooldowns());
    }

    public UUID id() { return id; }
    ServerPlayer retainedBody(){return capturedBody;}
    boolean observer(){return observer;}
    /** Restore the private data referenced by accepted continuations, without a native player registration. */
    void restoreRetainedData(){restoreRetainedData(capturedBody);}
    ServerPlayer restoreRetainedData(ServerPlayer retainedBody){
        if(game.member(id)!=null)throw new IllegalStateException("A retained logout body must stay offline");
        if(!retainedBody.getUUID().equals(id))throw new IllegalArgumentException("Retained player identity mismatch");
        if(!retainedBody.isRemoved()&&RoomHost.enabled()){
            // Room transfers preserve the actual player object. Never change its level,
            // inventory or progress when the original match rewinds behind it.
            var live=game.server().getPlayerList().getPlayer(id);
            if(live==null)throw new IllegalStateException("A transferred player must have a live owner");
            try{
                retainedBody=new ServerPlayer(game.server(),level,capturedBody.getGameProfile(),capturedBody.clientInformation());
                retainedBody.setRemoved(net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_WITH_PLAYER);
            }finally{
                // PlayerList.getPlayerAdvancements binds its cached manager to the last constructor.
                live.getAdvancements().setPlayer(live);
            }
        }
        if(!retainedBody.isRemoved())throw new IllegalStateException("Logout data body must not be registered or revived");
        var previous=RESTORING.get();RESTORING.set(new Restore(game,id));
        try{
            ((me.skywars2.mixin.entities.ActorCheckpointAccess.Body)retainedBody).skywars2$level(level);
            body.load(retainedBody);
            if(!retainedBody.isRemoved())throw new IllegalStateException("Loading logout data revived a player");
            // The retained body has no client. setItem triggers recipe updates and
            // sends packets to a disconnected or unrelated player connection.
            var grid=((me.skywars2.mixin.inventory.WorkstationCheckpointAccess.Grid)
                    retainedBody.inventoryMenu.getCraftSlots()).skywars2$items();
            for(int n=0;n<crafting.size();n++)grid.set(n,crafting.get(n).copy());
            retainedBody.inventoryMenu.setCarried(cursor.copy());
            return retainedBody;
        }finally{if(previous==null)RESTORING.remove();else RESTORING.set(previous);}
    }
    public ServerPlayer restoreFrozen() {
        if(!game.server().isSameThread()||!game.server().tickRateManager().isFrozen()||!game.playing()||!game.items().currentEpoch(epoch)||game.maps().busy())
            throw new IllegalStateException("Restore the original match on a frozen native server thread");
        var player=game.member(id);
        if(player==null)throw new IllegalStateException("Player is offline; retain its image for the full owner's login phase");
        if(!level.hasChunkAt(BlockPos.containing(position)))throw new IllegalStateException("Saved player destination is not resident");
        var previous=RESTORING.get();RESTORING.set(new Restore(game,id));
        try {
            MatchPlayerViews.closeFutureStorage(player);
            // Personal future buffers are discarded, not dropped by native menu close.
            // Supported storage cursors belong to the earlier view image/close phase.
            player.containerMenu.setCarried(ItemStack.EMPTY);player.inventoryMenu.getCraftSlots().clearContent();
            if((player.isDeadOrDying()||((SimulatedAcknowledgement)player.connection).skywars2$waitingForRespawn())&&nbt.getFloatOr("Health",0)>0) {
                // The server owns this rewind. A restored health value may already be positive
                // while the connection still waits for respawn, so a client command can no-op.
                player=game.server().getPlayerList().respawn(player,false,net.minecraft.world.entity.Entity.RemovalReason.KILLED);
                player.connection.resetPosition();
                ((SimulatedAcknowledgement)player.connection).skywars2$beginRespawn();
                if(player==null||player.isDeadOrDying())throw new IllegalStateException("Native respawn did not provide a living replacement");
            }
            player.closeContainer();player.stopRiding();player.setCamera(player);player.stopUsingItem();
            player.getPostEffects().clear();
            if(!player.teleportTo(level,position.x,position.y,position.z,java.util.Set.of(),yaw,pitch,true))throw new IllegalStateException("Native player dimension transfer failed");
            body.load(player);
            player.clearPostEffects();postEffects.forEach(player::addPostEffect);
            var recipe=nbt.read("recipeBook",net.minecraft.stats.ServerRecipeBook.Packed.CODEC).orElseThrow();
            ((PlayerCheckpointAccess.Recipes)player.getRecipeBook()).skywars2$apply(recipe);
            for(int n=0;n<crafting.size();n++)player.inventoryMenu.getCraftSlots().setItem(n,crafting.get(n).copy());
            player.inventoryMenu.setCarried(cursor.copy());
            var cd=(PlayerCheckpointAccess.Cooldowns)player.getCooldowns();
            for(var group:List.copyOf(cd.skywars2$cooldowns().keySet()))player.getCooldowns().removeCooldown(group);
            cd.skywars2$tick(cooldownTick);cd.skywars2$cooldowns().putAll(cooldowns);
            for(var entry:cooldowns.entrySet())cd.skywars2$publish(entry.getKey(),((PlayerCheckpointAccess.Cooldown)entry.getValue()).skywars2$end()-cooldownTick);
            player.refreshDimensions();player.setLastClientInput(input);
            player.setDeltaMovement(motion);player.needsSync=true;
            // Native teleport establishes listener/chunk/position bookkeeping. Explicit
            // motion packets restore exact velocity, including values NBT.load caps at 10.
            player.connection.teleport(position.x,position.y,position.z,yaw,pitch);
            if(player.getClass().getName().equals("carpet.patches.EntityPlayerMPFake"))
                ((SimulatedAcknowledgement)player.connection).skywars2$acknowledgeRestore();
            // Native teleport resets the head rotation and previous pose/rotation values.
            body.finishRuntime(player);
            player.setDeltaMovement(motion);
            progress.restore(player);sync(player);game.cancelQueuedEntityUnload(player);body.finishRandom(player);
            return player;
        } finally {if(previous==null)RESTORING.remove();else RESTORING.set(previous);}
    }

    private void sync(ServerPlayer player) {
        player.resetSentInfo();player.onUpdateAbilities();player.sendPostEffects();
        player.connection.send(new ClientboundSetHealthPacket(player.getHealth(),player.getFoodData().getFoodLevel(),player.getFoodData().getSaturationLevel()));
        player.connection.send(new ClientboundSetExperiencePacket(player.experienceProgress,player.totalExperience,player.experienceLevel));
        player.connection.send(new ClientboundSetHeldSlotPacket(player.getInventory().getSelectedSlot()));
        player.connection.send(new ClientboundUpdateAttributesPacket(player.getId(),player.getAttributes().getSyncableAttributes()));
        for(var effect:player.getActiveEffects())player.connection.send(new ClientboundUpdateMobEffectPacket(player.getId(),effect,false));
        var data=new ClientboundSetEntityDataPacket(player.getId(),body.metadata());
        player.connection.send(data);level.getChunkSource().sendToTrackingPlayers(player,data);
        var velocity=new ClientboundSetEntityMotionPacket(player);player.connection.send(velocity);level.getChunkSource().sendToTrackingPlayers(player,velocity);
        player.inventoryMenu.sendAllDataToRemote();player.getRecipeBook().sendInitialRecipeBook(player);
        FullInvisibility.effectsChanged(player);SignedEffectVisuals.joined(player);
    }
}
