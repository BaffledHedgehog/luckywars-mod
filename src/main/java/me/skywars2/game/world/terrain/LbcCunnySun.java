package me.skywars2.game.world.terrain;

import com.mojang.math.Transformation;
import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.elements.ItemDisplayElement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import me.skywars2.game.GameController;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Ownerless environmental suns. Shared manually tracked displays need no terrain or center chunk. */
public final class LbcCunnySun {
    public static final Identifier MODEL=Identifier.parse("lbc:cunny_sun");
    public static final int GLOW_COLOR=0xF6B411;
    public record Image(UUID id,ResourceKey<Level> level,Vec3 center,String epoch){}
    private record Sun(Image image,ServerLevel level,AABB bounds){}
    private record Visual(ElementHolder holder,ItemDisplayElement display){}
    private final GameController game;
    private final List<Sun> suns=new ArrayList<>();
    private final Map<UUID,Visual> visuals=new HashMap<>();
    private final SunDisplayInitialization initialization;
    private long attempts;
    public LbcCunnySun(GameController game){this.game=game;initialization=new SunDisplayInitialization(game);}
    public SunDisplayInitialization initialization(){return initialization;}
    public int count(){return suns.size();}
    public long attempts(){return attempts;}
    public boolean create(ServerPlayer player){
        add(new Image(UUID.randomUUID(),player.level().dimension(),player.position(),game.items().epoch()));
        tickPresentation();return true;
    }
    private void add(Image image){
        var level=game.server().getLevel(image.level);
        if(level==null||!Double.isFinite(image.center.x)||!Double.isFinite(image.center.y)||!Double.isFinite(image.center.z))
            throw new IllegalArgumentException("Sun needs an existing dimension and finite center");
        suns.add(new Sun(image,level,new AABB(image.center,image.center).inflate(CunnySunRules.FAR_RADIUS)));
    }
    public List<Image> state(){return suns.stream().map(Sun::image).toList();}
    public void restore(List<Image> images,boolean publish){stop();for(var image:images)add(image);if(publish)tickPresentation();}
    public void tickDamage(){
        if(!game.playing()||game.stage()==GameController.Stage.ENDING)return;
        for(var sun:List.copyOf(suns)){
            if(!sun.image.epoch.equals(game.items().epoch())||game.items().timeStop().stopped(sun.level))continue;
            // Native entity-section lookup visits loaded occupants only. It never requests terrain or chunks.
            for(var entity:sun.level.getEntities((Entity)null,sun.bounds,entity->entity.isAlive()&&!entity.isRemoved())){
                var zone=CunnySunRules.zone(entity.getBoundingBox().distanceToSqr(sun.image.center));
                if(zone==CunnySunRules.Zone.NONE)continue;
                attempts++;
                // No caster/direct entity: all owners, teams, creatures and loose items use native fire rules.
                // In particular, do NOT reset invulnerability/HurtTime or fabricate a new hit after rejection.
                entity.hurtServer(sun.level,zone.lava?sun.level.damageSources().lava():sun.level.damageSources().inFire(),zone.damage);
            }
        }
    }
    public void tickPresentation(){
        if(!game.playing()||game.stage()==GameController.Stage.ENDING){stop();return;}
        initialization.tick();
        if(suns.removeIf(sun->!sun.image.epoch.equals(game.items().epoch())))clearVisuals();
        var online=game.server().getPlayerList();
        if(suns.isEmpty()){clearVisuals();return;}
        for(var sun:suns){
            var visual=visuals.computeIfAbsent(sun.image.id,ignored->createVisual(sun));
            for(var connection:List.copyOf(visual.holder.getWatchingPlayers())){
                var player=connection.player;
                if(player.level()!=sun.level||online.getPlayer(player.getUUID())!=player||player.connection!=connection)
                    visual.holder.stopWatching(connection);
            }
            // Manual watchers bypass normal server entity tracking range and chunk tickets.
            for(var player:online.getPlayers())if(player.level()==sun.level)visual.holder.startWatching(player);
        }
    }
    private Visual createVisual(Sun sun){
        var stack=new ItemStack(Items.PAPER);stack.set(DataComponents.ITEM_MODEL,MODEL);
        var display=initialization.createElement(sun.level,sun.image.center,stack);display.setItemDisplayContext(ItemDisplayContext.NONE);
        display.setBillboardMode(Display.BillboardConstraints.FIXED);display.setDisplaySize(0,0);
        // Native distance gate: d² < (view_range * 64 * client_view_scale)².
        // A finite Float.MAX_VALUE comfortably covers every legal world coordinate.
        display.setViewRange(Float.MAX_VALUE);display.setInterpolationDuration(0);display.setTeleportDuration(0);
        display.setGlowing(true);display.setGlowColorOverride(GLOW_COLOR);
        var holder=initialization.createHolder(sun.level,sun.image.center,display);
        display.setTransformation(new Transformation(new Vector3f(),new Quaternionf(),new Vector3f(1),new Quaternionf()));
        game.visualTracking().attach(holder,sun.level,()->sun.image.center);
        holder.tick();return new Visual(holder,display);
    }
    private void clearVisuals(){for(var visual:visuals.values())visual.holder.destroy();visuals.clear();}
    public void stop(){clearVisuals();initialization.stop();suns.clear();}
    public int viewerCount(){return visuals.values().stream().mapToInt(visual->visual.holder.getWatchingPlayers().size()).sum();}
    public ItemDisplayElement display(ServerPlayer viewer,UUID sun){var visual=visuals.get(sun);return visual!=null&&visual.holder.getWatchingPlayers().contains(viewer.connection)?visual.display:null;}
}
