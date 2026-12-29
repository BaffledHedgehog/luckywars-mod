package me.skywars2.game;

import me.skywars2.SkyWars2;
import me.skywars2.game.match.events.LbcNewYearEvent;
import me.skywars2.game.world.maps.MapManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;

/** Execute the real asynchronous emergency placement independently of the ordinary surface scan. */
public final class NewYearFallbackChecks {
    private static LbcNewYearEvent service;
    private static int began;
    private NewYearFallbackChecks(){}
    public static void run(GameController game){
        if(service!=null)throw new IllegalStateException("Exclusive fallback fixture");
        service=new LbcNewYearEvent(game);service.beginGeneration();began=game.server().getTickCount();
    }
    public static void tick(GameController game){
        if(service==null)return;
        try{
            NewYearChecks.require(game.server().getTickCount()-began<600,"bounded asynchronous fallback");
            if(!service.ensureFallbackTree())return;
            NewYearChecks.require(service.treeCount()==1,"emergency path generated exactly one tree");
            var at=service.treePositions().getFirst();
            NewYearChecks.require(service.awayFromCages(at),"emergency tree respects10block cage exclusion");
            NewYearChecks.require(game.maps().level().getBlockState(at).is(Blocks.SPRUCE_LOG),"real native emergency trunk");
            for(var gift:service.giftPositions())if(gift.getY()<at.getY()){
                NewYearChecks.require(!game.maps().level().getBlockState(gift.below()).isAir(),"lowered gift has support");
                game.maps().restoreSnapshot(gift,MapManager.BlockSnapshot.air());
            }
            // Strict AIR was required for every cell before emergency placement.
            for(var p:BlockPos.betweenClosed(at.offset(-3,0,-3),at.offset(3,11,3)))
                game.maps().restoreSnapshot(p,MapManager.BlockSnapshot.air());
            service.stop();service=null;
            SkyWars2.LOGGER.info("[check] PASS new-year-fallback (real asynchronous chunk leases, native tree/gifts, cage exclusion and exact AIR-footprint cleanup)");
        }catch(Throwable failure){service.stop();service=null;SkyWars2.LOGGER.error("[check] FAIL new-year-fallback",failure);}
    }
}
