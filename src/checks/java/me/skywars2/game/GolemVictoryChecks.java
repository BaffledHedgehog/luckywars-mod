package me.skywars2.game;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Set;
import me.skywars2.SkyWars2;
import me.skywars2.game.gui.GolemVictory;
import me.skywars2.game.world.maps.MapManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Exercise an actual collision in a resident, otherwise empty volume, without advancing the round. */
final class GolemVictoryChecks {
    private static void require(boolean value,String why){
        if(!value)throw new IllegalStateException("Golem victory: "+why);
    }

    static void run(GameController game){
        var level=game.maps().level();
        require(game.playing()&&!level.players().isEmpty(),"playing arena with a resident user");
        var player=level.players().getFirst();
        var center=new BlockPos(player.getBlockX(),Math.min(level.getMaxY()-6,player.getBlockY()+70),player.getBlockZ());
        var cells=new LinkedHashMap<BlockPos,MapManager.BlockSnapshot>();
        var before=new HashSet<Entity>();
        for(var e:level.getAllEntities())before.add(e);
        for(var p:BlockPos.betweenClosed(center.offset(-1,-1,-1),center.offset(1,1,1))){
            require(level.hasChunkAt(p)&&level.getBlockState(p).isAir(),"fixture requires untouched air");
            cells.put(p.immutable(),game.maps().snapshot(level,p));
        }
        var palette=Set.of(Blocks.DIRT,Blocks.COARSE_DIRT,Blocks.CONCRETE.pick(DyeColor.BROWN),
                Blocks.CONCRETE_POWDER.pick(DyeColor.BROWN),Blocks.WOOL.pick(DyeColor.BROWN),
                Blocks.DYED_TERRACOTTA.pick(DyeColor.BROWN));
        int flags=Block.UPDATE_CLIENTS|Block.UPDATE_SKIP_ALL_SIDEEFFECTS;
        var old=game.stage();
        var effect=new GolemVictory(game);
        try {
            var stage=GameController.class.getDeclaredField("stage");
            stage.setAccessible(true);
            try {
                stage.set(game,GameController.Stage.ENDING);
                for(var pos:cells.keySet())level.setBlock(pos,Blocks.STONE.defaultBlockState(),flags);
                effect.start();
                effect.tick();
                var balls=new ArrayList<Snowball>();
                for(var e:level.getAllEntities())if(e instanceof Snowball b&&!before.contains(e))balls.add(b);
                require(!balls.isEmpty()&&balls.size()<=20,"global limit and first eruption");
                for(var ball:balls){
                    var v=ball.getDeltaMovement();
                    require(!ball.shouldBeSaved()&&Identifier.parse("lbc:poop_ball").equals(ball.getItem().get(DataComponents.ITEM_MODEL)),"native projectile model");
                    require(v.y==0&&Math.abs(v.x)<=.5&&Math.abs(v.z)<=.5,"first launch velocity");
                }
                var ball=balls.getFirst();
                ball.setPos(center.getX()+.5,center.getY()+3.25,center.getZ()+.5);
                ball.setDeltaMovement(0,-2,0);
                ball.tick();
                require(ball.isRemoved(),"native snowball collision");
                // The top face of the stone cube is the center of the impact.
                for(var p:cells.keySet()){
                    if(p.getY()<center.getY())require(level.getBlockState(p).is(Blocks.STONE),"outside impact");
                    else require(palette.contains(level.getBlockState(p).getBlock()),"inside impact "+p);
                }
                var fragments=new ArrayList<FallingBlockEntity>();
                for(var e:level.getAllEntities())if(e instanceof FallingBlockEntity b&&!before.contains(e))fragments.add(b);
                require(fragments.size()==3,"three real falling blocks");
                for(var fragment:fragments){
                    var v=fragment.getDeltaMovement();
                    require(!fragment.shouldBeSaved()&&palette.contains(fragment.getBlockState().getBlock()),"falling block palette");
                    require(v.y>=.2&&v.y<=.7&&Math.abs(v.x)<=.5&&Math.abs(v.z)<=.5,"falling block velocity");
                }
                effect.stop();
                require(balls.stream().allMatch(Entity::isRemoved)&&fragments.stream().allMatch(Entity::isRemoved),"cleanup");
            } finally {
                stage.set(game,old);
                effect.stop();
                cells.forEach((p,s)->game.maps().restoreSnapshot(level,p,s,flags));
            }
        } catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
        SkyWars2.LOGGER.info("[check] PASS golem-victory (native snowball, collision, palette, 3 falling blocks, cleanup)");
    }
}
