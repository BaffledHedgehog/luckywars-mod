package me.skywars2.game.players;

import java.util.Random;
import java.util.function.Predicate;
import me.skywars2.game.skills.levelups.Santofact;

/** One ordinary ticket for the artifact family, then inverse-quality tickets for the fixed catalog. */
public final class SeasonalLoot {
    public static final int ARTIFACT_WEIGHT=1000;
    private SeasonalLoot(){}
    public static int weight(NewYearDrops.Entry entry){return (int)(10000/entry.quality())*(entry.kind().equals(NewYearDrops.REQUEST)?3:1);}
    public static int total(){return ARTIFACT_WEIGHT+NewYearDrops.fixedOutputs().stream().mapToInt(SeasonalLoot::weight).sum();}
    public static NewYearDrops.Drop draw(long seed,Predicate<Santofact.Trait> supported){
        var random=new Random(seed);int cursor=random.nextInt(total());
        if(cursor<ARTIFACT_WEIGHT)return NewYearDrops.Drop.artifact(Santofact.drop(random,supported).withUniqueIdentity());
        cursor-=ARTIFACT_WEIGHT;
        for(var entry:NewYearDrops.fixedOutputs()){
            int count=weight(entry);
            if(cursor<count)return entry.kind().equals(NewYearDrops.REQUEST)?NewYearDrops.Drop.request(4+random.nextInt(3)):NewYearDrops.Drop.fixed(entry.kind());
            cursor-=count;
        }
        throw new IllegalStateException("Seasonal ticket outside catalog");
    }
}
