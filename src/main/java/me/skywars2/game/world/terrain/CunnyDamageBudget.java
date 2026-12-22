package me.skywars2.game.world.terrain;

/** A payment starts its own ten-tick cooldown, including a fractional payment. */
public final class CunnyDamageBudget {
    private double pending;
    private long nextPayment;
    public CunnyDamageBudget() {}
    public CunnyDamageBudget(double pending,long nextPayment){this.pending=pending;this.nextPayment=nextPayment;}
    public double pending(){return pending;}
    public long nextPayment(){return nextPayment;}
    public float accept(float amount,long tick){
        if(!(amount>0)||!Float.isFinite(amount))return 0;
        pending+=amount;return take(tick);
    }
    public float take(long tick){
        if(pending<=0||tick<nextPayment)return 0;
        float paid=(float)Math.min(1,pending);pending=Math.max(0,pending-paid);nextPayment=tick+10;return paid;
    }
}
