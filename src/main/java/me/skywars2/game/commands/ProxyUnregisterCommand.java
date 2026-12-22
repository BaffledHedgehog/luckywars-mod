package me.skywars2.game.commands;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.io.IOException;
import java.util.*;
import me.skywars2.SkyWars2;
import me.skywars2.mixin.players.CommandSourceStackAccess;
import me.skywars2.proxy.AuthWire;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Authorizes on the backend, then asks the trusted proxy to run LimboAuth's own reset. */
public final class ProxyUnregisterCommand {
    private static final Map<MinecraftServer,Map<UUID,Pending>> PENDING=new IdentityHashMap<>();
    private static final long TIMEOUT=15_000_000_000L;
    private ProxyUnregisterCommand() {}
    public static void initialize(){
        PayloadTypeRegistry.clientboundPlay().register(RequestPayload.TYPE,RequestPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ReplyPayload.TYPE,ReplyPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(ReplyPayload.TYPE,(packet,ctx)->ctx.server().execute(()->complete(ctx.server(),ctx.player().getUUID(),packet.reply)));
        ServerLifecycleEvents.SERVER_STOPPED.register(PENDING::remove);
        ServerTickEvents.END_SERVER_TICK.register(server->{
            var requests=PENDING.get(server);if(requests==null||requests.isEmpty())return;long now=System.nanoTime();
            requests.values().removeIf(p->{if(now-p.began<TIMEOUT)return false;fail(p.source,"skywars2.auth.unregister.timeout","Proxy did not respond. Check the Velocity auth bridge.");return true;});
        });
    }
    public static boolean allowed(CommandSourceStack source){
        if(!Commands.hasPermission(Commands.LEVEL_OWNERS).test(source))return false;
        var raw=((CommandSourceStackAccess)(Object)source).skywars2$source();var player=source.getPlayer();
        return player!=null?raw==player.commandSource():source.getEntity()==null&&raw==source.getServer();
    }
    public static void register(CommandDispatcher<CommandSourceStack> dispatcher){
        if(dispatcher.getRoot().getChild("unreg")!=null){SkyWars2.LOGGER.warn("/unreg is already registered; leaving its existing owner unchanged");return;}
        dispatcher.register(Commands.literal("unreg").requires(ProxyUnregisterCommand::allowed)
                .then(Commands.argument("name",StringArgumentType.word()).suggests((ctx,builder)->SharedSuggestionProvider.suggest(Arrays.asList(ctx.getSource().getServer().getPlayerNames()),builder))
                        .executes(ctx->submit(ctx.getSource(),StringArgumentType.getString(ctx,"name")))));
    }
    private static int submit(CommandSourceStack source,String name){
        if(!allowed(source)){fail(source,"skywars2.auth.unregister.denied","This command requires an administrator.");return 0;}
        if(!AuthWire.validName(name)){fail(source,"skywars2.auth.unregister.invalid_name","Use a Minecraft nickname (1-16 Latin letters, digits or underscore).");return 0;}
        var server=source.getServer();var actor=source.getPlayer();
        var carrier=actor!=null?actor:server.getPlayerList().getPlayers().stream().filter(p->!p.getGameProfile().name().equalsIgnoreCase(name)).findFirst()
                .orElse(server.getPlayerList().getPlayers().isEmpty()?null:server.getPlayerList().getPlayers().getFirst());
        if(carrier==null){fail(source,"skywars2.auth.unregister.no_connection","No proxy connection is available. Use forceunregister in the Velocity console.");return 0;}
        var requests=PENDING.computeIfAbsent(server,s->new HashMap<>());
        if(requests.size()>=32||requests.values().stream().anyMatch(p->Objects.equals(p.actor,actor==null?AuthWire.CONSOLE:actor.getUUID()))){fail(source,"skywars2.auth.unregister.pending","A reset request is already pending.");return 0;}
        UUID id=UUID.randomUUID(),issuer=actor==null?AuthWire.CONSOLE:actor.getUUID();
        requests.put(id,new Pending(source,carrier.getUUID(),issuer,name,System.nanoTime()));
        try{carrier.connection.send(new ClientboundCustomPayloadPacket(new RequestPayload(new AuthWire.Request(id,issuer,actor==null,name))));}
        catch(RuntimeException e){requests.remove(id);fail(source,"skywars2.auth.unregister.unavailable","Could not contact the Velocity auth bridge.");return 0;}
        SkyWars2.LOGGER.info("Authentication unregister requested by {} for {}",actor==null?"console":actor.getGameProfile().name(),name);
        source.sendSuccess(()->Component.translatableWithFallback("skywars2.auth.unregister.queued","Registration reset requested for %s.",name),false);return 1;
    }
    private static void complete(MinecraftServer server,UUID carrier,AuthWire.Reply reply){
        var requests=PENDING.get(server);if(requests==null)return;var p=requests.get(reply.id());
        if(p==null||!p.carrier.equals(carrier)||System.nanoTime()-p.began>=TIMEOUT)return;
        requests.remove(reply.id());
        if(reply.ok())p.source.sendSuccess(()->Component.translatableWithFallback("skywars2.auth.unregister.success","Registration for %s was reset. The player can register again.",p.name),true);
        else p.source.sendFailure(Component.translatableWithFallback("skywars2.auth.unregister.failed","Could not reset registration for %s: %s",p.name,reply.message()));
    }
    private static void fail(CommandSourceStack source,String key,String fallback){source.sendFailure(Component.translatableWithFallback(key,fallback));}
    private record Pending(CommandSourceStack source,UUID carrier,UUID actor,String name,long began){}
    public record RequestPayload(AuthWire.Request request)implements CustomPacketPayload {
        public static final Type<RequestPayload> TYPE=new Type<>(Identifier.parse(AuthWire.REQUEST));
        public static final StreamCodec<RegistryFriendlyByteBuf,RequestPayload> CODEC=new StreamCodec<>(){
            public RequestPayload decode(RegistryFriendlyByteBuf b){try{return new RequestPayload(AuthWire.request(bytes(b,AuthWire.MAX_REQUEST)));}catch(IOException e){throw new IllegalArgumentException(e);}}
            public void encode(RegistryFriendlyByteBuf b,RequestPayload p){b.writeBytes(AuthWire.encode(p.request));}
        };
        @Override public Type<RequestPayload> type(){return TYPE;}
    }
    public record ReplyPayload(AuthWire.Reply reply)implements CustomPacketPayload {
        public static final Type<ReplyPayload> TYPE=new Type<>(Identifier.parse(AuthWire.REPLY));
        public static final StreamCodec<RegistryFriendlyByteBuf,ReplyPayload> CODEC=new StreamCodec<>(){
            public ReplyPayload decode(RegistryFriendlyByteBuf b){try{return new ReplyPayload(AuthWire.reply(bytes(b,AuthWire.MAX_REPLY)));}catch(IOException e){throw new IllegalArgumentException(e);}}
            public void encode(RegistryFriendlyByteBuf b,ReplyPayload p){b.writeBytes(AuthWire.encode(p.reply));}
        };
        @Override public Type<ReplyPayload> type(){return TYPE;}
    }
    private static byte[] bytes(RegistryFriendlyByteBuf b,int max){if(b.readableBytes()>max)throw new IllegalArgumentException("Oversized auth payload");byte[] data=new byte[b.readableBytes()];b.readBytes(data);return data;}
}
