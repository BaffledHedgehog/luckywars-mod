package me.skywars2.proxy;

import com.google.inject.Inject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.PostOrder;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.proxy.*;
import com.velocitypowered.api.proxy.messages.*;
import com.velocitypowered.api.proxy.server.*;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import net.elytrium.limboauth.LimboAuth;
import net.elytrium.limboauth.event.AuthUnregisterEvent;
import net.kyori.adventure.text.Component;
import org.slf4j.Logger;

/** Test-only private-proxy harness; never packaged in the production bridge. */
public final class AuthBridgeFixture {
    private final ProxyServer proxy;private final Logger logger;private final AtomicInteger events=new AtomicInteger();
    @Inject public AuthBridgeFixture(ProxyServer p,Logger l){proxy=p;logger=l;}
    @Subscribe public void unregister(AuthUnregisterEvent event){events.incrementAndGet();}
    @Subscribe(order=PostOrder.LAST) public void initialize(ProxyInitializeEvent event){proxy.getScheduler().buildTask(this,this::run).delay(1,TimeUnit.SECONDS).schedule();}
    private void run(){
        String name="AuthTest"+UUID.randomUUID().toString().substring(0,7);String other="AuthTest"+UUID.randomUUID().toString().substring(0,7);
        try{
            var auth=(LimboAuth)proxy.getPluginManager().getPlugin("limboauth").orElseThrow().getInstance().orElseThrow();
            var bridge=(VelocityAuthBridge)proxy.getPluginManager().getPlugin("luckywars-auth-bridge").orElseThrow().getInstance().orElseThrow();
            var dao=auth.getPlayerDao();long count=dao.countOf();
            require(!dao.idExists(name.toLowerCase(Locale.ROOT)),"unique disposable account");
            command("forceregister "+name+" FixtureOnly_123456");require(dao.idExists(name.toLowerCase(Locale.ROOT)),"native registration created the private fixture account");
            var conn=new Connection(proxy.getServer("server").orElseThrow());
            var request=new AuthWire.Request(UUID.randomUUID(),conn.id,false,name);byte[] encoded=AuthWire.encode(request);
            var clientEvent=new PluginMessageEvent(conn.player,conn,channel(AuthWire.REQUEST),encoded);bridge.message(clientEvent);
            require(!clientEvent.getResult().isAllowed()&&dao.idExists(name.toLowerCase(Locale.ROOT)),"client cannot issue reset and payload is not forwarded");
            var forgedReply=new PluginMessageEvent(conn.player,conn,channel(AuthWire.REPLY),AuthWire.encode(new AuthWire.Reply(request.id(),true,"forged")));bridge.message(forgedReply);
            require(!forgedReply.getResult().isAllowed(),"client response spoof is consumed");
            var wrong=new Connection(proxy.createRawRegisteredServer(new ServerInfo("other_backend",new InetSocketAddress("127.0.0.1",25579))));
            bridge.message(new PluginMessageEvent(wrong,wrong.player,channel(AuthWire.REQUEST),AuthWire.encode(new AuthWire.Request(UUID.randomUUID(),wrong.id,false,name))));
            require(dao.idExists(name.toLowerCase(Locale.ROOT)),"other backend rejected");
            bridge.message(new PluginMessageEvent(conn,conn.player,channel(AuthWire.REQUEST),AuthWire.encode(new AuthWire.Request(UUID.randomUUID(),UUID.randomUUID(),false,name))));
            require(dao.idExists(name.toLowerCase(Locale.ROOT)),"wrong actor UUID rejected");
            bridge.message(new PluginMessageEvent(conn,conn.player,channel(AuthWire.REQUEST),encoded));
            require(conn.response.get(10,TimeUnit.SECONDS).ok()&&!dao.idExists(name.toLowerCase(Locale.ROOT)),"trusted bridge executes real LimboAuth deletion and replies");
            require(events.get()>0,"native AuthUnregisterEvent fired");
            command("forceregister "+name+" FixtureOnly_123456");
            bridge.message(new PluginMessageEvent(conn,conn.player,channel(AuthWire.REQUEST),encoded));
            require(dao.idExists(name.toLowerCase(Locale.ROOT)),"replayed request cannot reset a later registration");
            command("forceunregister "+name);
            command("forceregister "+other+" FixtureOnly_123456");
            var console=new Connection(proxy.getServer("server").orElseThrow());
            bridge.message(new PluginMessageEvent(console,console.player,channel(AuthWire.REQUEST),AuthWire.encode(new AuthWire.Request(UUID.randomUUID(),AuthWire.CONSOLE,true,other))));
            require(console.response.get(10,TimeUnit.SECONDS).ok()&&!dao.idExists(other.toLowerCase(Locale.ROOT)),"backend-console request also resets through native command");
            require(dao.countOf()==count,"no fixture registrations remain");
            logger.info("[check] PASS auth-proxy-integration (real LimboAuth register/delete/event, client/foreign/actor guards, replay prevention, console and replies)");
        }catch(Throwable failure){logger.error("[check] FAIL auth-proxy-integration",failure);}
        finally{
            try{command("forceunregister "+name);command("forceunregister "+other);}catch(Throwable ignored){}
            proxy.shutdown(Component.text("Private auth fixture finished"));
        }
    }
    private void command(String command)throws Exception{require(proxy.getCommandManager().executeAsync(proxy.getConsoleCommandSource(),command).get(10,TimeUnit.SECONDS),"native administrative command accepted");}
    private static MinecraftChannelIdentifier channel(String id){return MinecraftChannelIdentifier.from(id);}
    private static void require(boolean passed,String why){if(!passed)throw new IllegalStateException("Auth proxy: "+why);}
    private static final class Connection implements ServerConnection {
        final RegisteredServer server;final UUID id=UUID.randomUUID();final Player player;final CompletableFuture<AuthWire.Reply> response=new CompletableFuture<>();
        Connection(RegisteredServer server){this.server=server;player=(Player)Proxy.newProxyInstance(Player.class.getClassLoader(),new Class<?>[]{Player.class},(p,m,a)->switch(m.getName()){
            case "getUniqueId"->id;case "getCurrentServer"->Optional.of(this);case "toString"->"private-auth-fixture-player";case "hashCode"->System.identityHashCode(p);case "equals"->p==a[0];default->throw new AssertionError(m.getName());});}
        @Override public RegisteredServer getServer(){return server;}
        @Override public Optional<RegisteredServer> getPreviousServer(){return Optional.empty();}
        @Override public ServerInfo getServerInfo(){return server.getServerInfo();}
        @Override public boolean isClientLoaded(){return true;}
        @Override public Player getPlayer(){return player;}
        @Override public boolean sendPluginMessage(ChannelIdentifier channel,byte[] data){try{require(channel.getId().equals(AuthWire.REPLY),"correct reply channel");response.complete(AuthWire.reply(data));return true;}catch(Exception e){throw new AssertionError(e);}}
        @Override public boolean sendPluginMessage(ChannelIdentifier channel,PluginMessageEncoder encoder){throw new AssertionError("Unexpected encoder overload");}
    }
}
