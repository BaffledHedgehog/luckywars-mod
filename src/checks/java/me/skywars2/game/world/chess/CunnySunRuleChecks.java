package me.skywars2.game.world.chess;

import me.skywars2.game.world.terrain.CunnySunRules;
import me.skywars2.game.world.terrain.CunnySunRules.Zone;

public final class CunnySunRuleChecks {
    public static void main(String[] args){
        require(CunnySunRules.zone(0)==Zone.CORE&&CunnySunRules.zone(9999.99)==Zone.CORE,"inside sphere");
        require(CunnySunRules.zone(10000)==Zone.NEAR&&CunnySunRules.zone(22500)==Zone.NEAR,"surface through fifty blocks");
        require(CunnySunRules.zone(22500.01)==Zone.FAR&&CunnySunRules.zone(40000)==Zone.FAR,"outer fifty blocks");
        require(CunnySunRules.zone(40000.01)==Zone.NONE&&CunnySunRules.zone(Double.NaN)==Zone.NONE,"beyond sphere and invalid distance");
        require(Zone.CORE.damage==100_000_000&&Zone.CORE.lava&&Zone.NEAR.damage==5&&!Zone.NEAR.lava&&Zone.FAR.damage==2,"native damage amounts and types");
        System.out.println("Cunny sun radial rules passed");
    }
    private static void require(boolean value,String why){if(!value)throw new AssertionError(why);}
}
