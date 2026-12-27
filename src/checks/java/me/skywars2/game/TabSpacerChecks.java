package me.skywars2.game;

import com.mojang.authlib.GameProfile;
import java.util.*;
import me.skywars2.SkyWars2;
import me.skywars2.game.gui.hud.TabSpacers;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Action;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Entry;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/** Native protocol round-trip and vanilla column layout oracle, without adding world entities. */
public final class TabSpacerChecks {
    private static void require(boolean value,String why){if(!value)throw new IllegalStateException("TAB spacer: "+why);}
    @SuppressWarnings("unchecked")
    public static void run(GameController game){
        var server=game.server();var owner=Objects.requireNonNull(server.getPlayerList().getPlayer(GameChecks.offlineUuid("TestAlpha")));
        var before=List.copyOf(server.getPlayerList().getPlayers());
        try(var client=new RegenerationBeltChecks.ScheduledClient(game,owner)){
            var capture=TabSpacers.class.getDeclaredMethod("capture",List.class);capture.setAccessible(true);
            var rowField=TabSpacers.class.getDeclaredField("rows");rowField.setAccessible(true);
            var packet=TabSpacers.class.getDeclaredMethod("packet",EnumSet.class,List.class);packet.setAccessible(true);
            var reset=TabSpacers.class.getDeclaredMethod("stop");reset.setAccessible(true);
            var population=new ArrayList<ServerPlayer>();
            for(int i=0;i<41;i++)population.add(new ServerPlayer(server,owner.level(),
                    new GameProfile(GameChecks.offlineUuid("SpacerCheck"+i),"SpacerCheck"+i),ClientInformation.createDefault()));
            for(int n=0;n<=41;n++){
                capture.invoke(null,population.subList(0,n));
                var rows=(List<Entry>)rowField.get(null);
                require(rows.size()<=80,"native maximum80 cannot truncate a real person");
                var raw=(ClientboundPlayerInfoUpdatePacket)packet.invoke(null,EnumSet.of(Action.ADD_PLAYER,Action.UPDATE_LISTED,
                        Action.UPDATE_GAME_MODE,Action.UPDATE_LATENCY,Action.UPDATE_DISPLAY_NAME,Action.UPDATE_LIST_ORDER,Action.UPDATE_HAT),rows);
                var wire=new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),server.registryAccess());
                List<Entry> decoded;
                try{ClientboundPlayerInfoUpdatePacket.STREAM_CODEC.encode(wire,raw);decoded=ClientboundPlayerInfoUpdatePacket.STREAM_CODEC.decode(wire).entries();require(!wire.isReadable(),"complete native packet consumed");}
                finally{wire.release();}
                var sorted=new ArrayList<>(decoded);sorted.sort(Comparator.comparingInt(Entry::listOrder).reversed());
                require(new HashSet<>(sorted.stream().map(Entry::profileId).toList()).size()==sorted.size(),"unique wire identities");
                var people=new HashSet<>(population.subList(0,n).stream().map(ServerPlayer::getUUID).toList());
                require(sorted.stream().filter(e->people.contains(e.profileId())).count()==n,"every real player retained");
                if(n>40){require(sorted.size()==n,"above40 removes gaps instead of hiding players");continue;}
                // This is the actual vanilla loop, deliberately independent of the planner formula.
                int columns=1,rowsPerColumn=sorted.size();while(rowsPerColumn>20)rowsPerColumn=(sorted.size()+ ++columns-1)/columns;
                require(rowsPerColumn%2==0,"even column height at population "+n);
                for(int i=0;i<sorted.size();i++){
                    var row=sorted.get(i);boolean real=people.contains(row.profileId());
                    if(i%rowsPerColumn==0)require(!real,"each column starts with an empty row at population "+n);
                    if(real)require((i%rowsPerColumn)%2==1 && row.profileId().equals(population.get(i/2).getUUID()),
                            "one leading gap per player, preserving roster order at population "+n);
                    else require(row.listed()&&row.gameMode()==GameType.SPECTATOR&&row.latency()<0
                            &&row.displayName()!=null&&row.displayName().getString().isEmpty()&&!row.showHat(),"empty spectator rows suppress scores and use hidden unknown-ping sprite");
                }
            }
            reset.invoke(null);client.packets().clear();TabSpacers.tick(server);
            require(client.packets().stream().anyMatch(p->p instanceof ClientboundPlayerInfoUpdatePacket info&&info.actions().contains(Action.ADD_PLAYER)),"actual connection receives filler initialization");
            int sent=client.packets().size();TabSpacers.tick(server);require(client.packets().size()==sent,"unchanged tick sends no packets");
            try(var reconnected=new RegenerationBeltChecks.ScheduledClient(game,owner)){
                TabSpacers.tick(server);require(reconnected.packets().stream().anyMatch(p->p instanceof ClientboundPlayerInfoUpdatePacket info&&info.actions().contains(Action.ADD_PLAYER)),"replacement connection receives fillers despite same UUID");
            }
            require(server.getPlayerList().getPlayers().equals(before),"packet fillers never enter the real online list");
            reset.invoke(null);TabSpacers.tick(server);
            SkyWars2.LOGGER.info("[check] PASS tab-spacers (native packet round-trip0..41;80entry limit; vanilla column parity; no hidden real players; unchanged tick no packets; same UUID reconnect; no world players)");
        }catch(Exception error){throw new IllegalStateException("Native TAB spacer qualification",error);}
    }
}
