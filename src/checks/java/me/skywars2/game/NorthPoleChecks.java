package me.skywars2.game;

import eu.pb4.sgui.api.ClickType;
import eu.pb4.sgui.api.SguiUtils;
import eu.pb4.sgui.api.gui.SimpleGui;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import me.skywars2.SkyWars2;
import me.skywars2.game.gui.GameMenus;
import me.skywars2.game.gui.LbcCosmetics;
import me.skywars2.game.match.checkpoints.MatchRandomState;
import me.skywars2.game.world.maps.MapManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Native menu, packet, terrain, and actor checks using separated temporary areas on resident chunks. */
public final class NorthPoleChecks {
    private static final String ADVANCEMENT="lbc:true_advancements/event/new_year/father_frost_staff";
    private static final Identifier CRYSTAL=Identifier.parse("lbc:ice_crystal_small");
    private static final List<Block> WINTER=List.of(Blocks.SNOW_BLOCK,Blocks.POWDER_SNOW,Blocks.ICE,Blocks.BLUE_ICE,Blocks.PACKED_ICE);

    private NorthPoleChecks(){}

    public static void run(GameController game) throws ReflectiveOperationException {
        var owner=Objects.requireNonNull(game.server().getPlayerList().getPlayer(GameChecks.offlineUuid("TestAlpha")));
        var level=owner.level();var cosmetics=game.items().cosmetics();var queue=game.items().stonekivi();
        require(game.playing()&&level==game.maps().level()&&queue.queuedSnapshot().isEmpty(),"isolated active arena and empty shared queue");
        var stage=field(GameController.class,"stage");var previousStage=game.stage();
        var cosmeticsPolicy=field(LbcCosmetics.class,"policy");var policy=(LbcCosmetics.Policy)cosmeticsPolicy.get(cosmetics);
        var original=owner.chunkPosition();var chunk=level.getChunkSource().getChunkNow(original.x(),original.z());
        require(chunk!=null,"the fixture stays within the pre-existing resident chunk");
        var floor=new BlockPos(original.getMinBlockX(),level.getMaxY()-14,original.getMinBlockZ());
        var patches=new ArrayList<BlockPos>();
        patches.add(floor);
        int resident=0,open=0;
        for(int cx=-32;cx<32;cx++)for(int cz=-32;cz<32;cz++){
            var loaded=level.getChunkSource().getChunkNow(cx,cz);
            if(loaded==null)continue;
            resident++;
            for(int i=0;i<256;i++)
                if(loaded.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,i&15,i>>4)>=level.getMinY())open++;
            if(Math.max(Math.abs(cx-original.x()),Math.abs(cz-original.z()))<4)continue;
            var remote=new BlockPos(cx*16,floor.getY(),cz*16);
            if(!MapManager.insideArena(remote)||!MapManager.insideArena(remote.offset(15,0,15)))continue;
            if(patches.size()<17&&patches.stream().noneMatch(p->p.distManhattan(remote)<48))patches.add(remote);
        }
        require(patches.size()>=3,"distant resident terrain patches");
        var footprint=new HashSet<net.minecraft.world.level.ChunkPos>();
        for(var patch:patches)footprint.add(new net.minecraft.world.level.ChunkPos(patch.getX()>>4,patch.getZ()>>4));
        var anchor=floor.offset(8,1,8);var playerAt=Vec3.atBottomCenterOf(floor.offset(3,1,3));
        var terrain=new LinkedHashMap<BlockPos,MapManager.BlockSnapshot>();
        var saved=new RegenerationBeltChecks.Snapshot(game,owner);
        var savedRandom=MatchRandomState.capture(owner.getRandom());
        int randomTickSpeed=level.getGameRules().get(GameRules.RANDOM_TICK_SPEED);
        int snowHeight=level.getGameRules().get(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT);
        boolean raining=level.isRaining();
        var cow=new Cow(EntityTypes.COW,level);var largeCow=new Cow(EntityTypes.COW,level);
        int layeredColumns,crystalCount;
        try(var client=new RegenerationBeltChecks.ScheduledClient(game,owner)){
            try{
                checkMenu(game,owner,cosmetics,client);
                for(var patch:patches)for(var pos:BlockPos.betweenClosed(patch,patch.offset(15,0,15))){
                    terrain.put(pos.immutable(),game.maps().snapshot(level,pos));
                    level.setBlock(pos,Blocks.STONE.defaultBlockState(),Block.UPDATE_CLIENTS);
                }
                require(owner.teleportTo(level,playerAt.x,playerAt.y,playerAt.z,Set.of(),0,0,true),"native owner teleport");
                client.acknowledge();
                cow.setNoAi(true);cow.setNoGravity(true);
                cow.getAttribute(Attributes.SCALE).setBaseValue(1.2);
                cow.refreshDimensions();
                cow.setPos(anchor.getX()+.1,anchor.getY(),anchor.getZ()+.1);
                require(level.addFreshEntity(cow),"actual scaled mob publication");
                var expected=hitboxCells(cow,anchor);
                // Limit the fixture's write domain, and record every real native journaled write for restoration.
                cosmeticsPolicy.set(cosmetics,Proxy.newProxyInstance(LbcCosmetics.Policy.class.getClassLoader(),
                        new Class<?>[]{LbcCosmetics.Policy.class},(proxy,method,args)->{
                            if(method.getName().equals("admittedCell")){
                                var pos=(BlockPos)args[2];
                                if(args[1]!=level||!footprint.contains(new net.minecraft.world.level.ChunkPos(pos.getX()>>4,pos.getZ()>>4))
                                        ||pos.getY()<floor.getY()||pos.getY()>floor.getY()+4)return false;
                            }
                            if(method.getName().equals("write")){
                                var pos=(BlockPos)args[2];
                                terrain.computeIfAbsent(pos.immutable(),key->game.maps().snapshot(level,key));
                            }
                            try{return method.invoke(policy,args);}
                            catch(InvocationTargetException error){throw error.getCause();}
                        }));
                stage.set(game,GameController.Stage.ENDING);
                client.packets().clear();
                require(cosmetics.winner(owner,0),"unlocked victory publishes a North Pole job");
                require(cosmetics.winner(owner,0)&&queue.queuedSnapshot().size()==1,"repeated end signal keeps one job and one cast");
                var job=queue.queuedSnapshot().getFirst();require(job.postgame(),"work is admitted by the shared postgame queue");
                require(client.packets().stream().filter(packet->packet instanceof ClientboundSoundPacket sound
                        &&sound.getSound().value().location().toString().equals("minecraft:lbcsounds.snow_wand")).count()==1,"actual existing Snow Wand sound packet once");
                var due=field(job.getClass(),"due");
                var rng=field(job.getClass(),"rng");rng.setLong(job,439381L);
                queue.tick();
                require(cow.isRemoved()&&cow.getRemovalReason()==net.minecraft.world.entity.Entity.RemovalReason.DISCARDED,
                        "ordinary scaled mob discarded during its first enclosure quantum");
                var actors=new ArrayList<Display.ItemDisplay>();
                var rendered=new HashSet<BlockPos>();
                for(var e:level.getAllEntities())if(e instanceof Display.ItemDisplay display&&LbcCosmetics.managed(e)){
                    require(CRYSTAL.equals(display.getItemStack().get(DataComponents.ITEM_MODEL)),"same small ice crystal model as Ice Wand");
                    require(display.position().equals(Vec3.atCenterOf(display.blockPosition())),"native display centered in crystal block");
                    rendered.add(display.blockPosition());actors.add(display);
                }
                require(rendered.equals(expected)&&actors.size()==expected.size(),
                        "complete Frost-anchored native hitbox coverage: scale="+cow.getScale()+" body="+cow.getBoundingBox()
                                +" anchor="+anchor+" expected="+expected+" rendered="+rendered+" actors="+actors.size());
                require(expected.stream().allMatch(pos->level.getBlockState(pos).is(Blocks.BARRIER)),"crystals are backed by real collision blocks");
                var largeAnchor=floor.offset(11,1,11);
                largeCow.setNoAi(true);largeCow.setNoGravity(true);
                largeCow.getAttribute(Attributes.SCALE).setBaseValue(2.5);
                largeCow.refreshDimensions();
                largeCow.setPos(Vec3.atBottomCenterOf(largeAnchor));
                require(level.addFreshEntity(largeCow),"actual large mob publication");
                var largeExpected=hitboxCells(largeCow,largeAnchor);
                require(largeExpected.size()>24,"large fixture exceeds one crystal quantum: body="+largeCow.getBoundingBox()+" cells="+largeExpected.size());
                due.setInt(job,game.server().getTickCount());queue.tick();
                long firstCells=largeExpected.stream().filter(pos->level.getBlockState(pos).is(Blocks.BARRIER)).count();
                require(largeCow.getRemovalReason()==net.minecraft.world.entity.Entity.RemovalReason.DISCARDED
                        &&firstCells>0&&firstCells<largeExpected.size(),"large mob removed in its first quantum while the bounded enclosure continues: removal="
                        +largeCow.getRemovalReason()+" scale="+largeCow.getScale()+" body="+largeCow.getBoundingBox()
                        +" anchor="+largeAnchor+" first cells="+firstCells+" expected size="+largeExpected.size());
                var sweep=field(job.getClass(),"winter").get(job);
                var passes=field(sweep.getClass(),"passes");
                int firstPass=-1,peakQueue=0;
                long total=0,max=0;
                int ticks=Math.max(1,game.config().endingSeconds)*20-3;
                for(int tick=0;tick<ticks;tick++){
                    // Advance the shared scheduler without running unrelated world ticks.
                    due.setInt(job,game.server().getTickCount());
                    long start=System.nanoTime();
                    queue.tick();
                    long elapsed=System.nanoTime()-start;
                    total+=elapsed;
                    max=Math.max(max,elapsed);
                    peakQueue=Math.max(peakQueue,queue.queuedSnapshot().size());
                    if(firstPass<0&&passes.getInt(sweep)>0)firstPass=tick+3;
                }
                int remoteSnow=0,deepSnow=0;
                for(var patch:patches.subList(1,patches.size())){
                    for(var pos:BlockPos.betweenClosed(patch,patch.offset(15,0,15))){
                        var cover=level.getBlockState(pos.above());
                        if(WINTER.contains(level.getBlockState(pos).getBlock())&&cover.is(Blocks.SNOW)){
                            remoteSnow++;
                            if(cover.getValue(SnowLayerBlock.LAYERS)>=4)deepSnow++;
                        }
                    }
                }
                SkyWars2.LOGGER.info("[north-pole] resident={} openBefore={} patches={} remoteSnow={} deep={} firstPassTick={} passes={} meanUs={} peakUs={} maxQueue={}",
                        resident,open,patches.size(),remoteSnow,deepSnow,firstPass,passes.getInt(sweep),total/ticks/1000,max/1000,peakQueue);
                require(peakQueue==1&&firstPass>0,"complete resident sweep before lobby with bounded work");
                require(remoteSnow==(patches.size()-1)*256&&deepSnow==remoteSnow,"snow accumulates on every remote column, including ice");
                require(largeExpected.stream().allMatch(pos->level.getBlockState(pos).is(Blocks.BARRIER)),"large enclosure finishes every reserved cell: missing="
                        +largeExpected.stream().filter(pos->!level.getBlockState(pos).is(Blocks.BARRIER)).toList());
                for(var e:level.getAllEntities())if(e instanceof Display.ItemDisplay display&&LbcCosmetics.managed(e)
                        &&largeExpected.contains(display.blockPosition()))actors.add(display);
                require(actors.size()==expected.size()+largeExpected.size(),"all enclosure cells have native crystal displays");
                var converted=new HashSet<Block>();int layered=0;
                for(var cursor:BlockPos.betweenClosed(floor,floor.offset(15,0,15))){
                    var state=level.getBlockState(cursor);
                    if(WINTER.contains(state.getBlock()))converted.add(state.getBlock());
                    var above=level.getBlockState(cursor.above());
                    if(above.is(Blocks.SNOW)&&above.getValue(SnowLayerBlock.LAYERS)>=4)layered++;
                }
                require(converted.containsAll(WINTER),"ordinary non-random-ticking stone converts into every winter material: "+converted);
                require(layered>0,"snow accumulates past one deposition: "+layered);
                require(owner.isAlive()&&expected.stream().allMatch(pos->level.getBlockState(pos).is(Blocks.BARRIER)),
                        "players remain and snow ticks preserve completed mob crystals");
                require(client.packets().stream().anyMatch(packet->packet instanceof ClientboundLevelParticlesPacket snow
                        &&snow.particle().getType()==ParticleTypes.SNOWFLAKE&&snow.count()==64),"actual batched snowstorm packet");
                require(level.getGameRules().get(GameRules.RANDOM_TICK_SPEED)==randomTickSpeed
                        &&level.getGameRules().get(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT)==snowHeight
                        &&level.isRaining()==raining,"no global weather or game rule changes");
                stage.set(game,GameController.Stage.LOBBY);queue.tick();
                require(queue.queuedSnapshot().isEmpty(),"job retires with the postgame phase");
                cosmetics.stop();
                require(actors.stream().allMatch(Display.ItemDisplay::isRemoved),"canonical cosmetic reset removes all native displays");
                layeredColumns=layered;crystalCount=actors.size();
            }finally{
                stage.set(game,previousStage);cosmetics.stop();queue.stop();cosmeticsPolicy.set(cosmetics,policy);
                owner.closeContainer();cow.discard();largeCow.discard();
                terrain.forEach((pos,snapshot)->game.maps().restoreSnapshot(level,pos,snapshot));
                saved.restoreAttributes();saved.restore(game);saved.restoreUse();savedRandom.restore(owner.getRandom());client.acknowledge();
                game.players().save();
            }
        }
        SkyWars2.LOGGER.info("[check] PASS north-pole (native menu ownership, cast sound, snowstorm, all five terrain states, {} layered columns, {} exact mob crystal cells, postgame cleanup)",layeredColumns,crystalCount);
    }

    private static Set<BlockPos> hitboxCells(Cow cow,BlockPos anchor){
        var offset=Vec3.atBottomCenterOf(anchor).subtract(cow.position());
        var hitbox=cow.getBoundingBox().move(offset);
        var first=BlockPos.containing(hitbox.minX,hitbox.minY,hitbox.minZ);
        var last=BlockPos.containing(hitbox.maxX,hitbox.maxY,hitbox.maxZ);
        var cells=new HashSet<BlockPos>();
        for(var pos:BlockPos.betweenClosed(first,last))if(hitbox.intersects(new AABB(pos)))cells.add(pos.immutable());
        return cells;
    }

    private static void checkMenu(GameController game,ServerPlayer owner,LbcCosmetics cosmetics,RegenerationBeltChecks.ScheduledClient client){
        var profile=game.players().get(owner.getUUID());profile.winEffect=0;
        profile.lbcUnlocks.remove(ADVANCEMENT);profile.legacyUnlocks.remove(ADVANCEMENT);profile.revokedLegacyUnlocks.remove(ADVANCEMENT);
        var advancement=Objects.requireNonNull(game.server().getAdvancements().get(Identifier.parse(ADVANCEMENT)));
        for(var criterion:advancement.value().criteria().keySet())owner.getAdvancements().revoke(advancement,criterion);
        var players=game.server().getPlayerList();
        boolean op=players.isOp(owner.nameAndId());
        boolean debug=owner.entityTags().contains("skywars2.debug_perks");
        try{
            if(!op)players.op(owner.nameAndId());
            game.menus().openDebug(owner);
            owner.entityTags().remove("skywars2.debug_perks");
            require(game.canUseMenus(owner)&&!game.debugPerks(owner),"authorized menu access with the actual perk gate active");
            var gui=winMenu(game,owner);
            var locked=gui.getGuiElement(2).getItemStack().copy();
            gui.click(2,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
            require(profile.winEffect==0&&!cosmetics.unlocked(owner,LbcCosmetics.Kind.WIN,3),"locked reward cannot be selected");
            client.packets().clear();
            gui.click(2,ClickType.MOUSE_RIGHT,ContainerInput.PICKUP);
            var description=advancement.value().display().orElseThrow().description();
            require(client.packets().stream().anyMatch(packet->packet instanceof ClientboundSystemChatPacket chat
                    &&chat.content().getString().equals(description.getString())),"locked reward describes its actual advancement");
            for(var criterion:advancement.value().criteria().keySet())owner.getAdvancements().award(advancement,criterion);
            require(cosmetics.unlocked(owner,LbcCosmetics.Kind.WIN,3),"native advancement unlocks reward");
            gui=winMenu(game,owner);
            require(!ItemStack.matches(locked,gui.getGuiElement(2).getItemStack()),"unlocked native cosmetic card differs");
            gui.click(2,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
            require(profile.winEffect==3&&cosmetics.choice(owner,LbcCosmetics.Kind.WIN)==3,"menu saves victory ID 3");
        }finally{
            owner.closeContainer();
            if(debug)owner.entityTags().add("skywars2.debug_perks");else owner.entityTags().remove("skywars2.debug_perks");
            if(!op)players.deop(owner.nameAndId());
        }
    }

    private static SimpleGui winMenu(GameController game,ServerPlayer owner){
        game.menus().open(owner,GameMenus.Page.COSMETIC_WINS);
        var gui=SguiUtils.getCurrentGui(owner);
        require(gui instanceof SimpleGui menu&&menu.getGuiElement(2)!=null,"native victory menu has its third cosmetic card");
        return (SimpleGui)gui;
    }

    private static Field field(Class<?> owner,String name) throws ReflectiveOperationException {
        var result=owner.getDeclaredField(name);result.setAccessible(true);return result;
    }

    private static void require(boolean value,String detail){
        if(!value)throw new IllegalStateException("North Pole: "+detail);
    }
}
