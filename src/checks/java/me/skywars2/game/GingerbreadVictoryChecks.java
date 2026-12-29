package me.skywars2.game;

import eu.pb4.sgui.api.SguiUtils;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Objects;
import me.skywars2.SkyWars2;
import me.skywars2.game.gui.GameMenus;
import me.skywars2.game.gui.GingerbreadVictory;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Last suite of a disposable match. Real server ticks drive the show, cold loads and the normal lobby reset. */
public final class GingerbreadVictoryChecks {
    private static final Identifier MUSIC=Identifier.parse("skywars2:gingerbread.win");
    private static final Identifier SHOT=Identifier.parse("minecraft:lbcsounds.shot");
    private static final Identifier SKIP=Identifier.parse("lbc:gingerbread_skip");
    private static Fixture running;
    private GingerbreadVictoryChecks(){}

    private static void require(boolean value,String why){
        if(!value)throw new IllegalStateException("Gingerbread victory: "+why);
    }

    private static Field field(String name)throws ReflectiveOperationException{
        var field=GameController.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    public static void run(GameController game){
        require(running==null&&game.playing(),"exclusive active match");
        running=new Fixture(game);
    }

    public static void tick(GameController game){
        if(running==null)return;
        var f=running;
        try{
            if(!f.step())return;
            running=null;
            f.close();
            SkyWars2.LOGGER.info("[check] PASS gingerbread (audio, skip, menu, {} houses, mansions {}/{}, 20 items + 40 paintings per viewer, natural lobby, {})",f.houses,f.firstTick,f.secondTick,f.progress);
        }catch(Throwable failure){
            running=null;
            try{f.close();}catch(Throwable cleanup){failure.addSuppressed(cleanup);}
            SkyWars2.LOGGER.error("[check] FAIL gingerbread",failure);
        }
    }

    private static final class Listener implements AutoCloseable {
        final ServerPlayer player;
        final RegenerationBeltChecks.ScheduledClient client;
        final boolean wasDebug;
        int plays,stops,clears,paintings,displays;
        Identifier filter;
        Listener(GameController game,String name){
            player=Objects.requireNonNull(game.server().getPlayerList().getPlayer(GameChecks.offlineUuid(name)));
            require(player.isAlive()&&player.level()==game.maps().level(),"living "+name);
            wasDebug=player.entityTags().contains("skywars2.debug_perks");
            client=new RegenerationBeltChecks.ScheduledClient(game,player);
            player.closeContainer();
            player.setGameMode(GameType.CREATIVE);
            player.getAbilities().flying=true;
            player.onUpdateAbilities();
            player.setDeltaMovement(Vec3.ZERO);
            player.getInventory().clearContent();
            player.getInventory().setSelectedSlot(8);
        }
        void sample(){
            client.acknowledge();
            for(var packet:SmokeVolumeChecks.flatten(client.packets())){
                if(packet instanceof ClientboundAddEntityPacket add){
                    if(add.getType()==EntityTypes.PAINTING)paintings++;
                    if(add.getType()==EntityTypes.ITEM_DISPLAY)displays++;
                }
                if(packet instanceof ClientboundSoundPacket p&&MUSIC.equals(p.getSound().value().location()))plays++;
                if(packet instanceof ClientboundSoundEntityPacket p&&MUSIC.equals(p.getSound().value().location()))plays++;
                if(packet instanceof ClientboundSoundPacket p)require(!SHOT.equals(p.getSound().value().location()),"silent victory tracer");
                if(packet instanceof ClientboundSoundEntityPacket p)require(!SHOT.equals(p.getSound().value().location()),"silent victory actor");
                if(packet instanceof ClientboundStopSoundPacket p&&MUSIC.equals(p.getName()))stops++;
                if(packet instanceof net.minecraft.network.protocol.common.ClientboundClearDialogPacket)clears++;
                if(packet instanceof net.minecraft.network.protocol.common.ClientboundPostEffectsPacket p)
                    filter=p.postEffects().stream().filter(id->id.toString().startsWith("skywars2:gingerbread/")
                            ||id.toString().equals("lbc:time_stop_freeze")||id.toString().equals("minecraft:creeper")
                            ||id.toString().equals("minecraft:spider")||id.toString().equals("lbc:atlas_glitch")).findFirst().orElse(null);
            }
            client.packets().clear();
        }
        @Override public void close(){
            try{
                player.closeContainer();
                if(!wasDebug)player.entityTags().remove("skywars2.debug_perks");
            }finally{client.close();}
        }
    }

    private static final class Fixture implements AutoCloseable {
        final GameController game;
        final int started;
        Listener owner,viewer;
        Cow cow;
        int firstTick,secondTick,houses,lowerRoof;
        Identifier lastFilter;
        final java.util.Set<Identifier> seenFilters=new java.util.HashSet<>();
        boolean removedSkip,restoredSkip,shopOpened,checkedShop;
        GingerbreadVictory.Progress progress;
        eu.pb4.polymer.virtualentity.api.ElementHolder sceneHolder;
        int centerTop;
        Fixture(GameController game){this.game=game;started=game.server().getTickCount();}

        void start()throws ReflectiveOperationException{
            owner=new Listener(game,"TestAlpha");
            viewer=new Listener(game,"TestBeta");
            var level=game.maps().level();
            cow=new Cow(EntityTypes.COW,level);
            cow.setNoGravity(true);
            cow.setNoAi(true);
            cow.setPos(owner.player.position().add(0,3,0));
            require(level.addFreshEntity(cow),"victory mob witness");
            field("stage").set(game,GameController.Stage.ENDING);
            field("finishTicks").setInt(game,GingerbreadVictory.DURATION);
            field("victoryWinner").set(game,owner.player.getUUID());
            game.gingerbread().start(owner.player);
            require(game.gingerbread().active(),"scene started");
            owner.sample();
            viewer.sample();
            game.skipGingerbread(owner.player,InteractionHand.MAIN_HAND);
            owner.sample();
            viewer.sample();
            require(!game.gingerbread().active()&&field("finishTicks").getInt(game)==1&&owner.stops>0&&viewer.stops>0,
                    "winner skip stops both tracks and requests normal cleanup");
            owner.plays=viewer.plays=owner.stops=viewer.stops=0;
            field("finishTicks").setInt(game,GingerbreadVictory.DURATION);
            game.gingerbread().start(owner.player);
        }

        int centralRoof(){
            var level=game.maps().level();
            int y=level.getMinY();
            for(int x=-16;x<16;x+=2)for(int z=-16;z<16;z+=2){
                var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
                require(chunk!=null,"central footprint remains resident");
                y=Math.max(y,chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15));
            }
            return y;
        }

        boolean step()throws ReflectiveOperationException{
            if(owner==null){start();return false;}
            owner.sample();
            viewer.sample();
            var scene=game.gingerbread();
            if(!scene.active()){
                require(sceneHolder!=null&&sceneHolder.getAttachment()==null&&sceneHolder.getWatchingPlayers().isEmpty(),
                        "statue retired with victory holder");
                require(progress!=null&&scene.age()==GingerbreadVictory.DURATION
                        &&(game.stage()==GameController.Stage.LOADING||game.stage()==GameController.Stage.LOBBY),
                        "natural lobby transition at cue");
                require(owner.stops>0&&viewer.stops>0&&owner.filter==null&&viewer.filter==null,"sound and filters cleared");
                return true;
            }
            int age=scene.age();
            require(game.server().getTickCount()-started<1250&&age<GingerbreadVictory.DURATION,
                    "show deadline, age="+age+" houses="+scene.housesPlaced()+" mansions="+scene.mansionsPlaced());
            var winner=owner.player;
            if(age>=3&&!removedSkip){
                require(scene.holdsSkip(winner)&&SKIP.equals(winner.getInventory().getItem(8).get(DataComponents.ITEM_MODEL)),
                        "native skip model in last hotbar slot");
                require(!scene.holdsSkip(viewer.player),"only winner holds the skip button");
                game.skipGingerbread(viewer.player,InteractionHand.MAIN_HAND);
                require(scene.active(),"viewer cannot skip the ceremony");
                winner.getInventory().setItem(8,ItemStack.EMPTY);
                removedSkip=true;
                return false;
            }
            if(removedSkip&&!restoredSkip){
                require(scene.holdsSkip(winner),"missing skip button restored the next tick");
                restoredSkip=true;
            }
            if(age==47||age==56||age==66){
                require(owner.filter!=null&&owner.filter.equals(viewer.filter)&&!owner.filter.equals(lastFilter),
                        "matching fresh filter on each of the first three notes at "+age);
                lastFilter=owner.filter;
            }
            if(age==88)require(lastFilter!=null&&lastFilter.equals(owner.filter),"third note holds its filter");
            if(age>=240&&!shopOpened){
                require(!scene.closedShop(),"shop remains available before its cue");
                var compass=(ItemStack)field("lobbyCompass").get(game);
                for(var listener:List.of(owner,viewer)){
                    listener.clears=0;
                    var player=listener.player;
                    player.getInventory().setItem(GameController.MENU_COMPASS_SLOT,compass.copy());
                    game.menus().openDebug(player);
                    game.menus().open(player,GameMenus.Page.KEY_SHOP);
                    require(SguiUtils.getCurrentGui(player)!=null,"open actual shop on participant");
                }
                shopOpened=true;
            }
            if(shopOpened&&scene.closedShop()&&!checkedShop){
                for(var listener:List.of(owner,viewer)){
                    var player=listener.player;
                    require(age==255&&listener.clears>0&&SguiUtils.getCurrentGui(player)==null,"shop and dialog close on cue");
                    require(player.getInventory().getItem(GameController.MENU_COMPASS_SLOT).isEmpty(),"menu compass removed");
                }
                require(scene.holdsSkip(winner),"shop cleanup preserves skip");
                checkedShop=true;
            }
            if(firstTick==0&&scene.mansionsPlaced()>=1){firstTick=age;lowerRoof=centralRoof();}
            if(secondTick==0&&scene.mansionsPlaced()==2){
                secondTick=age;
                require(firstTick<secondTick&&centralRoof()>lowerRoof+8,"second mansion rises above first roof");
            }
            if(age<667&&owner.filter!=null)seenFilters.add(owner.filter);
            if(age==820){
                viewer.player.setGameMode(GameType.SPECTATOR);
                viewer.player.teleportTo(winner.getX(),winner.getY()+24,winner.getZ());
            }
            if(age==828){
                require(viewer.player.isSpectator()&&viewer.player.distanceToSqr(winner)>16*16,"separate spectator viewpoint");
                for(var listener:List.of(owner,viewer)){
                    var nearby=game.maps().level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
                            listener.player.getBoundingBox().inflate(8),mob->mob.getType()==EntityTypes.ZOMBIFIED_PIGLIN);
                    require(nearby.size()==5,"five victory actors per viewpoint, actual="+nearby.size());
                }
            }
            if(age==667){
                require(seenFilters.size()==17,"all random post chains appeared before the giant: "+seenFilters);
                for(String excluded:List.of("lbc:time_stop_freeze","skywars2:gingerbread/photo_freeze",
                        "skywars2:gingerbread/photo","skywars2:gingerbread/nausea_16"))
                    require(!seenFilters.contains(Identifier.parse(excluded)),"unexpected random filter "+excluded);
                for(String id:List.of("lbc:atlas_glitch","minecraft:creeper","minecraft:spider","skywars2:gingerbread/blur",
                        "skywars2:gingerbread/heat","skywars2:gingerbread/contrast_16",
                        "skywars2:gingerbread/fried_16","skywars2:gingerbread/bright_16"))
                    require(seenFilters.contains(Identifier.parse(id)),"missing "+id);
            }
            if(age>=667&&age<907||age>=1127)require(owner.filter==null&&viewer.filter==null,"clear filters during giant and gallery");
            if(age==920||age==935){
                String name=age==920?"photo_freeze":"photo";
                require(Identifier.parse("skywars2:gingerbread/"+name).equals(owner.filter)&&owner.filter.equals(viewer.filter),
                        "forced filter "+name+" at "+age);
            }
            if(age==970)require(owner.filter==null&&viewer.filter==null,"video resumes after freeze");
            if(age==1006){
                var member=GingerbreadVictory.class.getDeclaredField("holder");
                member.setAccessible(true);
                sceneHolder=(eu.pb4.polymer.virtualentity.api.ElementHolder)member.get(scene);
                require(sceneHolder.getElements().size()==1,"only the signal before the liberty cue");
                centerTop=game.maps().level().getHeight(Heightmap.Types.WORLD_SURFACE,0,0);
            }
            if(age>=1007){
                require(owner.filter==null&&viewer.filter==null,"no negative during the finale");
                require(sceneHolder.getElements().size()==2,"one statue until cleanup");
                if(age==1007){
                    var statue=(eu.pb4.polymer.virtualentity.api.elements.ItemDisplayElement)sceneHolder.getElements().getLast();
                    require(Identifier.parse("skywars2:gingerbread_liberty").equals(statue.getItem().get(DataComponents.ITEM_MODEL)),
                            "liberty model on cue");
                    var pos=sceneHolder.getPos().add(statue.getOffset());
                    require(pos.x==.5&&pos.z==.5&&pos.y==centerTop-4,"central pedestal four blocks deep, actual "+pos+" top "+centerTop);
                }
            }
            if(age==1066){
                require(owner.paintings==0&&viewer.paintings==0,"no paintings before cue");
                owner.displays=viewer.displays=0;
            }
            if(age==1067)require(owner.paintings==1&&viewer.paintings==1,"first painting one second sooner");
            if(age==1086)require(owner.displays>=20&&viewer.displays>=20,"private item grids");
            if(age==1106){
                require(owner.paintings==40&&viewer.paintings==40,"completed original gallery");
                owner.displays=viewer.displays=0;
            }
            if(age==1146)require(owner.displays==0&&viewer.displays==0,"hold the original paintings");
            if(age==1147)require(owner.displays==40&&viewer.displays==40,"replace all paintings one second later");
            if(age!=1206)return false;
            progress=scene.progress();
            SkyWars2.LOGGER.info("[check] gingerbread {} gallery {}/{} displays {}/{}",progress,owner.paintings,viewer.paintings,owner.displays,viewer.displays);
            require(owner.paintings==40&&viewer.paintings==40&&owner.displays>=40&&viewer.displays>=40,"paintings and replacements");
            require(progress.small()>0&&progress.small()<=16&&progress.giant()>0&&progress.scattered()>0,"compression and scatter");
            var compression=progress.compression();
            require(compression.diameter()==200&&compression.smallLift()==7&&compression.largeLift()==7,
                    "200-block giant and both intermediate centres seven above ground");
            require(compression.outerSize()==60192&&compression.outerMoved()>0
                    &&compression.outerMoved()<=compression.outerSize(),"exact six-neighbour shell before interior");
            require(compression.finishedShell()-compression.firstGiant()>=119
                    &&compression.finishedShell()<compression.firstScatter(),
                    "giant surface grows for six seconds and completes before dispersal");
            require(compression.localMoves()>0&&compression.localMoves()+progress.giant()==progress.moved()
                    &&compression.peakHistory()==progress.giant()&&progress.scattered()<=progress.giant(),
                    "only collected giant blocks are scattered");
            require(compression.firstLocal()>=347&&compression.firstLocal()<667
                    &&compression.firstGiant()>=667&&compression.firstGiant()<1007
                    &&compression.firstScatter()>=1007&&compression.firstScatter()<=age,
                    "compression and scatter start on the correct cues");
            require(compression.minFlightSq()>=1&&compression.maxFlightSq()<=400
                    &&compression.scatterDirections()==255,"scatter 1 to 20 blocks in all eight octants");
            // The giant queues one chunk. The widest local search is 36 by 36.
            require(compression.peakQueue()<=36*36&&compression.giantTicks()>0&&compression.giantNanos()>0,
                    "bounded column work queue and measured giant tick cost");
            require(progress.pillars()==16&&progress.falling()==20&&progress.filled()==14,"houses, pillars and rain");
            require(progress.shots()>=10&&progress.transformed()==10,"squad firing and conversion");
            houses=scene.housesPlaced();
            require(houses==21&&checkedShop&&restoredSkip&&cow.isRemoved(),"houses, mob replacement, shop and skip cues");
            require(owner.plays==1&&viewer.plays==1,"one opening sound each, actual="+owner.plays+"/"+viewer.plays);
            require(secondTick>0&&scene.holdsSkip(winner),"both mansions and skip through the last scene");
            return false;
        }

        @Override public void close()throws ReflectiveOperationException{
            try{
                game.gingerbread().stop();
                if(game.stage()==GameController.Stage.ENDING)field("finishTicks").setInt(game,1);
                if(cow!=null&&!cow.isRemoved())cow.discard();
            }finally{
                try{if(owner!=null)owner.close();}
                finally{if(viewer!=null)viewer.close();}
            }
        }
    }
}
