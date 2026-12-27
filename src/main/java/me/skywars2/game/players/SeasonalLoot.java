package me.skywars2.game.players;

import java.util.Random;
import java.util.function.Predicate;
import me.skywars2.game.skills.levelups.Santofact;

/** Santa case only. The upgrader uses the original qualities directly. */
public final class SeasonalLoot {
    private static final int COMMON_WEIGHT=1000;
    public static final int ARTIFACT_WEIGHT=4*COMMON_WEIGHT;
    private SeasonalLoot(){}
    public static int weight(NewYearDrops.Entry entry){return (int)(10000/entry.quality())*(entry.kind().equals(NewYearDrops.REQUEST)?3:1);}
    private static final int FIXED=NewYearDrops.fixedOutputs().stream().mapToInt(SeasonalLoot::weight).sum();
    public static int total(){return COMMON_WEIGHT+FIXED;}
    // The old draw picked artifacts first, then sampled the fixed catalog.
    // Express both branches in the same units before halving the frame probability.
    private static final long ALL=(long)total()*FIXED;
    private static final long ARTIFACTS=(long)ARTIFACT_WEIGHT*FIXED;
    private static final long FRAMES=(long)(total()-ARTIFACT_WEIGHT)*NewYearDrops.fixedOutputs().stream()
            .filter(e->NewYearDrops.frameId(e.kind())>0).mapToInt(SeasonalLoot::weight).sum();

    public static String drawKind(Random random){
        boolean frame=random.nextLong(2*ALL)<FRAMES;
        // Keep the original conditional odds within each group, including artifacts.
        long cursor=random.nextLong(frame?FRAMES:ALL-FRAMES);
        if(!frame){
            if(cursor<ARTIFACTS)return NewYearDrops.ARTIFACT;
            cursor-=ARTIFACTS;
        }
        for(var entry:NewYearDrops.fixedOutputs()){
            if((NewYearDrops.frameId(entry.kind())>0)!=frame)continue;
            cursor-=(long)(total()-ARTIFACT_WEIGHT)*weight(entry);
            if(cursor<0)return entry.kind();
        }
        throw new IllegalStateException("Seasonal ticket outside catalog");
    }
    public static NewYearDrops.Drop draw(long seed,Predicate<Santofact.Trait> supported){
        var random=new Random(seed);
        String kind=drawKind(random);
        if(kind.equals(NewYearDrops.ARTIFACT))return NewYearDrops.Drop.artifact(Santofact.drop(random,supported).withUniqueIdentity());
        return kind.equals(NewYearDrops.REQUEST)?NewYearDrops.Drop.request(4+random.nextInt(3)):NewYearDrops.Drop.fixed(kind);
    }
}
