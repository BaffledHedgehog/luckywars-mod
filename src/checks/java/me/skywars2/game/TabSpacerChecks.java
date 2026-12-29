package me.skywars2.game;

import com.mojang.authlib.GameProfile;
import java.util.*;
import me.skywars2.SkyWars2;
import me.skywars2.game.gui.hud.FrameBounds;
import me.skywars2.game.gui.hud.TabSpacers;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Action;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Entry;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.GameType;

/** Native protocol round-trip and vanilla column layout oracle, without adding world entities. */
public final class TabSpacerChecks {
    private static void require(boolean value,String why){if(!value)throw new IllegalStateException("TAB spacer: "+why);}
    private static final FrameBounds PLAIN=new FrameBounds(0,8),COMMON=new FrameBounds(-2,10),TALL=new FrameBounds(-10,16);
    private static void contrast(){
        int samples=0;
        String nick="TestAlpha";
        for(var color:EnumSet.range(net.minecraft.ChatFormatting.BLACK,net.minecraft.ChatFormatting.WHITE)){
            var raw=net.minecraft.network.chat.Component.empty().withStyle(color)
                    .append(net.minecraft.network.chat.Component.literal(nick));
            for(int id=0;id<=35;id++){
                var name=me.skywars2.game.gui.hud.LbcNameplates.tabName(raw,nick,id);
                var child=name.getSiblings().getFirst();
                var inherited=child.getStyle().applyTo(name.getStyle());
                require(name.getString().equals(nick)&&inherited.getShadowColor()==0,"no displaced TAB shadow");
                require(inherited.getColor().equals(raw.getStyle().getColor()),"preserve inherited team RGB");
                boolean stable=(id==28||id==30||id==35)&&switch(color){
                    case BLACK,DARK_BLUE,DARK_GREEN,DARK_AQUA,DARK_RED,DARK_PURPLE,GRAY,DARK_GRAY,BLUE,RED,LIGHT_PURPLE -> true;
                    default -> false;
                };
                if(stable){
                    var run=child.getSiblings().getFirst();
                    var style=run.getStyle().applyTo(inherited);
                    require(child.getSiblings().size()==1&&run.getString().equals(nick)&&style.getShadowColor()==0,
                            "dark frame uses one continuous run without a shadow");
                    int old=inherited.getColor().getValue(), ink=style.getColor().getValue();
                    for(int shift:new int[]{0,8,16})require((ink>>shift&255)>=(old>>shift&255),"ink never darkens on chain");
                    require(old!=ink,"lifted palette on dark frame");
                    samples++;
                    continue;
                }
                require(child.getSiblings().size()==(id<17?0:nick.length()),"common and unframed names need no shader marker");
                int x=0;
                for(var glyph:child.getSiblings()){
                    var style=glyph.getStyle().applyTo(inherited);
                    int marker=style.getShadowColor();
                    require((style.getColor().getValue()^0x020102)==inherited.getColor().getValue(),"lossless fallback marker");
                    require((marker>>>24)==160+id&&(marker&0xfc0000)==0xe80000,"frame signature");
                    require((marker&15)==color.ordinal()&&(marker>>4&127)==x,"palette and pen");
                    require((marker>>11&127)==me.skywars2.game.gui.hud.NameFrames.width(nick,false)+4,"span");
                    x+=me.skywars2.game.gui.hud.NameFrames.width(glyph.getString(),false);
                }
                samples++;
            }
            require(raw.getSiblings().getFirst().getStyle().getShadowColor()==null,"source chat style unchanged");
        }
        require(samples==16*36,"all team colors including unframed names");
        var custom=net.minecraft.network.chat.Component.literal(nick).withColor(0x319de1);
        var unchanged=me.skywars2.game.gui.hud.LbcNameplates.tabName(custom,nick,29);
        require(unchanged.getStyle().getColor().equals(custom.getStyle().getColor())&&unchanged.getSiblings().isEmpty()
                &&unchanged.getStyle().getShadowColor()==0,"custom RGB without palette approximation or outline");
        String wide="WWWWWWWWWWWWWWWW";
        var bold=net.minecraft.network.chat.Component.literal(wide).withStyle(net.minecraft.ChatFormatting.BOLD);
        var last=me.skywars2.game.gui.hud.LbcNameplates.tabName(bold,wide,35).getSiblings().getLast();
        require((last.getStyle().getShadowColor()>>4&127)==105,"bold 16-letter position");
    }
    private static int height(int size){
        int cols=1,h=size;
        while(h>20)h=(size+ ++cols-1)/cols;
        return h;
    }
    /** Independent feasibility oracle: keep all possible slots for the preceding player. */
    private static boolean fits(List<FrameBounds> frames,int size){
        var ends=new BitSet();
        int h=height(size);
        for(int i=0;i<frames.size();i++){
            var next=new BitSet();var b=frames.get(i);
            for(int s=i;s<size;s++){
                int y=(s%h)*9;
                if(y+b.top()<0||y+b.bottom()>h*9)continue;
                if(i==0){next.set(s);continue;}
                for(int prev=ends.previousSetBit(s-1);prev>=0;prev=ends.previousSetBit(prev-1)){
                    if(prev/h!=s/h||(prev%h)*9+frames.get(i-1).bottom()<=y+b.top()){
                        next.set(s);break;
                    }
                }
            }
            if(next.isEmpty())return false;
            ends=next;
        }
        return true;
    }
    @SuppressWarnings("unchecked")
    public static void run(GameController game){
        contrast();
        var server=game.server();var owner=Objects.requireNonNull(server.getPlayerList().getPlayer(GameChecks.offlineUuid("TestAlpha")));
        var before=List.copyOf(server.getPlayerList().getPlayers());
        try(var client=new RegenerationBeltChecks.ScheduledClient(game,owner)){
            var capture=TabSpacers.class.getDeclaredMethod("capture",List.class,List.class);capture.setAccessible(true);
            var publish=TabSpacers.class.getDeclaredMethod("publish",ServerGamePacketListenerImpl.class);publish.setAccessible(true);
            var rowField=TabSpacers.class.getDeclaredField("rows");rowField.setAccessible(true);
            var packet=TabSpacers.class.getDeclaredMethod("packet",EnumSet.class,List.class);packet.setAccessible(true);
            var reset=TabSpacers.class.getDeclaredMethod("stop");reset.setAccessible(true);
            var population=new ArrayList<ServerPlayer>();
            for(int i=0;i<81;i++)population.add(new ServerPlayer(server,owner.level(),
                    new GameProfile(GameChecks.offlineUuid("SpacerCheck"+i),"SpacerCheck"+i),ClientInformation.createDefault()));
            var measure=FrameBounds.class.getDeclaredMethod("measure",net.minecraft.network.chat.Component.class);
            measure.setAccessible(true);
            var gem=(FrameBounds)measure.invoke(null,net.minecraft.network.chat.Component.literal("\uE115")
                    .withStyle(s->s.withFont(new net.minecraft.network.chat.FontDescription.Resource(
                            net.minecraft.resources.Identifier.parse("skywars2:name_frames")))));
            require(gem.equals(new FrameBounds(-5,14)),"Gem ignores only its top pixel");
            capture.invoke(null,population.subList(0,2),List.of(new FrameBounds(-6,13),gem));
            require(((List<?>)rowField.get(null)).size()==5,"one shared blank row before Gem");
            for(int n=0;n<=81;n++){
                var roster=population.subList(0,n);
                capture.invoke(null,roster,Collections.nCopies(n,PLAIN));
                require(((List<?>)rowField.get(null)).size()==n,"plain roster compact at "+n);
                var frames=new ArrayList<FrameBounds>();
                for(int i=0;i<n;i++)frames.add(switch(i%5){case 0,1->PLAIN;case 2->COMMON;default->TALL;});
                capture.invoke(null,roster,frames);
                var rows=(List<Entry>)rowField.get(null);
                require(rows.size()<=Math.max(80,n),"never push real players beyond the native limit");
                if(n>=80)require(rows.size()==n,"no placeholders when the roster fills the list");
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
                int minimum=n;
                while(minimum<=80&&!fits(frames,minimum))minimum++;
                if(minimum<=80)require(sorted.size()==minimum,"minimal legal size at "+n);
                int h=height(sorted.size()),next=0,last=-1,bottom=0;
                for(int i=0;i<sorted.size();i++){
                    var row=sorted.get(i);boolean real=people.contains(row.profileId());
                    if(real){
                        require(row.profileId().equals(population.get(next).getUUID()),"roster order at "+n);
                        var frame=frames.get(next++);int y=i%h*9;
                        if(minimum<=80){
                            require(y+frame.top()>=0&&y+frame.bottom()<=h*9,"column edges at "+n);
                            require(last!=i/h||bottom<=y+frame.top(),"adjacent ink at "+n);
                        }
                        last=i/h;bottom=y+frame.bottom();
                    }
                    else require(row.listed()&&row.gameMode()==GameType.SPECTATOR&&row.latency()<0
                            &&row.displayName()!=null&&row.displayName().getString().isEmpty()&&!row.showHat(),"empty spectator rows suppress scores and use hidden unknown-ping sprite");
                }
            }
            reset.invoke(null);
            var pair=population.subList(0,2);
            client.packets().clear();
            for(int n:List.of(1,2,24,80,2)){
                capture.invoke(null,population.subList(0,n),Collections.nCopies(n,PLAIN));
                publish.invoke(null,owner.connection);
            }
            require(client.packets().isEmpty(),"vanilla handles the order for unframed joins and leaves");
            int previous=0;
            for(var frame:List.of(PLAIN,COMMON,TALL,COMMON,PLAIN)){
                var input=List.of(frame,frame);
                int gaps=frame==PLAIN?0:frame==COMMON?1:2;
                client.packets().clear();
                capture.invoke(null,pair,input);publish.invoke(null,owner.connection);
                var current=(List<Entry>)rowField.get(null);
                var ids=current.stream().map(Entry::profileId).toList();
                int first=ids.indexOf(pair.getFirst().getUUID()),second=ids.indexOf(pair.getLast().getUUID());
                require(first==gaps&&second-first-1==gaps,"leading and internal gaps "+gaps);
                require(ids.size()-second-1==(frame==PLAIN?0:1),"trailing protection "+gaps);
                int count=current.size()-pair.size();
                var orders=new HashMap<UUID,Integer>();
                for(var sentPacket:client.packets())if(sentPacket instanceof ClientboundPlayerInfoUpdatePacket info
                        &&info.actions().contains(Action.UPDATE_LIST_ORDER)){
                    for(var entry:info.entries())require(orders.put(entry.profileId(),entry.listOrder())==null,
                            "new padding receives list order only once");
                }
                if(previous>0||count>0){
                    require(orders.size()==current.size(),"complete ordering including vanilla restoration");
                    for(var entry:current)require(Objects.equals(orders.get(entry.profileId()),entry.listOrder()),"correct final order");
                }
                if(count>previous)require(client.packets().stream().anyMatch(p->p instanceof ClientboundPlayerInfoUpdatePacket info
                        &&info.actions().contains(Action.ADD_PLAYER)),"added placeholders for changed frame");
                if(count<previous)require(client.packets().stream().anyMatch(p->p instanceof ClientboundPlayerInfoRemovePacket),
                        "removed obsolete placeholders after frame shrink");
                previous=count;
                int sent=client.packets().size();
                capture.invoke(null,pair,input);publish.invoke(null,owner.connection);
                require(client.packets().size()==sent,"unchanged bounds send no packets");
                if(frame==TALL)try(var reconnected=new RegenerationBeltChecks.ScheduledClient(game,owner)){
                    publish.invoke(null,owner.connection);
                    require(reconnected.packets().stream().anyMatch(p->p instanceof ClientboundPlayerInfoUpdatePacket info
                            &&info.actions().contains(Action.ADD_PLAYER)),"replacement connection receives placeholders");
                }
            }
            reset.invoke(null);client.packets().clear();TabSpacers.tick(server);
            int sent=client.packets().size();TabSpacers.tick(server);require(client.packets().size()==sent,"unchanged tick sends no packets");
            require(server.getPlayerList().getPlayers().equals(before),"packet fillers never enter the real online list");
            reset.invoke(null);TabSpacers.tick(server);
            SkyWars2.LOGGER.info("[check] PASS tab-spacers (wire 0..81, minimal columns, 0/1/2 gaps, frame change/removal, no spam, reconnect)");
        }catch(Exception error){throw new IllegalStateException("Native TAB spacer qualification",error);}
    }
}
