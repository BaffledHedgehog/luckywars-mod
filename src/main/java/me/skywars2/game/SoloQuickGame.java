package me.skywars2.game;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import me.skywars2.SkyWars2;
import me.skywars2.game.entities.bots.LbcCarpetBots;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** One admission transaction per arena. The only server-wide resource is player names. */
final class SoloQuickGame {
    private final GameController game;
    private final Set<UUID> created = new LinkedHashSet<>();
    private UUID host;
    private String map;
    private int capacity, mode, next, remaining;
    private boolean broken, running, defeated;

    SoloQuickGame(GameController game){this.game=game;}
    boolean pending(){return host!=null && !running;}
    boolean owns(ServerPlayer player){return player.getUUID().equals(host);}
    void died(){defeated=true;}

    void request(ServerPlayer player){
        if(!LbcCarpetBots.available()){
            player.sendSystemMessage(Component.translatableWithFallback("skywars2.quick.no_carpet",
                    "Для игры с ботами на сервере нужен Carpet.").withStyle(ChatFormatting.RED));
            return;
        }
        mode=game.config().gameMode;
        broken=game.config().broken;
        var choices=game.maps().quickStartCandidates(2,broken,mode>=3);
        if(choices.isEmpty()){
            failure(player);
            return;
        }
        var chosen=choices.get(ThreadLocalRandom.current().nextInt(choices.size()));
        if(!game.selectMap(player,chosen.id(),broken))return;
        host=player.getUUID();
        map=chosen.id();
        capacity=chosen.playerCapacity();
        next=1;
        remaining=200+capacity*3;
        player.closeContainer();
    }

    /** Return true to reset the arena outside the native death/disconnect iterators. */
    boolean tick(boolean loading){
        if(host==null)return false;
        var player=game.member(host);
        if(running){
            if(game.stage()==GameController.Stage.ENDING)return false;
            if(defeated || player==null){
                if(defeated && player!=null)game.announce(Component.translatableWithFallback(
                        "skywars2.quick.plastic_won","Пластмассовый мир победил...").withStyle(ChatFormatting.RED));
                return true;
            }
            return false;
        }
        if(player==null || !game.inLobby() || !map.equals(game.config().mapId) ||
                mode!=game.config().gameMode || broken!=game.config().broken || !game.mayControlMatch(player)){
            clear();return false;
        }
        // A second human cancels automatic filling. Never evict that player or an operator's fake.
        if(game.roster().size()!=created.size()+1 || game.roster().stream()
                .anyMatch(p->!owns(p) && !(created.contains(p.getUUID()) && LbcCarpetBots.bot(p)))){
            clear();return false;
        }
        if(loading)return false;
        if(!game.selectedMapReady() || --remaining<0){failure(player);return false;}
        if(created.size()<capacity-1){
            try{spawn(player);}
            catch(RuntimeException error){
                SkyWars2.LOGGER.error("Could not fill quick match on {}",map,error);
                failure(player);
            }
            return false;
        }
        // At least one real tick has elapsed since the final join. Check the actual
        // roster and bodies again, including their destination after dimension changes.
        for(var id:created){
            var bot=game.member(id);
            if(bot==null || !LbcCarpetBots.bot(bot) || !bot.isAlive() || bot.isRemoved() ||
                    bot.level()!=game.maps().level() || !bot.connection.hasClientLoaded())return false;
        }
        if(!game.canStart(player)){failure(player);return false;}
        running=true;
        game.requestStart(player,false);
        if(game.inLobby())failure(player);
        return false;
    }

    private void spawn(ServerPlayer player){
        var list=game.server().getPlayerList();
        while(next<=99){
            String name="botfurryfemboy"+next++;
            var id=UUID.nameUUIDFromBytes(("skywars2:quick:"+name).getBytes(StandardCharsets.UTF_8));
            if(list.getPlayerByName(name)!=null || list.getPlayer(id)!=null)continue;
            created.add(id);
            var bot=LbcCarpetBots.connect(game,name,id,player);
            if(game.member(id)!=bot)throw new IllegalStateException("Wrong arena for "+name);
            return;
        }
        throw new IllegalStateException("No free quick-game names");
    }

    private void failure(ServerPlayer player){
        clear();
        player.sendSystemMessage(Component.translatableWithFallback("skywars2.quick.failed",
                "Не удалось заполнить карту ботами. Игра отменена.").withStyle(ChatFormatting.RED));
    }

    void clear(){
        host=null;
        running=false;
        defeated=false;
        var ids=Set.copyOf(created);
        created.clear();
        for(var id:ids){
            var bot=game.server().getPlayerList().getPlayer(id);
            if(bot!=null)LbcCarpetBots.disconnectFake(bot,Component.translatable("multiplayer.disconnect.generic"));
        }
    }
}
