package me.skywars2.mixin.presentation;

import me.skywars2.SkyWars2;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class CunnySunInitializationMixin {
    @Shadow @Final protected MinecraftServer server;

    @Inject(method="handlePong",at=@At("HEAD"))
    private void skywars2$sunInitializationPong(ServerboundPongPacket packet,CallbackInfo ci) {
        if(!((Object)this instanceof ServerGamePacketListenerImpl connection))return;
        // The socket thread only queues work. Its owned-nonce lookup and state
        // mutations run alongside normal client end-tick processing on the server.
        server.execute(()->{
            var game=SkyWars2.game();
            if(game!=null&&game.server()==server)
                game.items().cunny().suns().initialization().pong(connection,packet.getId());
        });
    }
}
