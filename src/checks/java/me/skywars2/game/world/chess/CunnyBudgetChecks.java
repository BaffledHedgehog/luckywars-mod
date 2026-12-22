package me.skywars2.game.world.chess;

import me.skywars2.game.world.terrain.CunnyDamageBudget;

public final class CunnyBudgetChecks {
    public static void main(String[] args){
        var budget=new CunnyDamageBudget();
        require(budget.accept(7,100)==1&&budget.pending()==6,"first payment capped at one");
        require(budget.accept(5,100)==0&&budget.pending()==11,"same-tick accepted hit fully deferred");
        require(budget.take(109)==0&&budget.take(110)==1&&budget.pending()==10,"ten-tick boundary");
        require(budget.take(400)==1&&budget.take(400)==0,"lag never catches up with several payments in one tick");
        var small=new CunnyDamageBudget();
        require(small.accept(.25f,0)==.25f&&small.accept(.75f,9)==0&&small.take(10)==.75f,"fractional payments keep their cooldown");
        require(small.pending()==0&&small.take(20)==0,"exhausted debt does no damage");
        System.out.println("Cunny damage budget checks passed");
    }
    private static void require(boolean value,String why){if(!value)throw new AssertionError(why);}
}
