package me.skywars2.game.skills.levelups;

import java.util.Random;

public final class SantofactGenerationChecks {
    public static void main(String[] args) {
        for(double q:new double[]{0,1e-8,.1,.999,1,1.001,25,100,999.99,1000}) {
            for(int n=0;n<100;n++) {
                var a=Santofact.generate(new Random(n),q,t->true);
                if(Math.abs(a.quality()-q)>1e-7 || a.effects().size()!=3)
                    throw new AssertionError("Generated quality changed");
                if(!a.equals(Santofact.generate(new Random(n),q,t->true)))
                    throw new AssertionError("Deterministic case recovery changed");
                if(a.version()!=2)throw new AssertionError("Unexpected roll version");
                for(var effect:a.effects())if(Math.abs(effect.amount()-effect.trait().base()*effect.coefficient()*(effect.polarity()<0?-2.5:1))>1e-9)
                    throw new AssertionError("Incorrect live bonus or penalty amount");
            }
        }
        var maximum=Santofact.generate(new Random(5),1000,t->true);
        if(maximum.effects().get(0).coefficient()!=2 || maximum.effects().get(1).coefficient()!=2
                || maximum.effects().get(2).coefficient()!=0)throw new AssertionError("Maximum anchors");
        var oldEffects=java.util.List.of(maximum.effects().get(0),maximum.effects().get(1),
                new Santofact.Effect(maximum.effects().get(2).trait(),1,-1));
        var old=new Santofact(maximum.id(),1,maximum.form(),maximum.color(),oldEffects,10);
        var fresh=new Santofact(maximum.id(),2,maximum.form(),maximum.color(),oldEffects,100);
        if(old.withUniqueIdentity().quality()!=10 || fresh.quality()!=100
                || old.effects().get(2).amount()!=fresh.effects().get(2).amount())
            throw new AssertionError("Legacy pricing and common live penalty");
        var attack=Santofact.traits().stream().filter(t->t.key().equals("attack_damage")).findFirst().orElseThrow();
        if(attack.base()!=.8)throw new AssertionError("Single-perk basis not used");
        for(double q:new double[]{0,1e-8,1,1000}) {
            var edge=Santofact.generate(new Random(5){@Override public double nextDouble(){return Math.nextDown(1.0);}},q,t->true);
            if(!Double.isFinite(edge.effects().get(0).coefficient()))throw new AssertionError("Penalty RNG edge generated NaN");
        }
        int count=20000,upperHalf=0,strong=0;double totalQuality=0,totalPenalty=0,totalFraction=0;
        var random=new Random(26122026);
        var counts=new java.util.HashMap<String,int[]>();
        for(int n=0;n<count;n++) {
            var a=Santofact.drop(random,t->true);totalQuality+=a.quality();
            for(var effect:a.effects()) {
                var trait=effect.trait();
                if(trait.key().equals("mana")||trait.operation().equals("add_multiplied_base"))
                    throw new AssertionError("Retired mana or wrong multiplier");
                int[] seen=counts.computeIfAbsent(trait.key(),k->new int[2]);
                seen[trait.operation().equals("add_value")?0:1]++;
                if(trait.key().equals("scale")&&trait.base()>=0)
                    throw new AssertionError("Size benefit must be negative");
                if(trait.key().equals("friction_modifier")&&trait.base()!=.5)
                    throw new AssertionError("Friction must increase for either bonus operation");
            }
            var bad=a.effects().get(2);double utility=(a.effects().get(0).trait().utility()+a.effects().get(1).trait().utility())/2;
            double maximumPenalty=Math.min(2,4-SantofactMath.requiredStrength(a.quality(),utility));
            double fraction=bad.coefficient()/maximumPenalty;
            totalPenalty+=bad.coefficient();totalFraction+=fraction;
            if(fraction>=.5)upperHalf++;if(bad.coefficient()>=1)strong++;
        }
        if(counts.size()!=31)throw new AssertionError("Incomplete trait coverage");
        var friction=counts.get("friction_modifier");
        if(friction==null||friction[0]==0||friction[1]==0)throw new AssertionError("Missing friction operation");
        int paired=0;
        for(var row:counts.entrySet()) {
            int flat=row.getValue()[0],percent=row.getValue()[1];
            if(flat==0||percent==0)continue;
            paired++;
            if(Math.abs(flat-percent)>.12*(flat+percent))
                throw new AssertionError("Operation selection skew for "+row.getKey());
        }
        if(paired!=21)throw new AssertionError("Missing second operation "+paired);
        double mean=totalQuality/count,penaltyFraction=totalFraction/count;
        if(mean<8.5||mean>12.5||penaltyFraction<.73||penaltyFraction>.77||upperHalf<count*.85)
            throw new AssertionError("Drop balance: mean="+mean+", penaltyFraction="+penaltyFraction+", upperHalf="+upperHalf);
        System.out.println("Santofact frozen traits, quality boundaries and penalty-edge generation PASS");
        System.out.println("{\"samples\":"+count+",\"meanQuality\":"+mean+",\"meanPenalty\":"+totalPenalty/count
                +",\"meanFeasiblePenaltyFraction\":"+penaltyFraction+",\"upperHalfPenaltyShare\":"+(upperHalf/(double)count)
                +",\"atLeastBaselinePenaltyShare\":"+(strong/(double)count)+"}");
    }
}
