package me.skywars2.proxy;

import com.google.inject.Inject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;

/** No public reset endpoint: only main-backend messages may invoke LimboAuth's native command. */
public final class VelocityAuthBridge {
    private static final MinecraftChannelIdentifier REQUEST=MinecraftChannelIdentifier.from(AuthWire.REQUEST),REPLY=MinecraftChannelIdentifier.from(AuthWire.REPLY);
    private static final String BACKEND="server";
    private final ProxyServer proxy;private final Logger logger;
    private final ConcurrentHashMap<UUID,Long> seen=new ConcurrentHashMap<>();
    @Inject public VelocityAuthBridge(ProxyServer proxy,Logger logger){this.proxy=proxy;this.logger=logger;}
    @Subscribe public void initialize(ProxyInitializeEvent event){proxy.getChannelRegistrar().register(REQUEST,REPLY);logger.info("Backend auth bridge ready for {}",BACKEND);}
    @Subscribe public void message(PluginMessageEvent event){
        if(!REQUEST.equals(event.getIdentifier())&&!REPLY.equals(event.getIdentifier()))return;
        // Mark handled BEFORE origin checks: no client can forward requests or spoof proxy replies.
        event.setResult(PluginMessageEvent.ForwardResult.handled());
        if(!REQUEST.equals(event.getIdentifier())||!(event.getSource() instanceof ServerConnection connection)
                ||!BACKEND.equals(connection.getServerInfo().getName())
                ||connection.getPlayer().getCurrentServer().orElse(null)!=connection)return;
        final AuthWire.Request request;
        try{request=AuthWire.request(event.getData());}catch(IOException|IllegalArgumentException e){logger.warn("Rejected malformed backend unregister request");return;}
        if(!request.console()&&!request.actor().equals(connection.getPlayer().getUniqueId()))return;
        long now=System.nanoTime();seen.entrySet().removeIf(e->now-e.getValue()>30_000_000_000L);
        if(seen.size()>=2048||seen.putIfAbsent(request.id(),now)!=null)return;
        proxy.getScheduler().buildTask(this,()->execute(connection,request)).schedule();
    }
    private void execute(ServerConnection connection,AuthWire.Request request){
        if(!proxy.getCommandManager().hasCommand("forceunregister")){reply(connection,request,false,"LimboAuth forceunregister is unavailable");return;}
        logger.info("Backend unregister actor={} target={}",request.console()?"console":request.actor(),request.name());
        proxy.getCommandManager().executeAsync(proxy.getConsoleCommandSource(),"forceunregister "+request.name()).whenComplete((ok,error)->{
            if(error!=null){logger.error("LimboAuth unregister failed",error);reply(connection,request,false,"LimboAuth reported an error");}
            else reply(connection,request,Boolean.TRUE.equals(ok),Boolean.TRUE.equals(ok)?"":"LimboAuth did not execute the command");
        });
    }
    private void reply(ServerConnection connection,AuthWire.Request request,boolean ok,String text){
        String message=text.length()>AuthWire.MAX_TEXT?text.substring(0,AuthWire.MAX_TEXT):text;
        connection.sendPluginMessage(REPLY,AuthWire.encode(new AuthWire.Reply(request.id(),ok,message)));
    }
}
