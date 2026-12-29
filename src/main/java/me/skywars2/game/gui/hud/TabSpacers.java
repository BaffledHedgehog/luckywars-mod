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
    private static final int LIMIT=80, STEP=9;
    private record Layout(List<UUID> people,List<Integer> positions,int total){
        int fillers(){return total-people.size();}
    }
    private static final Map<ServerGamePacketListenerImpl,Layout> VIEWS=new IdentityHashMap<>();
    private static List<UUID> order=List.of();
    private static List<FrameBounds> bounds=List.of();
    private static Layout layout;
    private static List<Entry> rows=List.of();
    private static List<Entry> fillers=List.of();
    private static final Comparator<ServerPlayer> PLAYER_ORDER=Comparator
            .comparingInt((ServerPlayer p)->-p.getTabListOrder())
            .thenComparingInt(p->p.isSpectator()?1:0)
            .thenComparing(p->p.getTeam()==null?"":p.getTeam().getName())
            .thenComparing(ServerPlayer::getScoreboardName,String.CASE_INSENSITIVE_ORDER);
    private TabSpacers(){}

    private static int edge(FrameBounds b,int slot,int height){
        int y=slot%height*STEP;
        return Math.max(0,-y-b.top())+Math.max(0,y+b.bottom()-height*STEP);
    }
    private static int overlap(List<FrameBounds> frames,int i,int last,int slot,int height){
        if(last<0||last/height!=slot/height)return 0;
        return Math.max(0,frames.get(i-1).bottom()-frames.get(i).top()-(slot-last)*STEP);
    }
    /** Vanilla recomputes column height from the final packet population. At each
     * height the earliest legal slot leaves the most room for the rest. */
    private static Layout plan(List<UUID> people,List<FrameBounds> frames){
        int n=people.size();
        if(n==0||n>=LIMIT)return new Layout(people,List.of(),n);
        for(int total=n;total<=LIMIT;total++){
            int height=Math.ceilDiv(total,Math.ceilDiv(total,20));
            var positions=new ArrayList<Integer>(n);
            int slot=0,last=-1;
            for(int i=0;i<n;i++){
                while(slot<total&&(edge(frames.get(i),slot,height)>0||overlap(frames,i,last,slot,height)>0))slot++;
                if(slot==total)break;
                positions.add(slot);last=slot++;
            }
            if(positions.size()==n)return new Layout(people,List.copyOf(positions),total);
        }
        // All smaller layouts fit inside four 20-row columns. With insufficient
        // space, minimize squared intrusion in pixels rather than losing people
        // or spending every available gap on the first few names.
        int[][] cost=new int[n][LIMIT],previous=new int[n][LIMIT];
        for(int i=0;i<n;i++){
            for(int slot=i;slot<=LIMIT-n+i;slot++){
                int best=i==0?0:Integer.MAX_VALUE;
                for(int last=i-1;last>=0&&last<slot;last++){
                    int intrusion=overlap(frames,i,last,slot,20);
                    int candidate=cost[i-1][last]+intrusion*intrusion;
                    if(candidate<best){best=candidate;previous[i][slot]=last;}
                }
                int clip=edge(frames.get(i),slot,20);
                cost[i][slot]=best+clip*clip;
            }
        }
        int end=n-1;
        for(int slot=n;slot<LIMIT;slot++)if(cost[n-1][slot]<cost[n-1][end])end=slot;
        var positions=new ArrayList<Integer>(n);
        for(int i=n-1;i>=0;i--){positions.add(end);end=previous[i][end];}
        // 77 entries already force a height of 20. No trailing padding beyond that is needed.
        return new Layout(people,List.copyOf(positions.reversed()),Math.max(77,positions.getFirst()+1));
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
    private static void capture(List<ServerPlayer> players,List<FrameBounds> frames){
        var current=players.stream().map(ServerPlayer::getUUID).toList();
        if(layout!=null&&current.equals(order)&&frames.equals(bounds))return;
        order=current;bounds=List.copyOf(frames);
        var next=plan(order,bounds);
        if(next.equals(layout))return;
        layout=next;
        var nextRows=new ArrayList<Entry>(layout.total());
        var nextFillers=new ArrayList<Entry>(layout.fillers());
        if(layout.fillers()==0){
            for(var p:players)nextRows.add(player(p,p.getTabListOrder()));
        }else{
            int index=0;
            for(int slot=0;slot<layout.total();slot++){
                int position=layout.total()-slot;
                if(index<players.size()&&layout.positions().get(index)==slot){
                    nextRows.add(player(players.get(index++),position));
                }else{
                    UUID id=spacer(slot-index);
                    var filler=new Entry(id,new GameProfile(id," "),true,-1,GameType.SPECTATOR,Component.empty(),false,position,null);
                    nextRows.add(filler);nextFillers.add(filler);
                }
            }
        }
        rows=List.copyOf(nextRows);
        fillers=List.copyOf(nextFillers);
    }
    private static void publish(ServerGamePacketListenerImpl connection){
        var previous=VIEWS.get(connection);
        if(previous==layout)return;
        int old=previous==null?0:previous.fillers();
        // Vanilla already sends list order on join. Restore it explicitly only
        // when this connection has previously seen a custom padded layout.
        if(old==0&&layout.fillers()==0){
            VIEWS.put(connection,layout);
            return;
        }
        if(old>layout.fillers()){
            var obsolete=new ArrayList<UUID>();
            for(int i=layout.fillers();i<old;i++)obsolete.add(spacer(i));
            connection.send(new ClientboundPlayerInfoRemovePacket(obsolete));
        }
        var reordered=rows;
        if(old<layout.fillers()){
            var added=fillers.subList(old,fillers.size());
            connection.send(packet(EnumSet.of(Action.ADD_PLAYER,Action.UPDATE_LISTED,Action.UPDATE_GAME_MODE,
                    Action.UPDATE_LATENCY,Action.UPDATE_DISPLAY_NAME,Action.UPDATE_LIST_ORDER,Action.UPDATE_HAT),added));
            // ADD_PLAYER already includes each new row's final list order.
            var inserted=new HashSet<UUID>();
            for(var entry:added)inserted.add(entry.profileId());
            reordered=rows.stream().filter(e->!inserted.contains(e.profileId())).toList();
        }
        if(!reordered.isEmpty())connection.send(packet(EnumSet.of(Action.UPDATE_LIST_ORDER),reordered));
        VIEWS.put(connection,layout);
    }
    public static void tick(MinecraftServer server){
        var players=new ArrayList<>(server.getPlayerList().getPlayers());players.sort(PLAYER_ORDER);
        capture(players,players.stream().map(FrameBounds::of).toList());
        VIEWS.keySet().removeIf(c->c.player.connection!=c||server.getPlayerList().getPlayer(c.player.getUUID())!=c.player);
        for(var p:players){
            var connection=p.connection;if(connection==null||!connection.hasClientLoaded())continue;
            publish(connection);
        }
    }
    static void forget(ServerPlayer player){VIEWS.keySet().removeIf(c->c.player==player);}
    static void stop(){VIEWS.clear();order=List.of();bounds=List.of();rows=List.of();fillers=List.of();layout=null;}
}
