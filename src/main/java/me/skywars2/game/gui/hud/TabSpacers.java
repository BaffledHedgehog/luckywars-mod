package me.skywars2.game.gui.hud;

import com.mojang.authlib.GameProfile;
import java.nio.charset.StandardCharsets;
import java.util.*;
import me.skywars2.mixin.visuals.IndividualNameplateMixin;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Action;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Entry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.GameType;

/** Packet-only rows: never ServerPlayers, world entities, profiles or scoreboard members. */
public final class TabSpacers {
    private static final Map<ServerGamePacketListenerImpl,List<UUID>> VIEWS=new IdentityHashMap<>();
    private static List<UUID> order=List.of();
    private static List<UUID> spacers=List.of();
    private static List<Entry> rows=List.of();
    private static final Comparator<ServerPlayer> PLAYER_ORDER=Comparator
            .comparingInt((ServerPlayer p)->-p.getTabListOrder())
            .thenComparingInt(p->p.isSpectator()?1:0)
            .thenComparing(p->p.getTeam()==null?"":p.getTeam().getName())
            .thenComparing(ServerPlayer::getScoreboardName,String.CASE_INSENSITIVE_ORDER);
    private TabSpacers(){}

    /** Match vanilla's twenty rows/column, with even columns so gaps never change phase. */
    private static int fillerCount(int players){
        if(players==0||players>40)return 0;
        int columns=(players*2+19)/20;
        int pairs=(players+columns-1)/columns;
        return columns*pairs*2-players;
    }
    private static UUID spacer(int index){return UUID.nameUUIDFromBytes(("skywars2:tab-spacer:"+index).getBytes(StandardCharsets.UTF_8));}
    private static ClientboundPlayerInfoUpdatePacket packet(EnumSet<Action> actions,List<Entry> entries){
        var result=new ClientboundPlayerInfoUpdatePacket(actions,List.of());
        ((IndividualNameplateMixin.PlayerInfoAccess)(Object)result).skywars2$entries(List.copyOf(entries));
        return result;
    }
    private static Entry player(ServerPlayer player,int position){
        return new Entry(player.getUUID(),player.getGameProfile(),true,0,player.gameMode.getGameModeForPlayer(),null,false,position,null);
    }
    private static void capture(List<ServerPlayer> players){
        var current=players.stream().map(ServerPlayer::getUUID).toList();
        if(!current.equals(order)){
            order=current;
            int count=fillerCount(players.size()),total=players.size()+count;
            var nextSpacers=new ArrayList<UUID>();var nextRows=new ArrayList<Entry>();
            if(count>0){
                int slot=0,index=0;
                // Leading gaps also clear the top of each column without spending extra TAB slots.
                for(var p:players){
                    UUID id=spacer(index++);nextSpacers.add(id);
                    nextRows.add(new Entry(id,new GameProfile(id," "),true,-1,GameType.SPECTATOR,Component.empty(),false,total-slot++,null));
                    nextRows.add(player(p,total-slot++));
                }
                // Padding keeps every column even (e.g. eleven people need 24 rows).
                while(index<count){
                    UUID id=spacer(index++);nextSpacers.add(id);
                    nextRows.add(new Entry(id,new GameProfile(id," "),true,-1,GameType.SPECTATOR,Component.empty(),false,total-slot++,null));
                }
            }else for(var p:players)nextRows.add(player(p,p.getTabListOrder()));
            spacers=List.copyOf(nextSpacers);rows=List.copyOf(nextRows);
        }
    }
    public static void tick(MinecraftServer server){
        var players=new ArrayList<>(server.getPlayerList().getPlayers());players.sort(PLAYER_ORDER);capture(players);
        VIEWS.keySet().removeIf(c->c.player.connection!=c||server.getPlayerList().getPlayer(c.player.getUUID())!=c.player);
        for(var p:players){
            var connection=p.connection;if(connection==null||!connection.hasClientLoaded())continue;
            var previous=VIEWS.get(connection);if(previous==order)continue;
            if(previous!=null){
                int count=fillerCount(previous.size());var obsolete=new ArrayList<UUID>();
                for(int i=spacers.size();i<count;i++)obsolete.add(spacer(i));
                if(!obsolete.isEmpty())connection.send(new ClientboundPlayerInfoRemovePacket(obsolete));
            }
            var added=rows.stream().filter(e->spacers.contains(e.profileId())).toList();
            if(!added.isEmpty())connection.send(packet(EnumSet.of(Action.ADD_PLAYER,Action.UPDATE_LISTED,Action.UPDATE_GAME_MODE,
                    Action.UPDATE_LATENCY,Action.UPDATE_DISPLAY_NAME,Action.UPDATE_LIST_ORDER,Action.UPDATE_HAT),added));
            if(!rows.isEmpty())connection.send(packet(EnumSet.of(Action.UPDATE_LIST_ORDER),rows));
            VIEWS.put(connection,order);
        }
    }
    static void forget(ServerPlayer player){VIEWS.keySet().removeIf(c->c.player==player);}
    static void stop(){VIEWS.clear();order=List.of();spacers=List.of();rows=List.of();}
}
