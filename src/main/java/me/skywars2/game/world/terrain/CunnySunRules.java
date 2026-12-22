package me.skywars2.game.world.terrain;

/** Distances are to the closest point of an entity's box, measured from the sun center. */
public final class CunnySunRules {
    public static final double RADIUS=100, NEAR_RADIUS=150, FAR_RADIUS=200;
    public enum Zone {
        NONE(0,false), CORE(100_000_000,true), NEAR(5,false), FAR(2,false);
        public final float damage;
        public final boolean lava;
        Zone(float damage,boolean lava){this.damage=damage;this.lava=lava;}
    }
    private CunnySunRules(){}
    public static Zone zone(double distanceSquared){
        if(!Double.isFinite(distanceSquared)||distanceSquared<0)return Zone.NONE;
        if(distanceSquared<RADIUS*RADIUS)return Zone.CORE;
        if(distanceSquared<=NEAR_RADIUS*NEAR_RADIUS)return Zone.NEAR;
        if(distanceSquared<=FAR_RADIUS*FAR_RADIUS)return Zone.FAR;
        return Zone.NONE;
    }
}
