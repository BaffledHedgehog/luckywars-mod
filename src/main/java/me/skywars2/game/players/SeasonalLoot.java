package me.skywars2.game.players;

import java.util.Random;
import java.util.function.Predicate;
import me.skywars2.game.skills.levelups.Santofact;

/** Four times the former artifact probability, preserving relative odds within the fixed catalog. */
public final class SeasonalLoot {
    private static final int COMMON_WEIGHT=1000;
    public static final int ARTIFACT_WEIGHT=4*COMMON_WEIGHT;
    private SeasonalLoot(){}
    public static int weight(NewYearDrops.Entry entry){return (int)(10000/entry.quality())*(entry.kind().equals(NewYearDrops.REQUEST)?3:1);}
    public static int total(){return COMMON_WEIGHT+NewYearDrops.fixedOutputs().stream().mapToInt(SeasonalLoot::weight).sum();}
    public static NewYearDrops.Drop draw(long seed,Predicate<Santofact.Trait> supported){
        var random=new Random(seed);
        // Keep the original denominator. Adding three tickets to it as well
        // would only multiply the artifact probability by about 3.44.
        int total=total();
        int cursor=random.nextInt(total);
        if(cursor<ARTIFACT_WEIGHT)return NewYearDrops.Drop.artifact(Santofact.drop(random,supported).withUniqueIdentity());
        cursor=random.nextInt(total-COMMON_WEIGHT);
        for(var entry:NewYearDrops.fixedOutputs()){
            int count=weight(entry);
            if(cursor<count)return entry.kind().equals(NewYearDrops.REQUEST)?NewYearDrops.Drop.request(4+random.nextInt(3)):NewYearDrops.Drop.fixed(entry.kind());
            cursor-=count;
        }
        throw new IllegalStateException("Seasonal ticket outside catalog");
    }
}
