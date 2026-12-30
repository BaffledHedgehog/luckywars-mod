package me.skywars2.game;

import io.netty.buffer.Unpooled;
import me.skywars2.SkyWars2;
import me.skywars2.game.gui.SpiralCompression;
import net.fabricmc.fabric.api.networking.v1.context.PacketContext;
import net.fabricmc.fabric.api.networking.v1.context.PacketContextProvider;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

/** Exercise detached preparation, the one-tick publication and its inverse on real map sections. */
public final class SpiralVictoryChecks {
    private static SpiralVictoryChecks current;
    private final GameController game;
    private final SpiralCompression effect;
    private final long started=System.nanoTime();
    private int ticks;
    private long maxSlice;

    private SpiralVictoryChecks(GameController game) {
        this.game=game;
        effect=new SpiralCompression(game);
        effect.start();
    }

    public static void run(GameController game) {
        require(current==null && game.playing(),"one active test match");
        current=new SpiralVictoryChecks(game);
        SkyWars2.LOGGER.info("[check] START spiral-victory");
    }

    public static void tick(GameController game) {
        var fixture=current;
        if(fixture==null || game!=fixture.game)return;
        try {
            long before=System.nanoTime();
            fixture.effect.tick();
            fixture.maxSlice=Math.max(fixture.maxSlice,System.nanoTime()-before);
            require(++fixture.ticks<=300,"bounded preparation");
            if(!fixture.effect.ready())return;
            current=null;
            fixture.verify();
        } catch(RuntimeException|Error failure) {
            current=null;
            SkyWars2.LOGGER.error("[check] FAIL spiral-victory",failure);
        } finally {
            if(current==null)fixture.effect.stop();
        }
    }

    private static void require(boolean valid,String message) {
        if(!valid)throw new IllegalStateException("Spiral: "+message);
    }

    private void verify() {
        var viewer=game.roster().stream().filter(p->p.level()==game.maps().level()).findFirst().orElseThrow();
        var old=viewer.connection;
        var wire=new ElementalGrimoireChecks.Recording(viewer);
        GameChecks.prepareRecipient(game,wire,viewer);
        long prepare=System.nanoTime()-started;
        int source=effect.sourceCells(),projected=effect.projectedCells(),top=effect.topY();
        require(source>0 && projected>0 && top>60 && !effect.visible(),"prepared map before cue");
        try {
            viewer.connection=new ServerGamePacketListenerImpl(game.server(),wire,viewer,
                    new CommonListenerCookie(viewer.getGameProfile(),0,viewer.clientInformation(),false));
            long reveal=System.nanoTime();
            effect.reveal();
            reveal=System.nanoTime()-reveal;
            int sent=effect.sentSections();
            require(effect.visible() && sent>0,"visible map in one call");
            var packets=wire.packets.stream().filter(ClientboundSectionBlocksUpdatePacket.class::isInstance)
                    .map(ClientboundSectionBlocksUpdatePacket.class::cast).toList();
            require(!packets.isEmpty(),"viewer received native section deltas");
            var bytes=new RegistryFriendlyByteBuf(Unpooled.buffer(),viewer.registryAccess());
            long total=0;
            int largest=0;
            try {
                for(var packet:packets) {
                    bytes.clear();
                    PacketContext.runWithContext((PacketContextProvider)(Object)wire,
                            ()->ClientboundSectionBlocksUpdatePacket.STREAM_CODEC.encode(bytes,packet));
                    total+=bytes.readableBytes();
                    largest=Math.max(largest,bytes.readableBytes());
                }
            } finally { bytes.release(); }
            require(largest>0 && largest<65536,"per-section byte limit");
            effect.reveal();
            require(effect.sentSections()==sent,"idempotent reveal");
            wire.packets.clear();
            long restore=System.nanoTime();
            effect.stop();
            restore=System.nanoTime()-restore;
            require(!effect.visible() && wire.packets.stream().filter(ClientboundSectionBlocksUpdatePacket.class::isInstance)
                    .count()==packets.size(),"each visible section restored");
            SkyWars2.LOGGER.info("[check] PASS spiral-victory ticks={} elapsedMs={} maxSliceMs={} revealMs={} restoreMs={} "
                    +"source={} projected={} top={} sectionsAll={} perViewer={} bytes={} largest={}",
                    ticks,prepare/1e6,maxSlice/1e6,reveal/1e6,restore/1e6,source,projected,top,sent,packets.size(),total,largest);
        } finally {
            try { effect.stop(); } finally { viewer.connection=old; }
        }
    }
}
