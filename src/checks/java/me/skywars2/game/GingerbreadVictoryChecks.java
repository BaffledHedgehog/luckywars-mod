package me.skywars2.game;

import eu.pb4.sgui.api.SguiUtils;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Objects;
import me.skywars2.SkyWars2;
import me.skywars2.game.gui.GameMenus;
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
            SkyWars2.LOGGER.info("[check] PASS gingerbread (native audio start/stop for both clients, skip repair and authorization, menu closure, {} houses, two centered mansions at ticks {}/{}, skip to lobby)",f.houses,f.firstTick,f.secondTick);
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
        int plays,stops,clears;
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
                if(packet instanceof ClientboundSoundPacket p&&MUSIC.equals(p.getSound().value().location()))plays++;
                if(packet instanceof ClientboundSoundEntityPacket p&&MUSIC.equals(p.getSound().value().location()))plays++;
                if(packet instanceof ClientboundStopSoundPacket p&&MUSIC.equals(p.getName()))stops++;
                if(packet instanceof net.minecraft.network.protocol.common.ClientboundClearDialogPacket)clears++;
                if(packet instanceof net.minecraft.network.protocol.common.ClientboundPostEffectsPacket p)
                    filter=p.postEffects().stream().filter(id->id.toString().startsWith("skywars2:gingerbread/")).findFirst().orElse(null);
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
        boolean removedSkip,restoredSkip,shopOpened,checkedShop,skipped;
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
            field("finishTicks").setInt(game,1200);
            field("victoryWinner").set(game,owner.player.getUUID());
            game.gingerbread().start(owner.player);
            require(game.gingerbread().active(),"scene started");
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
            if(skipped){
                require(!scene.active()&&(game.stage()==GameController.Stage.LOADING||game.stage()==GameController.Stage.LOBBY),
                        "real ending loop retires on next tick");
                return true;
            }
            int age=scene.age();
            require(game.server().getTickCount()-started<1150&&scene.active()&&age<=1100,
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
            if(age<320||secondTick==0||scene.housesPlaced()<21)return false;
            houses=scene.housesPlaced();
            require(houses==21&&checkedShop&&restoredSkip&&cow.isRemoved(),"houses, mob replacement, shop and skip cues");
            require(owner.plays==1&&viewer.plays==1,"one opening sound each, actual="+owner.plays+"/"+viewer.plays);
            int stops=owner.stops,otherStops=viewer.stops;
            winner.getInventory().setSelectedSlot(8);
            game.skipGingerbread(winner,InteractionHand.MAIN_HAND);
            require(!scene.active()&&field("finishTicks").getInt(game)==1,"winner skip requests normal ending cleanup");
            owner.sample();
            viewer.sample();
            require(owner.stops>stops&&viewer.stops>otherStops,"skip sends both clients the music stop packet");
            require(owner.filter==null&&viewer.filter==null&&winner.getInventory().getItem(8).isEmpty(),
                    "skip clears both post effects and the winner control");
            skipped=true;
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
