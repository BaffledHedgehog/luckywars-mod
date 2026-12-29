package me.skywars2.game.gui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.WeakHashMap;
import me.skywars2.game.skills.levelups.SantofactMath;

/** A projection of the committed result: animation never performs another draw. */
public final class NewDropRoulette {
    public static final int DEGREES=360;
    public static final int TICKS=100;
    private static final int HOLD_TICKS=8;
    private static final int BRAKE_TICKS=80;
    private static final int SINGLE_STOP=TICKS-HOLD_TICKS-1;
    private NewDropRoulette() {}

    public record Frame(int sector,List<Integer> pointers) {
        public Frame { pointers=List.copyOf(pointers); }
        public Frame(int sector,int pointer){this(sector,List.of(pointer));}
        public int pointer(){return pointers.getFirst();}
    }

    // Version 1 journals keep their original 40-tick lifetime after an update.
    public static int duration(int version){return version==1?40:TICKS;}

    // Small groups finish within the existing soundtrack. Larger groups extend
    // the tail by one tick per extra result, never stacking two cues on a tick.
    private static int spacing(int size){return Math.clamp(11/Math.max(1,size-1),1,4);}
    private static int firstStop(int size){return Math.max(BRAKE_TICKS,SINGLE_STOP-(size-1)*spacing(size));}
    public static int duration(NewDropUpgrader.Pending pending){
        if(pending.version()<3)return duration(pending.version());
        return Math.max(TICKS,BRAKE_TICKS+pending.size()+HOLD_TICKS);
    }
    public static int stoppingIndex(NewDropUpgrader.Pending pending){
        if(pending.version()<3)return -1;
        int size=pending.size(),delta=pending.phase()-firstStop(size),step=spacing(size);
        return delta>=0&&delta%step==0&&delta/step<size?delta/step:-1;
    }

    public static int sector(double chance){
        return Math.clamp((int)Math.ceil(chance*DEGREES),1,DEGREES-1);
    }

    public static Frame frame(NewDropUpgrader.Pending pending){
        if(pending.version()>=3)return PLANS.computeIfAbsent(pending.planKey(),key->new Plan(pending)).at(pending.phase());
        int sector=sector(SantofactMath.chance(pending.inputQuality(),pending.targetQuality()));
        // Stable cosmetic placement, independent of artifact stats and player RNG.
        double unit=.15+.7*((pending.token().hashCode()&0xffff)/65535.0);
        int end=pending.output()!=null?(int)(unit*sector):sector+(int)(unit*(DEGREES-sector));
        int spinTicks=duration(pending.version())-HOLD_TICKS;
        double t=Math.min(1,pending.phase()/(double)(spinTicks-1));
        double eased=1-Math.pow(1-t,3);
        int pointer=(int)Math.round((3*DEGREES+end)*eased)%DEGREES;
        return new Frame(sector,pointer);
    }

    // One projection per frozen batch on the game thread. No retained journal,
    // profile or player. A restored journal reconstructs exactly the same motion.
    private static final WeakHashMap<Object,Plan> PLANS=new WeakHashMap<>();
    private static final class Plan {
        final int sector,first,step;
        final int[] ends,firstAtAngle=new int[DEGREES];
        Plan(NewDropUpgrader.Pending pending) {
            int size=pending.size();
            first=firstStop(size);
            step=spacing(size);
            ends=new int[size];
            Arrays.fill(firstAtAngle,Integer.MAX_VALUE);
            double mean=0;
            for(int i=0;i<size;i++){
                var roll=pending.roll(i);
                mean+=(SantofactMath.chance(roll.inputQuality(),roll.targetQuality())-mean)/(i+1);
            }
            // Mixed-quality deposits share one mean sector. Each individual
            // result has already been drawn against that deposit's own odds.
            sector=sector(mean);
            int seed=pending.token().hashCode();
            for(int i=0;i<size;i++){
                var roll=pending.roll(i);
                double unit=.05+.9*(((roll.input().hashCode()^seed)&0xffff)/65535.0);
                int end=roll.output()!=null?(int)(unit*sector):sector+(int)(unit*(DEGREES-sector));
                ends[i]=end;
                firstAtAngle[end]=Math.min(firstAtAngle[end],first+i*step);
            }
        }

        private int angle(int index,int phase){
            int stop=first+index*step;
            if(phase>=stop)return ends[index];
            int cruise=stop-BRAKE_TICKS;
            int start=(int)((137L*index+22L*Math.min(phase,cruise))%DEGREES);
            if(phase<=cruise)return start;
            double t=(phase-cruise)/(double)BRAKE_TICKS;
            int distance=2*DEGREES+Math.floorMod(ends[index]-start,DEGREES);
            // Keep enough final speed that pixel rounding cannot stop the
            // pointer several ticks before the corresponding audio cue.
            return (start+(int)Math.round(distance*t*(1.94-.94*t)))%DEGREES;
        }

        Frame at(int phase){
            var angles=new BitSet(DEGREES);
            for(int a=0;a<DEGREES;a++)if(firstAtAngle[a]<=phase)angles.set(a);
            int moving=phase<first?0:(phase-first)/step+1;
            // At most 80 pointers are decelerating. All later ones still cruise
            // at a common speed, repeating the same angles every 360 indices.
            int limit=Math.min(ends.length,moving+BRAKE_TICKS+DEGREES);
            for(int i=moving;i<limit;i++)angles.set(angle(i,phase));
            int primary=angle(0,phase);
            var pointers=new ArrayList<Integer>(angles.cardinality());
            pointers.add(primary);
            angles.clear(primary);
            for(int a=angles.nextSetBit(0);a>=0;a=angles.nextSetBit(a+1))pointers.add(a);
            return new Frame(sector,pointers);
        }
    }
}
