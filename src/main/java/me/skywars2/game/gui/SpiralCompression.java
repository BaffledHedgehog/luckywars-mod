package me.skywars2.game.gui;

import it.unimi.dsi.fastutil.shorts.ShortArraySet;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import me.skywars2.SkyWars2;
import me.skywars2.game.GameController;
import me.skywars2.game.entities.bots.LbcCarpetBots;
import me.skywars2.game.world.maps.MapManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;

/**
 * Two-second finale. Project the transformed map in one server tick rather than
 * publishing hundreds of thousands of physics, lighting and inventory mutations.
 * The server keeps its collision and block entities throughout the shot.
 */
public final class SpiralCompression {
    private static final int LIMIT=MapManager.OUTER_ARENA_LIMIT;
    private static final int FIRST=-LIMIT>>4, SIDE=(LIMIT>>4)-FIRST+1;
    private static final int BASE=60;
    // Safety bounds for maps deliberately filled to world height by a command.
    private static final int MAX_SECTIONS=4096, MAX_CELLS=1_000_000;
    private static final Map<ServerLevel,SpiralCompression> SHOWING=new IdentityHashMap<>();

    private final GameController game;
    private ServerLevel level;
    private String epoch;
    private List<Source> snapshot;
    private int cursor, age, sent;
    private AtomicBoolean cancelled;
    private CompletableFuture<Scene> building;
    private Scene scene;
    private boolean requested, visible;
    private final Set<SectionPos> dirty=new HashSet<>();

    public SpiralCompression(GameController game) { this.game=game; }

    public void start() {
        stop();
        level=game.maps().level();
        epoch=game.items().epoch();
        cursor=age=sent=0;
        snapshot=new ArrayList<>();
        cancelled=new AtomicBoolean();
    }

    public boolean ready() { return scene!=null; }
    public boolean visible() { return visible; }
    public int sourceCells() { return scene==null?0:scene.input; }
    public int projectedCells() { return scene==null?0:scene.output; }
    public int sections() { return scene==null?0:scene.sections; }
    public int topY() { return scene==null?BASE:scene.top; }
    public int sentSections() { return sent; }

    public void tick() {
        if(level==null)return;
        if(game.maps().level()!=level || !game.items().currentEpoch(epoch) || game.maps().busy()) {
            stop();
            return;
        }
        if(snapshot!=null)capture();
        if(building!=null && building.isDone()) {
            scene=building.getNow(null);
            building=null;
            if(requested)reveal();
        } else if(visible) {
            // Reapply touched cells after ordinary block broadcasts. Only newly
            // tracked columns need their full image when a spectator moves.
            if(++age%4==0)publish(false);
            else if(!dirty.isEmpty())repair();
        }
    }

    /** Only the live thread reads chunks. Never pin or generate an absent one. */
    private void capture() {
        long deadline=System.nanoTime()+2_000_000L;
        var source=level.getChunkSource();
        for(int work=0;cursor<SIDE*SIDE && work<384;work++) {
            if(work>0 && System.nanoTime()>=deadline)return;
            int x=FIRST+cursor%SIDE,z=FIRST+cursor/SIDE;
            cursor++;
            var chunk=source.getChunkNow(x,z);
            if(chunk==null)continue;
            var parts=chunk.getSections();
            for(int i=0;i<parts.length;i++) {
                if(parts[i].hasOnlyAir())continue;
                if(snapshot.size()>=MAX_SECTIONS) {
                    snapshot=null;
                    scene=Scene.empty();
                    SkyWars2.LOGGER.warn("Spiral projection exceeded {} nonempty sections",MAX_SECTIONS);
                    return;
                }
                snapshot.add(new Source(SectionPos.of(x,chunk.getSectionYFromSectionIndex(i),z),parts[i].copy()));
            }
        }
        if(cursor<SIDE*SIDE)return;
        var data=snapshot;
        var cancel=cancelled;
        var blank=new LevelChunkSection(PalettedContainerFactory.create(level.registryAccess()));
        int height=level.getMaxY()-BASE-1;
        snapshot=null;
        building=game.maps().computeFromSnapshot(()->prepare(data,blank,height,cancel))
                .exceptionally(error->{
                    if(!cancel.get())SkyWars2.LOGGER.error("Spiral projection could not be prepared",error);
                    return Scene.empty();
                });
    }

    public void reveal() {
        if(level==null || visible)return;
        requested=true;
        if(scene==null)return;
        visible=true;
        SHOWING.put(level,this);
        publish(false);
    }

    /** A native block update can otherwise punch a hole in the temporary image. */
    public static void changed(ServerLevel level,BlockPos pos) {
        if(SHOWING.isEmpty())return;
        var active=SHOWING.get(level);
        if(active!=null) {
            var key=SectionPos.of(pos);
            if(active.scene.bySection.containsKey(key))active.dirty.add(key);
        }
    }

    private void repair() {
        for(var key:dirty) {
            var frame=scene.bySection.get(key);
            for(var viewer:game.roster()) {
                if(frame.column.sentTo.contains(viewer.getUUID()) && tracks(viewer,key.x(),key.z()))
                    viewer.connection.send(frame.image);
            }
        }
        dirty.clear();
    }

    private boolean tracks(ServerPlayer viewer,int x,int z) {
        return viewer.level()==level && !LbcCarpetBots.simulated(viewer) &&
                level.getChunkSource().chunkMap.isChunkTracked(viewer,x,z);
    }

    private void publish(boolean restore) {
        var viewers=game.roster();
        for(var column:scene.columns) {
            var chunk=level.getChunkSource().getChunkNow(column.x,column.z);
            if(chunk==null) {
                column.sentTo.clear();
                continue;
            }
            // Reconstruct each live section once, regardless of spectator count.
            ClientboundSectionBlocksUpdatePacket[] original=null;
            for(var viewer:viewers) {
                var id=viewer.getUUID();
                if(!tracks(viewer,column.x,column.z)) {
                    column.sentTo.remove(id);
                    continue;
                }
                boolean fresh=column.sentTo.add(id);
                if(restore && fresh)continue;
                if(!fresh && !restore && dirty.isEmpty())continue;
                for(int index=0;index<column.parts.size();index++) {
                    var frame=column.parts.get(index);
                    if(restore) {
                        // The live map may have changed since the snapshot. Never
                        // send an old inventory, sign, or a stale block state.
                        if(original==null)original=new ClientboundSectionBlocksUpdatePacket[column.parts.size()];
                        if(original[index]==null) {
                            var current=chunk.getSection(chunk.getSectionIndexFromSectionY(frame.key.y()));
                            original[index]=new ClientboundSectionBlocksUpdatePacket(frame.key,frame.cells,current);
                        }
                        viewer.connection.send(original[index]);
                    } else if(fresh || dirty.contains(frame.key)) {
                        viewer.connection.send(frame.image);
                        sent++;
                    }
                }
                if(restore)for(var entry:chunk.getBlockEntities().entrySet()) {
                    if(!scene.bySection.containsKey(SectionPos.of(entry.getKey())))continue;
                    var update=entry.getValue().getUpdatePacket();
                    if(update!=null)viewer.connection.send(update);
                }
            }
        }
        dirty.clear();
    }

    public void stop() {
        if(level==null)return;
        SHOWING.remove(level,this);
        if(cancelled!=null)cancelled.set(true);
        if(building!=null)building.cancel(false);
        try {
            if(visible)publish(true);
        } finally {
            scene=null;
            snapshot=null;
            building=null;
            cancelled=null;
            level=null;
            epoch=null;
            requested=visible=false;
            dirty.clear();
        }
    }

    private record Source(SectionPos key,LevelChunkSection copy) {}
    private static final class Column {
        final int x,z;
        final List<Frame> parts=new ArrayList<>();
        final Set<UUID> sentTo=new HashSet<>();
        Column(SectionPos key) { x=key.x(); z=key.z(); }
    }
    private record Frame(SectionPos key,Column column,ShortArraySet cells,ClientboundSectionBlocksUpdatePacket image) {}
    private record Scene(List<Column> columns,Map<SectionPos,Frame> bySection,
                         int input,int output,int top,int sections) {
        static Scene empty(){return new Scene(List.of(),Map.of(),0,0,BASE,0);}
    }
    private static final class Patch {
        final BitSet changed=new BitSet(4096);
        LevelChunkSection result;
        void mark(int x,int y,int z){changed.set(((x&15)<<8)|((z&15)<<4)|(y&15));}
    }

    private static Scene prepare(List<Source> input,LevelChunkSection air,int maxHeight,AtomicBoolean cancel) {
        var patches=new HashMap<SectionPos,Patch>();
        var materials=new ArrayList<BlockState>();
        for(var source:input) {
            if(cancel.get())return Scene.empty();
            var patch=new Patch();
            for(int cell=0;cell<4096;cell++) {
                int x=cell&15,z=(cell>>4)&15,y=cell>>8;
                var state=source.copy.getBlockState(x,y,z);
                if(state.isAir() || Math.abs((source.key.x()<<4)+x)>LIMIT ||
                        Math.abs((source.key.z()<<4)+z)>LIMIT)continue;
                if(materials.size()==MAX_CELLS) {
                    SkyWars2.LOGGER.warn("Spiral projection exceeded {} source cells",MAX_CELLS);
                    return Scene.empty();
                }
                // As with the gingerbread shell, substitute unstable/non-cube
                // materials. No detached block entities or invalid client NBT.
                materials.add(state.hasBlockEntity()||!state.getFluidState().isEmpty()||!state.isSolidRender()
                        ?Blocks.DIRT.defaultBlockState():state);
                patch.mark(x,y,z);
            }
            if(!patch.changed.isEmpty())patches.put(source.key,patch);
        }
        int count=materials.size();
        if(count==0 || maxHeight<1)return Scene.empty();

        // A conical helicoid. Each column has a phase from its polar angle.
        // Advancing once around the centre raises the sheet by exactly one
        // pitch, including across the atan2 seam. Adjacent turns have open air.
        int height=Math.clamp((int)Math.round(Math.cbrt(count*9.0/Math.PI)),1,maxHeight);
        int pitch=Math.max(4,Math.round(height/6f)), thick=Math.max(1,Math.round(pitch/3f));
        int radius=Math.clamp((int)Math.round(Math.sqrt(3.0*count*pitch/(Math.PI*height*thick))),1,LIMIT);
        int output=0;
        for(int x=-radius;x<=radius;x++) {
            if(cancel.get())return Scene.empty();
            for(int z=-radius;z<=radius;z++) {
                double r=Math.sqrt(x*x+z*z);
                if(r>radius)continue;
                int cap=(int)(height*(1.0-r/radius));
                int phase=(int)Math.floor(Math.atan2(z,x)*pitch/(2*Math.PI));
                boolean axis=r==0;
                for(int h=axis?0:phase-pitch;h<=cap;h+=axis?1:pitch) {
                    for(int t=Math.max(0,h);t<=Math.min(cap,axis?h:h+thick-1);t++) {
                        int y=BASE+t;
                        var key=SectionPos.of(x>>4,y>>4,z>>4);
                        var patch=patches.computeIfAbsent(key,unused->new Patch());
                        if(patch.result==null)patch.result=air.copy();
                        patch.mark(x,y,z);
                        patch.result.setBlockState(x&15,y&15,z&15,materials.get(output++%count),false);
                    }
                }
            }
        }
        var columns=new HashMap<Integer,Column>();
        var bySection=new HashMap<SectionPos,Frame>();
        for(var entry:patches.entrySet()) {
            if(cancel.get())return Scene.empty();
            var key=entry.getKey();
            var patch=entry.getValue();
            var column=columns.computeIfAbsent((key.x()<<16)|(key.z()&0xffff),unused->new Column(key));
            short[] values=new short[patch.changed.cardinality()];
            int n=0;
            for(int i=patch.changed.nextSetBit(0);i>=0;i=patch.changed.nextSetBit(i+1))values[n++]=(short)i;
            var cells=new ShortArraySet(values);
            var image=new ClientboundSectionBlocksUpdatePacket(key,cells,patch.result==null?air:patch.result);
            var frame=new Frame(key,column,cells,image);
            column.parts.add(frame);
            bySection.put(key,frame);
        }
        var ordered=new ArrayList<>(columns.values());
        ordered.sort(java.util.Comparator.comparingInt(c->c.x*c.x+c.z*c.z));
        return new Scene(ordered,bySection,count,output,BASE+height,bySection.size());
    }
}
