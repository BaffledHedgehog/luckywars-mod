package me.skywars2.game.skills.levelups;

import java.util.Random;

public final class SantofactGenerationChecks {
    private static int peak(int rgb) {
        return Math.max(rgb>>16,Math.max(rgb>>8&255,rgb&255));
    }

    public static void main(String[] args) {
        for(double q:new double[]{0,1e-8,.1,.999,1,1.001,25,100,999.99,1000}) {
            for(int n=0;n<100;n++) {
                var a=Santofact.generate(new Random(n),q,t->true);
                if(Math.abs(a.quality()-q)>1e-7 || a.effects().size()!=3)
                    throw new AssertionError("Generated quality changed");
                if(!a.equals(Santofact.generate(new Random(n),q,t->true)))
                    throw new AssertionError("Deterministic case recovery changed");
                if(a.version()!=3)throw new AssertionError("Unexpected roll version");
                double total=0,raw=0;
                for(var effect:a.effects()){
                    double bases=a.amount(effect)/effect.basis();
                    if(!Double.isFinite(bases)||Math.signum(effect.basis())!=Math.signum(effect.trait().base()))
                        throw new AssertionError("Incorrect live effect");
                    if(effect.polarity()>0) {
                        double ceiling=3-Math.max(0,effect.trait().utility()-.2)*1.25;
                        total+=bases/ceiling*1.5;
                        raw+=bases;
                    } else if(Math.abs(bases+effect.coefficient()*2*2.5)>1e-9)
                        throw new AssertionError("Incorrect live penalty");
                }
                if(total>Santofact.bonusLimit(q)+1e-9 || total<.9*Santofact.bonusLimit(q)-1e-9
                        || raw>3+1e-9 || (q==1000 && Math.abs(total-1.5)>1e-9))
                    throw new AssertionError("Joint budget at "+q+": "+total);
                if(q==1000 && a.amount(a.effects().get(2))!=0)throw new AssertionError("Maximum penalty");
            }
        }
        for(int seed=0;seed<100;seed++) {
            for(double q:new double[]{0,1,10,100,250,499,500,500.01,501,750,999,1000}) {
                var a=Santofact.generate(new Random(seed),q,t->true);
                int rgb=a.displayColor();
                var copy=a.withUniqueIdentity();
                if(a.bright()!=(q>500) || peak(rgb)!=104+Math.round(151*Math.min(q,500)/500)
                        || peak(a.brightColor())!=210+Math.round(45*Math.max(q-500,0)/500)
                        || copy.displayColor()!=rgb || copy.brightColor()!=a.brightColor())
                    throw new AssertionError("Nonlinear or unstable appearance at "+q);
            }
        }
        var pairs=new java.util.HashSet<java.util.Set<String>>();
        int endpoints=0;
        var rng=new Random(98765);
        for(int i=0;i<50000;i++) {
            var roll=Santofact.generate(rng,1000,t->true);
            var first=roll.effects().get(0);
            var second=roll.effects().get(1);
            pairs.add(java.util.Set.of(first.trait().key(),second.trait().key()));
            if(first.coefficient()==0 || second.coefficient()==0)endpoints++;
        }
        if(pairs.size()!=465 || endpoints<50 || endpoints>150)throw new AssertionError("Maximum pair and endpoint coverage");
        System.out.println("Q1000: "+pairs.size()+" distinct pairs, "+endpoints+"/50000 single-stat splits");
        var maximum=Santofact.generate(new Random(5),1000,t->true);
        var attack=Santofact.traits().stream().filter(t->t.key().equals("attack_damage")).findFirst().orElseThrow();
        var regen=Santofact.traits().stream().filter(t->t.key().equals("mana_regeneration")).findFirst().orElseThrow();
        var armor=Santofact.traits().stream().filter(t->t.key().equals("armor")).findFirst().orElseThrow();
        var scale=Santofact.traits().stream().filter(t->t.key().equals("scale")).findFirst().orElseThrow();
        var oxygen=Santofact.traits().stream().filter(t->t.key().equals("oxygen_bonus")).findFirst().orElseThrow();
        for(double share:new double[]{0,.25,.5,.75,1}) {
            for(boolean weak:new boolean[]{false,true}) {
                var a=new Santofact.Effect(weak?scale:attack,1.5*share,1);
                var b=new Santofact.Effect(weak?oxygen:regen,1.5*(1-share),1);
                var stored=new Santofact(maximum.id(),3,"cube",0,java.util.List.of(a,b,new Santofact.Effect(armor,0,-1)),1000);
                double cap=weak?3:2;
                if(stored.bases(a)!=cap*share || stored.bases(b)!=cap*(1-share))
                    throw new AssertionError("V3 allocation, including one-stat extremes");
            }
        }
        var blast=Santofact.traits().stream().filter(t->t.key().equals("explosion_knockback_resistance")).findFirst().orElseThrow();
        var regular=Santofact.traits().stream().filter(t->t.key().equals("knockback_resistance")).findFirst().orElseThrow();
        var previous=new Santofact.Trait(blast.key(),blast.attribute(),"","add_value",.35,.4);
        if(blast.utility()!=.26||regular.utility()!=.65)throw new AssertionError("Only blast utility changes");
        for(int version=1;version<=3;version++){
            var plus=new Santofact.Effect(previous,version==3?.75:1,1);
            var pair=new Santofact.Effect(regular,plus.coefficient(),1);
            var item=new Santofact(maximum.id(),version,"cube",0,java.util.List.of(plus,pair,new Santofact.Effect(armor,version==3?0:1,-1)),version==3?1000:1);
            double split=version==3?.5:.25;
            if(Math.abs(item.amount(plus)-.35*2.925*split)>1e-10
                    || Math.abs(item.amount(pair)-regular.base()*2.4375*split)>1e-10)
                throw new AssertionError("Old resistance allocation v"+version);
        }
        var oldPenalty=new Santofact.Effect(previous,.5,-1);
        var newPenalty=new Santofact.Effect(blast,.5,-1);
        double frozen=Santofact.budget(1,oldPenalty),current=Santofact.budget(1,newPenalty);
        for(var bad:java.util.List.of(oldPenalty,newPenalty)){
            double share=bad==oldPenalty?frozen:current;
            var first=new Santofact.Effect(attack,share*.25,1);
            var second=new Santofact.Effect(regen,share*.75,1);
            var saved=new Santofact(maximum.id(),3,"cube",0,java.util.List.of(first,second,bad),1);
            if(Math.abs(saved.bases(first)-current/3)>1e-10 || Math.abs(saved.bases(second)-current)>1e-10
                    || Math.abs(saved.amount(bad)+.875)>1e-10)
                throw new AssertionError("Blast drawback credit and actual penalty must be independent");
        }
        var oldEffects=java.util.List.of(new Santofact.Effect(attack,2,1),new Santofact.Effect(regen,2,1),
                new Santofact.Effect(armor,1,-1));
        var old=new Santofact(maximum.id(),1,maximum.form(),maximum.color(),oldEffects,10);
        var fresh=new Santofact(maximum.id(),2,maximum.form(),maximum.color(),oldEffects,100);
        if(old.withUniqueIdentity().quality()!=10 || fresh.quality()!=100
                || old.amount(oldEffects.get(2))!=fresh.amount(oldEffects.get(2)))
            throw new AssertionError("Legacy pricing and common live penalty");
        if(attack.base()!=.8)throw new AssertionError("Single-perk basis not used");
        var mining=new Santofact.Trait("block_break_speed","minecraft:block_break_speed","","add_multiplied_total",1,.45);
        var reach=new Santofact.Trait("block_interaction_range","minecraft:block_interaction_range","","add_value",3,.5);
        var saved=java.util.List.of(new Santofact.Effect(attack,2,1),new Santofact.Effect(mining,1.98,1),
                new Santofact.Effect(reach,1.31/7.5,-1));
        double price=SantofactMath.quality(2,1.98,1.31/7.5,.725);
        var item=new Santofact(maximum.id(),2,"cube",0,saved,price);
        if(Math.abs(item.quality()-108.1)>.1 || Math.abs(item.amount(saved.get(0))-.5384284977)>1e-9
                || Math.abs(item.amount(saved.get(1))-.2238369253)>1e-9 || Math.abs(item.amount(saved.get(2))+2.62)>1e-9)
            throw new AssertionError("Stored price and rebalanced amounts");
        var flatMining=new Santofact.Trait("block_break_speed","minecraft:block_break_speed","","add_value",1,.45);
        for(int slot=0;slot<3;slot++) {
            var duplicate=new java.util.ArrayList<Santofact.Effect>();
            for(int i=0;i<3;i++) {
                var trait=i==slot?mining:i==(slot+1)%3?flatMining:attack;
                duplicate.add(new Santofact.Effect(trait,1,i==2?-1:1));
            }
            try {
                new Santofact(item.id(),2,"cube",0,duplicate,1);
                throw new AssertionError("Same attribute accepted twice across operations");
            } catch(IllegalArgumentException ex) {
                if(!ex.getMessage().contains("distinct"))throw ex;
            }
        }
        for(double q:new double[]{0,1e-8,1,1000}) {
            var edge=Santofact.generate(new Random(5){@Override public double nextDouble(){return Math.nextDown(1.0);}},q,t->true);
            if(!Double.isFinite(edge.effects().get(0).coefficient()))throw new AssertionError("Penalty RNG edge generated NaN");
        }
        int count=20000,upperHalf=0,strong=0,high=0,belowMedian=0;double totalQuality=0,totalPenalty=0,totalFraction=0;
        var random=new Random(26122026);
        var counts=new java.util.HashMap<String,int[]>();
        for(int n=0;n<count;n++) {
            var a=Santofact.drop(random,t->true);totalQuality+=a.quality();
            if(a.quality()>=100)high++;
            if(a.quality()<16)belowMedian++;
            if(a.quality()<1)throw new AssertionError("Santa case dropped a sub-Q1 artifact");
            var targets=new java.util.HashSet<String>();
            for(var effect:a.effects()) {
                var trait=effect.trait();
                if(!targets.add(trait.attribute().isEmpty()?trait.resource():trait.attribute()))
                    throw new AssertionError("Duplicate Santofact target: "+trait.key());
                if(trait.key().equals("mana")||trait.operation().equals("add_multiplied_base"))
                    throw new AssertionError("Retired mana or wrong multiplier");
                int[] seen=counts.computeIfAbsent(trait.key(),k->new int[2]);
                seen[trait.operation().equals("add_value")?0:1]++;
                if(trait.key().equals("scale")&&trait.base()>=0)
                    throw new AssertionError("Size benefit must be negative");
                if(trait.key().equals("friction_modifier")&&trait.base()!=.5)
                    throw new AssertionError("Friction must increase for either bonus operation");
            }
            var bad=a.effects().get(2);
            double maximumPenalty=Santofact.penaltyLimit(a.quality());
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
        if(Math.abs(high/(double)count-.08)>.01||Math.abs(belowMedian/(double)count-.5)>.02)
            throw new AssertionError("Unexpected Santa quality distribution: below Q16="+belowMedian+", Q100+="+high);
        if(mean<24||mean>28||penaltyFraction<.73||penaltyFraction>.77||upperHalf<count*.85)
            throw new AssertionError("Drop balance: mean="+mean+", penaltyFraction="+penaltyFraction+", upperHalf="+upperHalf);
        System.out.println("Santofact frozen traits, quality boundaries and penalty-edge generation PASS");
        System.out.println("{\"samples\":"+count+",\"quality100Plus\":"+high+",\"meanQuality\":"+mean+",\"meanPenalty\":"+totalPenalty/count
                +",\"meanFeasiblePenaltyFraction\":"+penaltyFraction+",\"upperHalfPenaltyShare\":"+(upperHalf/(double)count)
                +",\"atLeastBaselinePenaltyShare\":"+(strong/(double)count)+"}");
    }
}
