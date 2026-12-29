package me.skywars2.game;

import java.util.Objects;
import java.util.Set;
import me.skywars2.SkyWars2;
import me.skywars2.game.entities.mobs.summons.LbcChristmasDonkey;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.Donkey;
import net.minecraft.world.phys.Vec3;

/** Real native donkey, jump mixin, server vehicle flight and paused two-second clock. */
public final class ChristmasDonkeyChecks {
    private static Fixture running;
    private ChristmasDonkeyChecks(){}
    private static void require(boolean value,String message){if(!value)throw new IllegalStateException("Christmas donkey: "+message);}
    public static void run(GameController game){
        require(running==null,"exclusive fixture");
        running=new Fixture(game);
    }
    public static void tick(GameController game){
        if(running==null)return;var fixture=running;
        try{if(!fixture.begun){fixture.begin();fixture.begun=true;return;}if(!fixture.step())return;running=null;fixture.close();SkyWars2.LOGGER.info("[check] PASS christmas-donkey (registered canonical egg, ordinary kit grant with skills disabled, max horse attributes, saddle/chest, native charged-jump mixin, actual40 active ticks with Time Stop pause, expiry/coast/landing release)");}
        catch(Throwable error){running=null;try{fixture.close();}catch(Throwable cleanup){error.addSuppressed(cleanup);}SkyWars2.LOGGER.error("[check] FAIL christmas-donkey",error);}
    }
    private static final class Fixture implements AutoCloseable {
        final GameController game;final ServerPlayer owner;final RegenerationBeltChecks.Snapshot saved;
        final RegenerationBeltChecks.ScheduledClient client;
        final Vec3 at;final boolean savedSkills,savedKits;Donkey donkey;Vec3 start;int started,phase;boolean stopped,begun;
        Fixture(GameController game){
            this.game=game;owner=Objects.requireNonNull(game.server().getPlayerList().getPlayer(GameChecks.offlineUuid("TestAlpha")));
            require(game.playing()&&game.canUseGameplayItems(owner),"active ordinary player");
            require(!game.items().timeStop().stopped(owner.level()),"exclusive unstopped world");
            saved=new RegenerationBeltChecks.Snapshot(game,owner);savedSkills=game.config().lbcSkills;savedKits=game.config().vanillaKits;at=new Vec3(owner.getX(),owner.level().getMaxY()-8,owner.getZ());
            client=new RegenerationBeltChecks.ScheduledClient(game,owner);
        }
        int remaining(){return game.items().mana().score(donkey,"sprint_timer").get();}
        void begin(){
            var loot=game.lbc().rollTable(owner.level(),owner.position(),owner,"lbc:kit/christmas_donkey");
            require(loot.size()==1&&loot.getFirst().is(LbcChristmasDonkey.EGG)&&loot.getFirst().getCount()==1,"one registered kit egg");
            require(loot.getFirst().getHoverName().getContents() instanceof TranslatableContents eggTitle
                    &&eggTitle.getKey().equals("christmas_donkey"),"kit item retains the spawn egg name");
            require(Identifier.parse("lbc:christmas_donkey").equals(loot.getFirst().get(DataComponents.ITEM_MODEL)),"authored model");
            game.config().lbcSkills=false;game.config().vanillaKits=true;
            var profile=game.players().get(owner.getUUID());
            profile.lbcUnlocks.add("lbc:true_advancements/event/new_year/santa_contract");profile.lbcChallengeKit=0;
            profile.kit=me.skywars2.game.gui.loadouts.VanillaKitSelections.CHRISTMAS_DONKEY;profile.lbcSkill=0;
            owner.getInventory().clearContent();game.events().giveKit(owner);
            int eggs=0;for(int slot=0;slot<owner.getInventory().getContainerSize();slot++)
                if(owner.getInventory().getItem(slot).is(LbcChristmasDonkey.EGG))eggs+=owner.getInventory().getItem(slot).getCount();
            require(eggs==1,"ordinary kit grant gives one physical egg even with skills disabled");
            owner.stopRiding();owner.teleportTo(owner.level(),at.x,at.y,at.z,Set.of(),0,-20,true);
            client.acknowledge();
            require(game.items().christmasDonkey().spawn(owner,at.add(2,0,0)),"real native egg body publication");
            donkey=owner.level().getEntitiesOfClass(Donkey.class,owner.getBoundingBox().inflate(3),e->e.entityTags().contains(LbcChristmasDonkey.TAG)).stream().findFirst().orElseThrow();
            require(donkey.isCustomNameVisible()&&donkey.getCustomName()!=null
                    &&donkey.getCustomName().getContents() instanceof TranslatableContents mobTitle
                    &&mobTitle.getKey().equals("skywars2.kit.christmas_donkey.name")
                    &&"Рождественский осёл".equals(mobTitle.getFallback()),"visible mob name excludes the spawn egg prefix");
            require(donkey.getMaxHealth()==30&&donkey.getHealth()==30,"max health30");
            require(donkey.getAttributeBaseValue(Attributes.MOVEMENT_SPEED)==.3375&&donkey.getAttributeBaseValue(Attributes.JUMP_STRENGTH)==1,"max speed/jump");
            require(donkey.isTamed()&&donkey.hasChest()&&donkey.isSaddled()&&!donkey.getItemBySlot(EquipmentSlot.SADDLE).isEmpty(),"tamed saddled functional chest");
            require(donkey.getSlot(499)!=null&&!donkey.getSlot(499).get().isEmpty(),"native chest slot");
            donkey.setOnGround(true);require(owner.startRiding(donkey,true,false),"native rider");
            // Mounting resets native passenger rotation; aim after mounting, like the real rider's next look packet.
            owner.setYRot(0);owner.setXRot(-20);
            donkey.handleStartJump(90);
            require(remaining()==40&&owner.getVehicle()!=donkey&&owner.getRootVehicle()==donkey,"native jump hook establishes authoritative flight seat");
            require(donkey.getDeltaMovement().z>.8&&donkey.getDeltaMovement().y>.2,"gaze thrust");
            donkey.handleStartJump(90);require(remaining()==40,"same airborne jump cannot extend flight");
            start=donkey.position();started=game.server().getTickCount();
        }
        boolean step(){
            client.acknowledge();
            int elapsed=game.server().getTickCount()-started;
            require(elapsed<120,"bounded native flight fixture");
            if(phase==0&&elapsed>=5){require(remaining()==35,"five actual active ticks");game.items().timeStop().begin(owner.level(),200);stopped=true;phase=1;}
            if(phase==1){require(remaining()==35,"Time Stop freezes flight clock");if(elapsed>=11){game.items().timeStop().end(owner.level());stopped=false;phase=2;}}
            if(phase==2&&elapsed>=46){
                require(remaining()==0,"exactly40 active ticks after6 paused ticks");
                require(donkey.position().distanceToSqr(start)>16,"real native flight moves donkey and mounted rider: from="+start+" to="+donkey.position()+" nativeTicks="+donkey.tickCount);
                require(owner.getRootVehicle()==donkey,"expired boost keeps server authority while coasting");
                donkey.setOnGround(true);game.items().christmasDonkey().tick();
                require(owner.getVehicle()==donkey,"landing restores ordinary donkey riding");
                var field=new net.minecraft.world.entity.Marker(net.minecraft.world.entity.EntityTypes.MARKER,owner.level());
                field.setPos(donkey.position());field.entityTags().add("stopper_magic");game.items().magic().loaded(field);
                try{game.items().christmasDonkey().tick();require(!donkey.isAlive(),"anti-magic kills Christmas donkey");}
                finally{game.items().magic().unloaded(field);field.discard();}
                return true;
            }
            return false;
        }
        @Override public void close(){
            if(stopped){game.items().timeStop().end(owner.level());stopped=false;}
            owner.stopRiding();
            if(donkey!=null){for(var passenger:donkey.getPassengers())passenger.discard();donkey.discard();}
            game.config().lbcSkills=savedSkills;game.config().vanillaKits=savedKits;
            saved.restore(game);saved.restoreAttributes();saved.restoreUse();
            client.close();
        }
    }
}
