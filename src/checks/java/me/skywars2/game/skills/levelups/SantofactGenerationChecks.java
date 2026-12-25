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
                for(var effect:a.effects())if(Math.abs(effect.amount()-effect.trait().base()*effect.coefficient()*effect.polarity())>1e-9)
                    throw new AssertionError("Negative effect is not the exact inverse");
            }
        }
        var maximum=Santofact.generate(new Random(5),1000,t->true);
        if(maximum.effects().get(0).coefficient()!=2 || maximum.effects().get(1).coefficient()!=2
                || maximum.effects().get(2).coefficient()!=0)throw new AssertionError("Maximum anchors");
        var attack=Santofact.traits().stream().filter(t->t.key().equals("attack_damage")).findFirst().orElseThrow();
        if(attack.base()!=.8)throw new AssertionError("Single-perk basis not used");
        System.out.println("Santofact frozen traits, all quality boundaries and deterministic generation PASS");
    }
}
