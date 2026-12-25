package me.skywars2.game.skills.levelups;

/** Standalone numeric contract check; no game world or installed server is touched. */
public final class SantofactMathChecks {
    public static void main(String[] args) {
        near(SantofactMath.quality(0,0,0,1),0);
        near(SantofactMath.quality(0,0,2,.1),0);
        near(SantofactMath.quality(1,1,1,1),1);
        near(SantofactMath.quality(1,1,1,.1),1);
        near(SantofactMath.quality(2,2,0,1),1000);
        require(SantofactMath.quality(2,2,0,.4)<1000,"Utility must affect quality");
        near(SantofactMath.chance(0,0),.8);
        near(SantofactMath.chance(1000,1000),.8);
        require(SantofactMath.chance(1,2)>SantofactMath.chance(100,200),"x2 must depend on input quality");
        for (int i=0;i<=1000;i++) {
            double q=i, t=SantofactMath.requiredStrength(q,1);
            // Choose penalty zero, leaving both good coefficients in [0,2].
            near(SantofactMath.quality(t/2,t/2,0,1),q);
            require(SantofactMath.chance(q,q)<=.8,"No over-80% chance");
        }
        int low=0,high=0;
        for(int i=0;i<10000;i++) {
            double q=SantofactMath.drawQuality((i+.5)/10000);
            if(q<1)low++;if(q>=999)high++;
        }
        require(low>900 && high<5,"Inverse-quality distribution");
        rejects(()->SantofactMath.chance(Double.NaN,1));
        rejects(()->SantofactMath.quality(3,1,1,1));
        rejects(()->SantofactMath.requiredStrength(1000,.1));
        near(SantofactMath.target(0,2),1);
        near(SantofactMath.target(700,10),1000);
        System.out.println("Santofact numeric boundaries, inverse curve and upgrade odds PASS");
    }
    private static void near(double a,double b){require(Math.abs(a-b)<1e-8,"Expected "+b+", got "+a);}
    private static void require(boolean value,String message){if(!value)throw new AssertionError(message);}
    private static void rejects(Runnable action){try{action.run();}catch(IllegalArgumentException expected){return;}throw new AssertionError("Invalid value admitted");}
}
