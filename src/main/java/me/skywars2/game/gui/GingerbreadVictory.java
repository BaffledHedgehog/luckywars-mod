package me.skywars2.game.gui;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.elements.ItemDisplayElement;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import me.skywars2.game.GameController;
import me.skywars2.game.modes.bedwars.LbcBedwarsRoleGuards;
import me.skywars2.game.world.maps.MapManager;
import me.skywars2.game.presentation.effects.AtlasGlitchSignal;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundClearDialogPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** One server clock drives the scene, including the skip control and the sound cut. */
public final class GingerbreadVictory {
    // Keep the original cues and hold the final gallery for two more seconds.
    public static final int DURATION=1207;
    private static final int SPIN=607, ACTION=827, TRANSFORM=868, FREEZE=907, PHOTO=927, VIDEO=967,
            LIBERTY=1007, ITEMS=1067, PAINTINGS=1067, GALLERY=1147;
    private static final int SLOT=8,RECIPE=89,RECIPE_END=152,CLOSE_SHOP=255;
    private static final Identifier TRACK=Identifier.parse("skywars2:gingerbread.win");
    private static final Identifier SKIP=Identifier.parse("lbc:gingerbread_skip");
    private static final Identifier CAKE=Identifier.parse("skywars2:gingerbread_photo_mob");
    private static final Identifier STATUE=Identifier.parse("skywars2:gingerbread_liberty");
    private static final Identifier SIGNAL=Identifier.parse("lbc:gingerbread_signal");
    // Onsets in the 60 s clip starting at 361.660 s. Keep the fractional beat drift.
    private static final int[] NOTES={47,56,66,124,134,143,202,211,221,279,289,298,
            357,366,376,434,444,453,512,521,531,589,599,608,667,676,686,744,754,763,
            822,831,841,899,909,918,977,986,996,1054,1064,1073,1132,1141,1151};
    private static final int GIANT=667;
    private static final List<Identifier> RANDOM_FILTERS=List.of("contrast_16",
                    "invert_5","bright_16","fried_16",
                    "minecraft:creeper","minecraft:spider","blur","heat",
                    "nexus","imprinted","mono","reverse_mono","ghost","negative","pixelate","bounce")
            .stream().map(name->Identifier.parse(name.contains(":")?name:"skywars2:gingerbread/"+name)).toList();
    private static final int GRID=-2, ATLAS=-3, STILL=-4, PICTURE=-5;
    private static final Identifier PHOTO_FREEZE=Identifier.parse("skywars2:gingerbread/photo_freeze");
    private static final Identifier PHOTO_IMAGE=Identifier.parse("skywars2:gingerbread/photo");
    // Some native and pack effects can be enabled independently before the victory.
    private final java.util.Map<UUID,Identifier> applied=new java.util.HashMap<>();
    private final List<Integer> deck=new ArrayList<>();
    private final GameController game;
    private final Set<UUID> viewers=new HashSet<>();
    private final ArrayDeque<Mob> pending=new ArrayDeque<>();
    private final List<Display.ItemDisplay> cakes=new ArrayList<>();
    private final List<Mob> squad=new ArrayList<>();
    private final GingerbreadGallery gallery=new GingerbreadGallery();
    private GingerbreadCompression compression;
    private int shots,transformed;
    private UUID winner;
    private GingerbreadBuildings buildings;
    private ElementHolder holder;
    private ItemDisplayElement signal;
    private int age,note,filter=-1;

    public GingerbreadVictory(GameController game){this.game=game;}
    public boolean active(){return winner!=null;}
    public boolean owns(ServerPlayer player){return active()&&winner.equals(player.getUUID());}
    public boolean closedShop(){return active()&&age>=CLOSE_SHOP;}
    public int age(){return age;}
    public int housesPlaced(){return buildings==null?0:buildings.housesPlaced();}
    public int mansionsPlaced(){return buildings==null?0:buildings.mansionsPlaced();}

    private static ItemStack model(Identifier id){
        var stack=new ItemStack(Items.PAPER);
        stack.set(DataComponents.ITEM_MODEL,id);
        return stack;
    }

    public void start(ServerPlayer owner){
        if(active()||game.stage()!=GameController.Stage.ENDING||owner.level()!=game.maps().level())return;
        winner=owner.getUUID();
        age=note=0;
        deck.clear();
        shots=transformed=0;
        filter=-1;
        buildings=new GingerbreadBuildings(game,owner);
        compression=new GingerbreadCompression(game,owner);
        // Reuse the zone projection transport. The model contains only the 57
        // data quads. Lengths of its axes carry phase, sun and moon separately.
        signal=new ItemDisplayElement(model(SIGNAL));
        signal.setItemDisplayContext(ItemDisplayContext.NONE);
        signal.setBillboardMode(Display.BillboardConstraints.FIXED);
        signal.setGlowing(true);
        signal.setGlowColorOverride(0xe94d7a);
        signal.setDisplaySize(0,0);
        signal.setViewRange(64);
        holder=new ElementHolder();
        holder.addElement(signal);
        var center=game.maps().look();
        game.visualTracking().attach(holder,game.maps().level(),()->center);
        updateSignal();
        for(var viewer:game.server().getPlayerList().getPlayers())join(viewer);
        repair(owner);
        holder.tick();
    }

    private void updateSignal(){
        var attributes=game.maps().level().environmentAttributes();
        // Grid history must already exist when its note strikes. The outline
        // pass captures it continuously and uses this flag to switch views.
        signal.setScale(new Vector3f(age+1+(filter==GRID?2048:0),
                361+attributes.getDimensionValue(EnvironmentAttributes.SUN_ANGLE),
                361+attributes.getDimensionValue(EnvironmentAttributes.MOON_ANGLE)));
    }

    public void join(ServerPlayer viewer){
        if(!active()||!viewers.add(viewer.getUUID()))return;
        holder.startWatching(viewer);
        if(age==0){
            var sound=Holder.direct(SoundEvent.createVariableRangeEvent(TRACK));
            var pos=viewer.getEyePosition();
            viewer.connection.send(new ClientboundSoundPacket(sound,SoundSource.MASTER,pos.x,pos.y,pos.z,1,1,0));
        }
        applyFilter(viewer);
        repair(viewer);
    }

    public void leave(ServerPlayer viewer){
        if(!viewers.remove(viewer.getUUID()))return;
        holder.stopWatching(viewer.connection);
        clear(viewer);
    }

    public void repair(ServerPlayer player){
        if(!active())return;
        var inv=player.getInventory();
        boolean changed=false;
        if(owns(player)&&!holdsSkip(player)){
            var stack=model(SKIP);
            stack.set(DataComponents.CUSTOM_NAME,Component.translatable("skywars2.gingerbread.skip")
                    .withStyle(s->s.withColor(ChatFormatting.GOLD).withItalic(false)));
            inv.setItem(SLOT,stack);
            changed=true;
        }
        if(closedShop()&&inv.getItem(GameController.MENU_COMPASS_SLOT).is(Items.COMPASS)){
            inv.setItem(GameController.MENU_COMPASS_SLOT,ItemStack.EMPTY);
            changed=true;
        }
        if(changed){inv.setChanged();player.inventoryMenu.broadcastChanges();}
    }

    public boolean holdsSkip(ServerPlayer player){
        var stack=player.getInventory().getItem(SLOT);
        return owns(player)&&stack.is(Items.PAPER)&&stack.getCount()==1&&SKIP.equals(stack.get(DataComponents.ITEM_MODEL));
    }

    public boolean skip(ServerPlayer player,InteractionHand hand){
        if(hand!=InteractionHand.MAIN_HAND||player.getInventory().getSelectedSlot()!=SLOT||!holdsSkip(player))return false;
        stop();
        return true;
    }

    public boolean atlasGlitch(ServerPlayer player){
        return active()&&filter==ATLAS&&viewers.contains(player.getUUID());
    }

    private boolean releaseFilter(ServerPlayer player){
        var previous=applied.remove(player.getUUID());
        return previous!=null&&player.removePostEffect(previous);
    }

    private void applyFilter(ServerPlayer player){
        boolean changed=releaseFilter(player);
        Identifier effect=filter>=0?RANDOM_FILTERS.get(filter):filter==STILL?PHOTO_FREEZE:filter==PICTURE?PHOTO_IMAGE:null;
        if(effect!=null&&player.addPostEffect(effect)){
            applied.put(player.getUUID(),effect);
            changed=true;
        }
        if(changed)player.sendPostEffects();
    }

    private void replaceMobs(){
        var level=game.maps().level();
        if(age==RECIPE)for(var entity:level.getAllEntities())
            if(entity instanceof Mob mob&&mob.isAlive()&&MapManager.insideArena(mob.blockPosition())
                    &&LbcBedwarsRoleGuards.affectable(mob))pending.add(mob);
        int amount=Math.min(64,(pending.size()+Math.max(1,RECIPE_END-age)-1)/Math.max(1,RECIPE_END-age));
        for(int i=0;i<amount;i++){
            var mob=pending.remove();
            if(!mob.isAlive()||mob.level()!=level||!MapManager.insideArena(mob.blockPosition()))continue;
            bake(mob,CAKE);
        }
    }

    private boolean bake(Mob mob,Identifier id){
        var level=game.maps().level();
        var display=new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY,level);
        display.setItemStack(model(id));
        display.setNoGravity(true);
        display.setPos(mob.position().add(0,.45,0));
        display.setYRot(mob.getYRot());
        if(!level.addFreshEntity(display))return false;
        cakes.add(display);
        mob.discard();
        return true;
    }

    private boolean advanceFilter(){
        // Consume muted beats too, or the cursor would stall on the first hidden note.
        boolean beat=note<NOTES.length&&age==NOTES[note];
        if(beat)note++;
        if(age==GIANT||age==GALLERY)filter=-1;
        else if(age==FREEZE)filter=STILL;
        else if(age==PHOTO)filter=PICTURE;
        else if(age==VIDEO)filter=-1;
        else if(beat&&age<GIANT){
            // Draw without replacement. Give the temporal grid a long note
            // after its three seconds of history have been recorded.
            if(deck.isEmpty()){
                var rng=game.maps().level().getRandom();
                for(int i=0;i<RANDOM_FILTERS.size();i++)deck.add(rng.nextInt(i+1),i);
                deck.add(rng.nextInt(deck.size()+1),ATLAS);
                if(deck.getFirst()==filter)java.util.Collections.swap(deck,0,1);
                // Zero-based indices of long notes in each shuffled group.
                deck.add((note==1?5:Math.floorMod(3-note,3))+3*rng.nextInt(4),GRID);
            }
            filter=deck.removeFirst();
        }else return false;
        return true;
    }

    private void action(ServerPlayer owner){
        if(age==ACTION){
            // Share the original ten actors across viewpoints, including free spectator cameras.
            var centers=new ArrayList<Vec3>();
            if(owner!=null)centers.add(owner.position());
            for(var viewer:game.server().getPlayerList().getPlayers()){
                if(viewer==owner||!viewers.contains(viewer.getUUID())||viewer.level()!=game.maps().level())continue;
                var camera=viewer.getCamera();
                if(camera.level()!=viewer.level()||camera.isRemoved())continue;
                var pos=camera.position();
                if(centers.stream().noneMatch(center->center.distanceToSqr(pos)<4))centers.add(pos);
            }
            if(centers.isEmpty())centers.add(game.maps().look());
            for(int i=0;i<10;i++){
                var center=centers.get(i%centers.size());
                float yaw=i*36;
                var at=center.add(Vec3.directionFromRotation(0,yaw).scale(6)).add(0,1.3,0);
                var actor=game.items().stalin().victoryActor(at,yaw);
                if(actor!=null)squad.add(actor);
            }
        }
        if(age==TRANSFORM){
            for(var mob:squad){
                if(mob.isAlive()&&bake(mob,CAKE))transformed++;
                else mob.discard();
            }
            squad.clear();
        }else for(int i=(age-ACTION)%5;i<squad.size();i+=5){
            game.items().ak47().victoryShot(squad.get(i));
            shots++;
        }
    }

    private void finale(){
        switch(age){
            case 347 -> compression.small();
            case 387 -> buildings.roofHouse();
            case 447 -> buildings.fillRoofHouse();
            case 507 -> buildings.nearHouses();
            case 547 -> compression.large();
            case GIANT -> compression.giant();
            case 707 -> buildings.surfaceHouses();
            case LIBERTY -> {
                // Sample before scattering removes the top of the giant. Keep the display on
                // the scene holder for late spectators, skip and normal cleanup.
                var pedestal=new Vec3(.5,buildings.surfaceAtCenter()-4,.5);
                var statue=new ItemDisplayElement(model(STATUE));
                statue.setItemDisplayContext(ItemDisplayContext.NONE);
                statue.setBillboardMode(Display.BillboardConstraints.FIXED);
                statue.setOffset(pedestal.subtract(holder.getPos()));
                statue.setViewRange(64);
                statue.setDisplaySize(0,0);
                holder.addElement(statue);
                compression.scatter();
            }
        }
        compression.tick();
        if(age>=767&&age<847&&(age-767)%5==0)buildings.pillar();
        if(age>=807&&age<=TRANSFORM){
            var owner=game.server().getPlayerList().getPlayer(winner);
            if(owner!=null&&owner.level()!=game.maps().level())owner=null;
            if(age<ACTION){
                if(owner!=null)buildings.falling(owner);
            }else action(owner);
        }
    }

    public record CompressionStats(int diameter,int smallLift,int largeLift,int localMoves,
                                   int firstLocal,int firstGiant,int firstScatter,int finishedShell,
                                   int outerSize,int outerMoved,int peakQueue,int peakHistory,
                                   int giantTicks,long giantNanos,int minFlightSq,int maxFlightSq,int scatterDirections){}
    public record Progress(int small,int moved,int giant,int scattered,int peakMoves,long maxNanos,
                           int filled,int pillars,int falling,int shots,int transformed,CompressionStats compression){}
    public Progress progress(){
        return new Progress(compression.smallCount(),compression.moved(),compression.giantMoved(),
                compression.scattered(),compression.peakMoves(),compression.worstTickNanos(),
                buildings.filledHouses(),buildings.pillarCount(),buildings.fallingCount(),shots,transformed,compression.stats());
    }

    /** Returns true exactly once on the vocal cue to settle any open shop rolls. */
    public boolean tick(){
        if(!active())return false;
        if(game.stage()!=GameController.Stage.ENDING){stop();return false;}
        age++;
        if(age>=DURATION){stop();return false;}
        boolean wasAtlas=filter==ATLAS;
        boolean pulse=advanceFilter();
        for(var player:game.server().getPlayerList().getPlayers()){
            if(pulse)applyFilter(player);
            repair(player);
            if(age>=ITEMS&&age<ITEMS+20)gallery.items(player);
            if(age==ITEMS+20)gallery.clearItems(player);
            // The first paintings now appear behind the foreground photos.
            // Keep the same 40 paintings and leave the completed grid on view.
            if(age>=PAINTINGS&&age<PAINTINGS+40)gallery.paintings(player);
            if(age==GALLERY)gallery.replace(player);
        }
        if(wasAtlas!=(filter==ATLAS))AtlasGlitchSignal.tick(game.server());
        if(pulse||age<=170||age>=SPIN||age%10==0){updateSignal();holder.tick();}
        if(age>=RECIPE&&age<RECIPE_END&&(age-RECIPE)%3==0)buildings.house();
        if(age==RECIPE||!pending.isEmpty())replaceMobs();
        if(age==204||age==299)buildings.mansion();
        finale();
        buildings.tick();
        return age==CLOSE_SHOP;
    }

    public void closeMenus(){
        for(var player:game.server().getPlayerList().getPlayers()){
            player.closeContainer();
            player.connection.send(ClientboundClearDialogPacket.INSTANCE);
        }
    }

    private void clear(ServerPlayer player){
        gallery.clear(player);
        if(holdsSkip(player)){
            player.getInventory().setItem(SLOT,ItemStack.EMPTY);
            player.inventoryMenu.broadcastChanges();
        }
        releaseFilter(player);
        player.sendPostEffects();
        player.connection.send(new ClientboundStopSoundPacket(TRACK,SoundSource.MASTER));
    }

    public void stop(){
        if(!active())return;
        for(var player:game.server().getPlayerList().getPlayers())if(viewers.contains(player.getUUID()))clear(player);
        viewers.clear();
        applied.clear();
        if(filter==ATLAS)AtlasGlitchSignal.tick(game.server());
        gallery.clearAll();
        squad.forEach(Mob::discard);
        squad.clear();
        pending.clear();
        cakes.forEach(Display.ItemDisplay::discard);
        cakes.clear();
        buildings.stop();
        compression.stop();
        compression=null;
        buildings=null;
        holder.destroy();
        holder=null;signal=null;
        winner=null;
    }
}
