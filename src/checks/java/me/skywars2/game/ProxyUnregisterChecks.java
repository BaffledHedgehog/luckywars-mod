package me.skywars2.game;

import java.util.*;
import me.skywars2.SkyWars2;
import me.skywars2.game.commands.ProxyUnregisterCommand;
import me.skywars2.proxy.AuthWire;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.server.permissions.PermissionSet;

/** Native Brigadier authority, outgoing requests, correlated replies and real deadline. */
public final class ProxyUnregisterChecks {
    private static Scene running;
    private ProxyUnregisterChecks() {}
    public static void run(GameController game)throws Exception{
        require(running==null,"exclusive fixture");wire();var s=new Scene(game);running=s;
        try{s.start();}catch(Throwable e){running=null;s.close();throw e;}
    }
    public static void tick(GameController game){var s=running;if(s==null)return;
        try{if(!s.step())return;running=null;s.close();SkyWars2.LOGGER.info("[check] PASS proxy-unregister (native admin-only command, injection rejection, wire codec, carrier/id correlation and timeout)");}
        catch(Throwable e){running=null;s.close();SkyWars2.LOGGER.error("[check] FAIL proxy-unregister",e);}
    }
    private static final class Scene implements AutoCloseable{
        final GameController game;final WoolBucketChecks.Fixture f;
        net.minecraft.commands.CommandSourceStack admin;AuthWire.Request first,second,timeout;long began;int stage;boolean closed;
        Scene(GameController game){this.game=game;f=new WoolBucketChecks.Fixture(game,false);}
        void start()throws Exception{
            f.prepareParticipants();admin=f.owner.createCommandSourceStack().withPermission(PermissionSet.ALL_PERMISSIONS);
            var root=game.server().getCommands().getDispatcher().getRoot().getChild("unreg");require(root!=null,"standalone command exists");
            require(root.canUse(admin)&&root.canUse(game.server().createCommandSourceStack()),"operator4 and real server console admitted");
            require(!root.canUse(f.owner.createCommandSourceStack().withPermission(PermissionSet.NO_PERMISSIONS)),"ordinary player rejected");
            require(!root.canUse(admin.withEntity(f.other))&&!root.canUse(game.server().createCommandSourceStack().withEntity(f.owner)),"execute-as cannot manufacture reset authority");
            require(command("unreg Bad-Name")==0,"nickname cannot inject proxy command syntax");
            require(command("unreg ProxyTestOne")==1,"real operator queues bounded native payload");first=last();
            require(first.actor().equals(f.owner.getUUID())&&!first.console()&&first.name().equals("ProxyTestOne"),"wire retains real operator identity");
            require(command("unreg ProxyTestBusy")==0,"duplicate pending request rejected");
            f.other.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new ProxyUnregisterCommand.ReplyPayload(new AuthWire.Reply(first.id(),true,"wrong carrier"))));stage=1;
        }
        boolean step()throws Exception{
            if(stage==1){require(command("unreg ProxyTestBusy")==0,"reply on another player connection cannot clear pending request");reply(first);stage=2;return false;}
            if(stage==2){require(command("unreg ProxyTestTwo")==1,"matching reply completes request");second=last();reply(first);stage=3;return false;}
            if(stage==3){require(command("unreg ProxyTestBusy")==0,"replayed old response cannot complete a new request");reply(second);stage=4;return false;}
            if(stage==4){require(command("unreg ProxyTestTimeout")==1,"next request admitted");timeout=last();began=System.nanoTime();stage=5;return false;}
            if(stage==5){if(System.nanoTime()-began<16_000_000_000L)return false;
                require(command("unreg ProxyTestAfter")==1,"real-time timeout releases the pending operation");reply(last());stage=6;return false;}
            return true;
        }
        int command(String text)throws Exception{return game.server().getCommands().getDispatcher().execute(text,admin);}
        AuthWire.Request last(){
            return SmokeVolumeChecks.flatten(f.client.packets()).stream().filter(ClientboundCustomPayloadPacket.class::isInstance)
                    .map(ClientboundCustomPayloadPacket.class::cast).map(ClientboundCustomPayloadPacket::payload)
                    .filter(ProxyUnregisterCommand.RequestPayload.class::isInstance).map(ProxyUnregisterCommand.RequestPayload.class::cast)
                    .map(ProxyUnregisterCommand.RequestPayload::request).reduce((a,b)->b).orElseThrow();
        }
        void reply(AuthWire.Request request){f.owner.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new ProxyUnregisterCommand.ReplyPayload(new AuthWire.Reply(request.id(),true,"fixture reset"))));}
        @Override public void close(){if(!closed){closed=true;f.close();}}
    }
    private static void wire()throws Exception{
        var q=new AuthWire.Request(UUID.randomUUID(),UUID.randomUUID(),false,"Some_Player01");require(AuthWire.request(AuthWire.encode(q)).equals(q),"request round trip");
        var r=new AuthWire.Reply(q.id(),true,"fixture");require(AuthWire.reply(AuthWire.encode(r)).equals(r),"reply round trip");
        for(var bad:List.of("bad name","bad/name","bad;stop","a\nb","abcdefghijklmnopq","\u0410dmin"))require(!AuthWire.validName(bad),"strict ASCII nickname");
        byte[] trailing=Arrays.copyOf(AuthWire.encode(q),AuthWire.encode(q).length+1);boolean denied=false;
        try{AuthWire.request(trailing);}catch(Exception e){denied=true;}require(denied,"trailing packet bytes rejected");
        denied=false;try{AuthWire.request(new byte[AuthWire.MAX_REQUEST+1]);}catch(Exception e){denied=true;}require(denied,"oversized packet rejected");
    }
    private static void require(boolean passed,String why){if(!passed)throw new IllegalStateException("Proxy unregister: "+why);}
}
