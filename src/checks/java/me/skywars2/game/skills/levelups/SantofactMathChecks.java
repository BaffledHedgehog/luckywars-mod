package me.skywars2.game.skills.levelups;

/** Standalone numeric contract check; no game world or installed server is touched. */
public final class SantofactMathChecks {
    public static void main(String[] args) {
        near(SantofactMath.quality(0,0,0,1),0);
        near(SantofactMath.quality(0,0,2,.1),0);
        near(SantofactMath.quality(1,1,1,1),1);
        near(SantofactMath.quality(1,1,1,.1),1);
        near(SantofactMath.quality(2,2,0,1),1000);
        near(SantofactMath.quality(2,2,1,1,true),10);
        near(SantofactMath.quality(2,2,1,1),100);
        near(SantofactMath.quality(1.8,1.8,1,1),Math.pow(10,1.6));
        near(SantofactMath.quality(2,2,2,1),10);
        require(SantofactMath.quality(2,2,0,.4)<1000,"Utility must affect quality");
        near(SantofactMath.chance(0,0),.8);
        near(SantofactMath.chance(1000,1000),.8);
        near(SantofactMath.chance(1000,0),.9);
        near(SantofactMath.chance(501,500),.9);
        require(SantofactMath.chance(1,2)>SantofactMath.chance(100,200),"x2 must depend on input quality");
        for (int i=0;i<=1000;i++) {
            double q=i, t=SantofactMath.requiredStrength(q,1);
            // Choose penalty zero, leaving both good coefficients in [0,2].
            near(SantofactMath.quality(t/2,t/2,0,1),q);
            require(SantofactMath.chance(q,q)<=.8,"No over-80% chance");
        }
        int samples=1000000,low=0,high=0,bright=0;double sum=0,previous=-1;
        for(int i=0;i<samples;i++) {
            double q=SantofactMath.drawQuality((i+.5)/samples);
            require(q>previous&&q>1&&q<1000,"Strictly increasing drop distribution without endpoint masses");
            previous=q;sum+=q;if(q<2)low++;if(q>=100)high++;if(q>500)bright++;
        }
        require(Math.abs(sum/samples-11.073)<.001,"Santa case mean just above ten");
        double median=SantofactMath.drawQuality(.5);
        require(Math.abs(median-10.5)<.05&&Math.abs(sum/samples-median)<.65,"Median stays close to the mean");
        near(SantofactMath.drawQuality(0),1);
        require(low>52000&&low<54000&&high>900&&high<930&&bright>80&&bright<90,"Santa case low and high tails");
        rejects(()->SantofactMath.drawQuality(1));
        rejects(()->SantofactMath.drawQuality(-.01));
        rejects(()->SantofactMath.drawQuality(Double.NaN));
        require(SantofactMath.drawQuality(Math.nextDown(1.0))<=1000,"Upper RNG edge stays bounded");
        rejects(()->SantofactMath.chance(Double.NaN,1));
        rejects(()->SantofactMath.quality(3,1,1,1));
        rejects(()->SantofactMath.requiredStrength(1000,.1));
        near(SantofactMath.target(0,2),1);
        near(SantofactMath.target(700,10),1000);
        System.out.println("Santofact boundaries and upgrade odds PASS; mean="+sum/samples
                +", median="+SantofactMath.drawQuality(.5)+", below2="+low+", from100="+high);
    }
    private static void near(double a,double b){require(Math.abs(a-b)<1e-8,"Expected "+b+", got "+a);}
    private static void require(boolean value,String message){if(!value)throw new AssertionError(message);}
    private static void rejects(Runnable action){try{action.run();}catch(IllegalArgumentException expected){return;}throw new AssertionError("Invalid value admitted");}
}
