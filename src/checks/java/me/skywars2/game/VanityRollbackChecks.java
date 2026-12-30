package me.skywars2.game;

import java.util.List;
import me.skywars2.SkyWars2;
import me.skywars2.game.entities.bots.LbcWtf;
import me.skywars2.game.entities.mobs.hedgehogs.LbcHedgehogDimensions;
import me.skywars2.game.items.drops.LbcEternalWealth;
import me.skywars2.game.items.wands.LbcStonekivi;
import me.skywars2.game.items.wands.LbcVoidArcanum;
import me.skywars2.game.match.checkpoints.MatchCoreCheckpoint;
import me.skywars2.game.match.checkpoints.MatchPlayerCheckpoint;
import me.skywars2.game.match.checkpoints.VanityCheckpointSchedule;
import me.skywars2.game.skills.witch.LbcWitchClaims;
import me.skywars2.game.world.maps.MapManager;
import me.skywars2.game.world.nexus.LbcNexusCombat;
import me.skywars2.game.world.nexus.LbcNexusEcology;
import me.skywars2.game.world.nexus.LbcNexusTools;
import me.skywars2.game.world.terrain.LbcDropBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import me.skywars2.game.world.nexus.LbcNexusAcquisition;
import me.skywars2.game.world.nexus.LbcNexusPulsar;

/** Real coordinator capture/rewind across native ticks; no direct calls to component restore methods. */
public final class VanityRollbackChecks {
    private static Fixture running;
    private VanityRollbackChecks(){}
    private static void require(boolean value,String why){if(!value)throw new IllegalStateException("Vanity coordinator: "+why);}
    private static final class Fixture implements AutoCloseable {
        final GameController game;
        final ChefChecks.Fixture base;
        final MatchCoreCheckpoint originalCore;
        final List<MatchPlayerCheckpoint> originalPlayers;
        final ServerGamePacketListenerImpl alphaConnection,betaConnection;
        ElementalGrimoireChecks.Recording alphaWire,betaWire;
        Cow saved,future,morphed;
        net.minecraft.world.entity.Display.ItemDisplay morphVisual;
        net.minecraft.world.entity.animal.sheep.Sheep sheep;
        LbcVoidArcanum.Hole hole;
        LbcWtf.Chef chef;
        net.minecraft.world.entity.Marker wealthField;
        net.minecraft.world.entity.ExperienceOrb nexusOrb;
        LbcNexusTools.Actor nexusCell;
        net.minecraft.server.level.ServerLevel pulsarLevel;
        final BlockPos pulsarOrigin=new BlockPos(12,180,1);
        final java.util.Map<BlockPos,MapManager.BlockSnapshot> pulsarOriginal=new java.util.LinkedHashMap<>();
        final int[] pulsarFrontier=new int[5],pulsarVisited=new int[5];
        final BlockPos acquisitionCageCell=new BlockPos(8,190,8),acquisitionCenterCell=new BlockPos(4,190,8);
        java.util.UUID acquisitionCageId,acquisitionCenterId,acquisitionRewardId,acquisitionFrameId;
        ItemStack acquisitionReward;
        long acquisitionCenterLifetime;
        long pulsarAge;
        boolean pulsarStopped;
        java.util.concurrent.CompletableFuture<?> pulsarChunk;
        boolean pulsarSeeded;
        Vec3 holePoint;
        int constructionSteps,formRemaining,curseRemaining;
        ServerPlayer gamma,carpet;
        final String gammaName;
        int expectedGammaLives;
        ElementalGrimoireChecks.Recording gammaWire;
        BlockPos block;
        Vec3 spot;
        int phase=-1,ticks,round,offlineRecaptures,schedulePhase;
        long scheduledDeadline;
        VanityCheckpointSchedule.State savedSchedule;
        boolean closed;
        Fixture(GameController game){
            this.game=game;require(!game.vanity().hasSnapshot()&&!game.vanity().busy(),"exclusive save point");
            // A neighboring suite may own TestGamma for the entire batch. Keep its body and
            // connection untouched while this fixture deliberately logs its own holder out.
            gammaName=game.server().getPlayerList().getPlayer(GameChecks.offlineUuid("TestGamma"))==null?"TestGamma":"TestVanityGamma";
            require(game.server().getPlayerList().getPlayer(GameChecks.offlineUuid(gammaName))==null,"exclusive owned offline holder name");
            originalCore=new MatchCoreCheckpoint(game);
            originalPlayers=game.server().getPlayerList().getPlayers().stream().map(p->new MatchPlayerCheckpoint(game,p)).toList();
            base=new ChefChecks.Fixture(game);alphaConnection=base.owner.connection;betaConnection=base.other.connection;
        }
        ElementalGrimoireChecks.Recording wire(ServerPlayer player){
            var wire=new ElementalGrimoireChecks.Recording(player);
            GameChecks.prepareRecipient(game,wire,player);
            player.connection=new ServerGamePacketListenerImpl(game.server(),wire,player,new CommonListenerCookie(player.getGameProfile(),0,player.clientInformation(),false));
            player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());return wire;
        }
        void init(){
            base.init();alphaWire=wire(base.owner);betaWire=wire(base.other);
            require(game.items().voidArcanum().count()==0&&game.items().polymorph().count()==0,"exclusive long-lived source fixtures");
            try{
                var profile=new com.mojang.authlib.GameProfile(GameChecks.offlineUuid("TestVanityCarpet"),"TestVanityCarpet");
                var type=Class.forName("carpet.patches.EntityPlayerMPFake");
                carpet=(ServerPlayer)type.getMethod("respawnFake",net.minecraft.server.MinecraftServer.class,net.minecraft.server.level.ServerLevel.class,com.mojang.authlib.GameProfile.class,net.minecraft.server.level.ClientInformation.class)
                        .invoke(null,game.server(),base.owner.level(),profile,base.owner.clientInformation());
                var connection=(net.minecraft.network.Connection)Class.forName("carpet.patches.FakeClientConnection").getConstructor(net.minecraft.network.protocol.PacketFlow.class).newInstance(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
                GameChecks.prepareRecipient(game,connection,carpet);
                game.server().getPlayerList().placeNewPlayer(connection,carpet,new CommonListenerCookie(profile,0,carpet.clientInformation(),false));
                require(game.returnFromGameModeCommand(carpet,net.minecraft.world.level.GameType.SURVIVAL),"actual Carpet fixture enrolls");
                carpet.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);carpet.setNoGravity(true);base.move(carpet,base.at.add(-8,3,0));
                carpet.hasChangedDimension();carpet.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
                carpet.getInventory().setItem(6,new ItemStack(Items.AMETHYST_SHARD,7));
                carpet.setItemSlot(net.minecraft.world.entity.EquipmentSlot.FEET,game.lbc().rollTable(carpet.level(),carpet.position(),carpet,"lbc:neko_set_technomk2/boots").getFirst());
                carpet.setOnGround(false);carpet.setShiftKeyDown(true);game.items().mana().score(carpet,"reactivefuel").set(100);
                game.items().armorSets().techno().flight().tick(carpet);
                require(game.items().armorSets().techno().flight().flying(carpet),"actual source MK2 flight begins before capture");
            }catch(ReflectiveOperationException failure){throw new IllegalStateException(failure);}
            gamma=GameChecks.createBot(game,gammaName);
            expectedGammaLives=Math.max(1,game.lives(gamma.getUUID()));
            game.server().getCommands().performPrefixedCommand(game.server().createCommandSourceStack(),"gamemode survival "+gammaName);
            base.move(gamma,base.at.add(8,3,0));gammaWire=wire(gamma);gamma.setNoGravity(true);

            base.owner.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(LbcVoidArcanum.ITEM));
            game.items().mana().set(base.owner,100000);base.owner.entityTags().add("time_stopped");
            hole=game.items().voidArcanum().spawn(base.owner,base.at.add(0,8,0));require(hole!=null,"actual long-lived black-hole source");game.items().voidArcanum().updateVisual(hole,base.owner);
            morphed=base.cow(base.at.add(-5,2,4));
            morphVisual=new net.minecraft.world.entity.Display.ItemDisplay(net.minecraft.world.entity.EntityTypes.ITEM_DISPLAY,base.owner.level());
            morphVisual.setPos(morphed.position());morphVisual.setItemStack(new ItemStack(Items.STONE));
            require(base.owner.level().addFreshEntity(morphVisual)&&morphVisual.startRiding(morphed,true,true),"actual native attached visual before polymorph capture");
            sheep=game.items().polymorph().transform(morphed,game.items().indirectKills().coldCause(base.owner,false));
            require(sheep!=null,"actual temporary polymorph source");
            chef=base.spawn(base.owner,base.cow(base.at.add(4,2,5)));chef.entityTags().add("time_stopped");
            wealthField=new net.minecraft.world.entity.Marker(net.minecraft.world.entity.EntityTypes.MARKER,base.owner.level());
            wealthField.setPos(base.at.add(0,4,0));wealthField.entityTags().addAll(List.of(LbcEternalWealth.TAG,LbcEternalWealth.TAG+".kind.FIELD",LbcEternalWealth.TAG+".age.0",LbcEternalWealth.TAG+".owner."+base.owner.getUUID(),LbcEternalWealth.TAG+".order.1","magic"));
            game.items().markCurrentItemEpoch(wealthField);base.owner.level().addFreshEntity(wealthField);
            require(game.items().eternalWealth().fields()==1,"nonempty functional cursed-field source before full capture");
            var nexus=game.server().getLevel(LbcHedgehogDimensions.NEXUS);require(nexus!=null,"native Nexus checkpoint world");
            nexusOrb=new net.minecraft.world.entity.ExperienceOrb(nexus,new Vec3(1,180,1),Vec3.ZERO,7);nexusOrb.setNoGravity(true);nexusOrb.entityTags().add("time_stopped");
            require(nexus.addFreshEntity(nexusOrb),"actual paused Nexus XP source");game.items().nexusWires().loaded(nexusOrb);
            nexusCell=game.items().nexusTools().cube(nexus,new Vec3(3.5,180.5,1.5),game.items().indirectKills().wildCause(base.owner));
            require(nexusCell!=null,"actual functional Nexus field before full capture");nexusCell.body.entityTags().add("time_stopped");
            pulsarLevel=nexus;
            require(!game.items().timeStop().stopped(nexus)&&game.items().nexusCombat().pulsar().count()==0,"exclusive owned Nexus Pulsar and world stop fixture");
            pulsarChunk=game.maps().prepareChunk(nexus,new net.minecraft.world.level.ChunkPos(pulsarOrigin.getX()>>4,pulsarOrigin.getZ()>>4));
            int began=game.server().getTickCount();
            game.items().stonekivi().queuedWork(new LbcStonekivi.Work(){public boolean ready(){return pulsarSeeded&&game.server().getTickCount()>=began+constructionSteps
                    &&(constructionSteps!=1||game.items().nexusCombat().pulsar().visitedSize(0)>0);}public boolean step(){
                base.block(base.center.offset(-8+constructionSteps,0,-4),Blocks.DIAMOND_BLOCK);
                if(++constructionSteps==2){
                    game.items().timeStop().begin(nexus,200);pulsarStopped=true;
                    var center=game.items().nexusAcquisition().ecology().snapshot().stream().filter(a->a.id.equals(acquisitionCenterId)).findFirst().orElseThrow();
                    acquisitionCenterLifetime=center.lifetime;
                    var pulse=game.items().nexusCombat().pulsar();pulsarAge=pulse.age();
                    int remaining=0;for(int n=0;n<5;n++){pulsarFrontier[n]=pulse.frontierSize(n);pulsarVisited[n]=pulse.visitedSize(n);remaining+=pulsarFrontier[n];}
                    require(pulse.count()==1&&pulsarAge>=0&&pulsarVisited[0]>0&&remaining>0,"natural Pulsar work progresses before nonempty world-stop capture");
                }
                return constructionSteps==12;
            }});
            for(var p:List.of(base.owner,base.other)){p.setNoGravity(true);p.setDeltaMovement(Vec3.ZERO);}
            block=base.center.offset(0,0,4);base.block(block,Blocks.DIAMOND_BLOCK);
            spot=base.at.add(0,2,0);saved=base.cow(spot);saved.setHealth(16);
            base.owner.getInventory().setItem(2,new ItemStack(Items.DIAMOND,9));
            game.items().mana().set(base.owner,321);base.owner.entityTags().add("vanity_fixture");

            SkyWars2.LOGGER.info("[check] START vanity-rollback");
        }
        boolean seedPulsar(){
            if(pulsarChunk.isCompletedExceptionally()||pulsarChunk.isCancelled())throw new IllegalStateException("Pulsar coordinator async chunk preparation failed");
            if(!pulsarChunk.isDone()||pulsarLevel.getChunkSource().getChunkNow(pulsarOrigin.getX()>>4,pulsarOrigin.getZ()>>4)==null)return false;
            for(int n=0;n<2;n++){
                var pos=pulsarOrigin.offset(n,0,0);
                pulsarOriginal.put(pos,game.maps().snapshot(pulsarLevel,pos));
                require(pulsarLevel.getBlockState(pos).isAir(),"floating Pulsar component starts in unused air");
                for(var direction:net.minecraft.core.Direction.values()){
                    var neighbor=pos.relative(direction);
                    if(!neighbor.equals(pulsarOrigin)&&!neighbor.equals(pulsarOrigin.offset(1,0,0)))
                        require(pulsarLevel.getBlockState(neighbor).isAir(),"Pulsar coordinator component remains isolated");
                }
            }
            for(var pos:pulsarOriginal.keySet())LbcDropBlocks.setBlock(pulsarLevel,pos,Blocks.STONE.defaultBlockState(),true);
            var acquisition=game.items().nexusAcquisition();
            var cagePoint=Vec3.atBottomCenterOf(acquisitionCageCell);
            var centerPoint=Vec3.atCenterOf(acquisitionCenterCell);
            require(acquisition.cages().stream().noneMatch(c->c.level==pulsarLevel&&c.position.distanceToSqr(cagePoint)<25),"no foreign cage in acquisition fixture scope");
            require(acquisition.ecology().snapshot().stream().noneMatch(a->a.level==pulsarLevel&&(a.position.distanceToSqr(cagePoint)<4096||a.position.distanceToSqr(centerPoint)<4096)),"no foreign ecology actor in acquisition fixture scope");
            require(pulsarLevel.getEntitiesOfClass(net.minecraft.world.entity.Entity.class,new net.minecraft.world.phys.AABB(acquisitionCageCell).inflate(1)).isEmpty()
                    &&pulsarLevel.getEntitiesOfClass(net.minecraft.world.entity.Entity.class,new net.minecraft.world.phys.AABB(acquisitionCenterCell)).isEmpty(),"acquisition fixture native actor cells are unused");
            for(var pos:BlockPos.betweenClosed(acquisitionCageCell.offset(-1,-1,-1),acquisitionCageCell.offset(1,1,1)))
                pulsarOriginal.put(pos.immutable(),game.maps().snapshot(pulsarLevel,pos));
            pulsarOriginal.put(acquisitionCenterCell,game.maps().snapshot(pulsarLevel,acquisitionCenterCell));
            LbcDropBlocks.setBlock(pulsarLevel,acquisitionCenterCell,Blocks.STONE.defaultBlockState(),true);
            var cause=game.items().indirectKills().wildCause(base.owner);
            var center=acquisition.ecology().center(pulsarLevel,centerPoint,cause);
            require(center!=null&&center.body!=null&&!center.body.isRemoved(),"native acquisition CENTER created on idle stone");acquisitionCenterId=center.id;
            acquisition.createCage(pulsarLevel,cagePoint,4,cause);
            var cage=acquisition.cages().stream().filter(c->c.level==pulsarLevel&&c.position.equals(cagePoint)).findFirst().orElseThrow();
            acquisitionCageId=cage.id;acquisitionRewardId=cage.rewardId;acquisitionFrameId=cage.frameId;
            require(cage.body!=null&&cage.reward!=null&&cage.frame!=null&&!cage.reward.getItemStack().isEmpty(),"native white-pool acquisition cage and displays created");
            acquisitionReward=cage.reward.getItemStack().copy();
            game.items().nexusCombat().pulsar().start(pulsarLevel,pulsarOrigin,cause,LbcNexusCombat.PULSAR_DELAYS);
            pulsarSeeded=true;return true;
        }
        void ack(ServerPlayer player,ElementalGrimoireChecks.Recording wire){
            player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
            var positions=wire.packets.stream().filter(ClientboundPlayerPositionPacket.class::isInstance).map(ClientboundPlayerPositionPacket.class::cast).toList();
            if(!positions.isEmpty())player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(positions.getLast().id(),player.getX(),player.getY(),player.getZ(),player.getYRot(),player.getXRot()));
        }
        void discardAcquisition(){
            var acquisition=game.items().nexusAcquisition();
            for(var cage:acquisition.cages())if(cage.id.equals(acquisitionCageId)&&cage.body!=null){var body=cage.body;body.discard();acquisition.unloaded(body);}
            for(var actor:acquisition.ecology().snapshot())if(actor.id.equals(acquisitionCenterId)&&actor.body!=null){var body=actor.body;body.discard();acquisition.unloaded(body);}
        }
        void verifyAcquisition(){
            var acquisition=game.items().nexusAcquisition();
            var cage=acquisition.cages().stream().filter(c->c.id.equals(acquisitionCageId)).findFirst().orElseThrow();
            require(cage.level==pulsarLevel&&cage.color==4&&cage.body!=null&&!cage.body.isRemoved()&&cage.body.getUUID().equals(acquisitionCageId)
                    &&cage.frame!=null&&!cage.frame.isRemoved()&&cage.frame.getUUID().equals(acquisitionFrameId)
                    &&cage.reward!=null&&!cage.reward.isRemoved()&&cage.reward.getUUID().equals(acquisitionRewardId)
                    &&pulsarLevel.getEntity(acquisitionCageId)==cage.body&&pulsarLevel.getEntity(acquisitionFrameId)==cage.frame&&pulsarLevel.getEntity(acquisitionRewardId)==cage.reward,"native acquisition cage and both display UUIDs survive full coordinator");
            require(ItemStack.matches(cage.reward.getItemStack(),acquisitionReward),"exact complete pre-rolled acquisition reward survives full coordinator");
            var center=acquisition.ecology().snapshot().stream().filter(a->a.id.equals(acquisitionCenterId)).findFirst().orElseThrow();
            require(center.kind==LbcNexusEcology.Kind.CENTER&&center.level==pulsarLevel&&center.body!=null&&!center.body.isRemoved()
                    &&center.body.getUUID().equals(acquisitionCenterId)&&pulsarLevel.getEntity(acquisitionCenterId)==center.body&&center.lifetime==acquisitionCenterLifetime
                    &&center.cause!=null&&center.cause.player().equals(base.owner.getUUID())
                    &&game.items().timeStop().stopped(pulsarLevel),"paused native acquisition CENTER identity and lifetime survive full coordinator");
        }
        void mutate(){
            gamma.entityTags().remove("vanity_schedule_point");
            game.items().armorSets().techno().flight().forget(carpet);
            base.block(block,Blocks.DIRT);saved.discard();future=base.cow(spot.add(3,0,0));
            for(int n=0;n<12;n++)base.block(base.center.offset(-8+n,0,-4),Blocks.DIRT);
            game.items().voidArcanum().forget(base.owner);game.items().polymorph().stop();
            chef.discard();game.items().wtf().unloaded(chef);game.items().eternalWealth().stop();nexusOrb.discard();game.items().nexusWires().stop();game.items().nexusTools().stop();
            game.items().nexusCombat().stop();discardAcquisition();
            for(var pos:pulsarOriginal.keySet())LbcDropBlocks.setBlock(pulsarLevel,pos,Blocks.DIRT.defaultBlockState(),true);
            if(gamma!=null&&!gamma.isRemoved()){game.items().clearTurnCurse(gamma);game.items().resetRocket(gamma);}
            base.owner.getInventory().setItem(2,new ItemStack(Items.IRON_INGOT,55));
            game.items().mana().set(base.owner,900);base.owner.entityTags().remove("vanity_fixture");
            require(game.vanity().requestRestoreForCheck(),"actual coordinator rewind request");
        }
        boolean step(){
            require(++ticks<500,"bounded coordinator phases: "+game.vanity().status());
            if(!pulsarSeeded&&!seedPulsar())return false;
            ack(base.owner,alphaWire);ack(base.other,betaWire);
            var live=game.server().getPlayerList().getPlayer(GameChecks.offlineUuid(gammaName));
            if(live!=null){gamma=live;ack(gamma,gammaWire);}
            if(phase==-1){
                require(game.allowDamage(gamma)&&!game.isObserver(gamma)&&game.lives(gamma.getUUID())==expectedGammaLives&&expectedGammaLives>0,"native operator enrollment completed before authority admission");
                base.move(gamma,base.at.add(8,3,0));gamma.setNoGravity(true);gamma.getInventory().setItem(4,new ItemStack(Items.EMERALD,13));
                try{var clock=GameController.class.getDeclaredField("gameTicks");clock.setAccessible(true);clock.setInt(game,12000);}catch(ReflectiveOperationException failure){throw new IllegalStateException(failure);}
                for(int n=0;n<100;n++)game.items().addPlayerCounters(gamma);
                gamma.setItemSlot(net.minecraft.world.entity.EquipmentSlot.FEET,new ItemStack(LbcItems.ROCKET_BOOTS));
                game.items().rocketEquipment(gamma,gamma.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.FEET));
                require(game.items().rocketJumpPressed(gamma)&&game.items().rocketJumps(gamma)==2,"real rocket use creates a charged resident ability");
                gamma.setDeltaMovement(Vec3.ZERO);
                game.items().mana().score(gamma,"dmg_dealt").set(0);game.items().mana().score(gamma,"gens_type").set(5);
                gamma.getInventory().setSelectedSlot(0);gamma.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,game.lbc().rollTable(gamma.level(),gamma.position(),gamma,"lbc:witch_gens").getFirst().copyWithCount(2));
                gamma.setShiftKeyDown(false);game.items().magic().inventoryChanged(gamma);
                require(game.items().witchClaims().use(gamma,net.minecraft.world.InteractionHand.MAIN_HAND),"qualified source acquisition requests the actual save point");
                phase=0;return false;
            }
            if(phase==0){
                if(!game.vanity().hasSnapshot()||game.vanity().busy())return false;
                var clock=game.vanity().scheduleState();
                require(clock!=null,"successful source acquisition fixes the rolling checkpoint timeline");
                if(schedulePhase==0){
                    scheduledDeadline=clock.nextAt();
                    require(scheduledDeadline>=600&&scheduledDeadline<=12000,"first interval is 30..600 seconds");
                    gamma.entityTags().add("vanity_schedule_point");
                    game.vanity().restoreSchedule(new VanityCheckpointSchedule.State(clock.seed(),scheduledDeadline-1,clock.ordinal(),scheduledDeadline));
                    schedulePhase=1;return false;
                }
                if(clock.nextAt()<=scheduledDeadline)return false;
                savedSchedule=clock;
                require(gamma.entityTags().contains("sin_vanity")&&LbcWitchClaims.matches(gamma.getMainHandItem())&&gamma.getMainHandItem().getCount()==1,"exactly one source token consumed for the granted authority");
                require(gamma.getInventory().getItem(4).is(Items.EMERALD),"native point includes the prepared real-player inventory");
                require(constructionSteps==12,"accepted structure completes before capture instead of being abandoned");
                curseRemaining=game.items().curseTicks(gamma);require(curseRemaining>0,"live turn-curse source exists at capture");
                holePoint=hole.point;formRemaining=game.items().polymorph().remaining(morphed);
                mutate();phase=1;return false;
            }
            if(game.vanity().busy())return false;
            verifyAcquisition();
            if(phase==3){
                if(!gamma.getInventory().getItem(4).is(Items.EMERALD))return false;
                require(game.items().curseTicks(gamma)>=curseRemaining-3&&game.items().rocketJumps(gamma)==2,
                        "private curse and rocket state bind to the real reconnect body: curse="+game.items().curseTicks(gamma)+
                        ", saved="+curseRemaining+", jumps="+game.items().rocketJumps(gamma)+", alive="+gamma.isAlive()+
                        ", allowed="+game.canUseGameplayItems(gamma)+", boots="+gamma.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.FEET));
                require(gamma.getInventory().getItem(4).getCount()==13,"offline native player image applies on real login");
                discardAcquisition();
                require(gamma.hurtServer(gamma.level(),gamma.damageSources().genericKill(),10000),"actual holder death enters native death handling");phase=4;return false;
            }
            if(phase==4){require(game.canUseGameplayItems(gamma)&&game.allowDamage(gamma)&&gamma.isAlive()&&gamma.getInventory().getItem(4).is(Items.EMERALD),"death requests real native respawn plus world rewind: alive="+gamma.isAlive()+" observer="+game.isObserver(gamma)+" allowed="+game.allowDamage(gamma)+" lives="+game.lives(gamma.getUUID())+" awaiting="+game.awaitingRespawn(gamma.getUUID())+" emerald="+gamma.getInventory().getItem(4));return true;}
            require(game.items().armorSets().techno().flight().flying(carpet),"saved sustained MK2 flight survives future cancellation and resumes");
            require(carpet.connection.hasClientLoaded()&&!carpet.isChangingDimension()&&carpet.getInventory().getItem(6).is(Items.AMETHYST_SHARD),"socketless real Carpet player completes restoration without a client ACK");
            if(phase==2&&offlineRecaptures>0){
                if(!game.vanity().status().startsWith("IDLE"))return false;
                formRemaining=game.items().polymorph().remaining(morphed);
                if(offlineRecaptures<2){require(game.vanity().requestCapture(base.owner,false),"second replacement point with a genuinely absent player");offlineRecaptures++;return false;}
                require(game.items().rocketJumps(gamma)==2,"repeated offline captures retain the charged rocket ability");
                gamma=GameChecks.createBot(game,gammaName);
                require(game.items().rocketJumps(gamma)==2,"native login equipment does not erase retained rocket charges");
                gammaWire=wire(gamma);phase=3;return false;
            }
            require(!game.server().tickRateManager().isFrozen(),"native tick rate restored");
            var restoredClock=game.vanity().scheduleState();
            require(restoredClock.seed()==savedSchedule.seed()&&restoredClock.ordinal()==savedSchedule.ordinal()
                    &&restoredClock.nextAt()==savedSchedule.nextAt(),"rewinds retain the acquisition-fixed future schedule");
            if(phase!=2)require(gamma.entityTags().contains("vanity_schedule_point"),"death returns to the newer automatic point, not the acquisition point");
            require(base.owner.level().getBlockState(block).is(Blocks.DIAMOND_BLOCK),"saved terrain returns through actual coordinator");
            require(!saved.isRemoved()&&saved.getHealth()==16&&saved.position().distanceToSqr(spot)<.001,"same native actor returns with its saved HP and position");
            require(future.isRemoved(),"future native actor removed");
            require(!nexusOrb.isRemoved()&&game.items().nexusWires().checkpoint().waiting.contains(nexusOrb.getUUID()),"paused native Nexus XP and pending producer survive actual full coordinator");
            require(!nexusCell.body.isRemoved()&&game.items().nexusTools().snapshot().stream().anyMatch(a->a.body==nexusCell.body&&a.cause.player().equals(base.owner.getUUID())&&a.age==0),"paused Nexus concrete body and typed owner survive actual full coordinator");
            var pulse=game.items().nexusCombat().pulsar();
            require(pulsarStopped&&game.items().timeStop().stopped(pulsarLevel)&&pulse.count()==1&&pulse.age()==pulsarAge,"nonempty Pulsar and world TimeStop clock survive actual full coordinator");
            for(int n=0;n<5;n++)require(pulse.frontierSize(n)==pulsarFrontier[n]&&pulse.visitedSize(n)==pulsarVisited[n],"exact Pulsar frontier and visited progress restored for phase "+n);
            // Standalone mode rewinds actors and queues, but leaves Nexus terrain alone (ArenaBoundsChecks).
            require(pulsarLevel.getBlockState(acquisitionCenterCell).is(Blocks.DIRT),"CENTER keeps later Nexus terrain");
            for(int n=0;n<2;n++)require(pulsarLevel.getBlockState(pulsarOrigin.offset(n,0,0)).is(Blocks.DIRT),"Pulsar keeps later Nexus terrain");
            require(!wealthField.isRemoved()&&game.items().eternalWealth().fields()==1,"native cursed-field body and typed owner resume through actual full coordinator");
            var stack=base.owner.getInventory().getItem(2);
            require(stack.is(Items.DIAMOND)&&stack.getCount()==9,"native player inventory rewound");
            require(base.owner.entityTags().contains("vanity_fixture"),"native player tags rewound");
            require(hole.visual!=null&&game.items().blackHoleVisuals().count()>0,"black-hole display holder is republished after actual rewind");
            require(game.items().voidArcanum().snapshot().contains(hole)&&!hole.marker.isRemoved()&&hole.point.distanceToSqr(holePoint)<.001,"same functional black-hole owner and body return");
            require(game.items().polymorph().active(morphed)&&!sheep.isRemoved()&&game.items().polymorph().remaining(morphed)>=formRemaining-2,"temporary form resumes its saved duration");
            PolymorphWandChecks.absent(morphed);
            PolymorphWandChecks.absent(morphVisual);require(morphVisual.getVehicle()==morphed,"restored offworld visual retains its native riding graph");
            require(game.items().wtf().snapshot().contains(chef)&&!chef.isRemoved(),"same Chef returns with its private owner state");
            for(int n=0;n<12;n++)require(base.owner.level().getBlockState(base.center.offset(-8+n,0,-4)).is(Blocks.DIAMOND_BLOCK),"entire accepted structure belongs to the point");
            if(++round<2){mutate();return false;}
            if(phase==1){
                gamma.connection.onDisconnect(new net.minecraft.network.DisconnectionDetails(net.minecraft.network.chat.Component.literal("Vanity offline fixture")));
                mutate();phase=2;return false;
            }
            require(game.server().getPlayerList().getPlayer(GameChecks.offlineUuid(gammaName))==null,"offline player is never simulated by a fake body");
            require(game.vanity().requestCapture(base.owner,false),"replacement point retains offline player data and resident owners");offlineRecaptures=1;return false;
        }
        @Override public void close(){
            if(closed)return;closed=true;game.vanity().stop();boolean frozen=game.server().tickRateManager().isFrozen();
            game.server().tickRateManager().setFrozen(true);
            try{
                if(carpet!=null&&!carpet.isRemoved())carpet.connection.onDisconnect(new net.minecraft.network.DisconnectionDetails(net.minecraft.network.chat.Component.literal("Vanity Carpet fixture cleanup")));
                var live=game.server().getPlayerList().getPlayer(GameChecks.offlineUuid(gammaName));
                if(live!=null)live.connection.onDisconnect(new net.minecraft.network.DisconnectionDetails(net.minecraft.network.chat.Component.literal("Vanity fixture cleanup")));
                game.items().polymorph().stop();game.items().voidArcanum().forget(base.owner);game.items().eternalWealth().stop();game.items().nexusWires().stop();game.items().nexusTools().stop();if(nexusOrb!=null)nexusOrb.discard();
                game.items().nexusCombat().stop();discardAcquisition();
                if(pulsarLevel!=null){
                    if(pulsarStopped)game.items().timeStop().end(pulsarLevel);
                    for(var entry:pulsarOriginal.entrySet())game.maps().restoreSnapshot(pulsarLevel,entry.getKey(),entry.getValue());
                }
                base.owner.entityTags().remove("time_stopped");base.owner.entityTags().remove("vanity_fixture");base.owner.connection=alphaConnection;base.other.connection=betaConnection;
                if(morphVisual!=null&&!morphVisual.isRemoved())morphVisual.discard();
                base.close();originalCore.restoreFrozen();for(var player:originalPlayers)player.restoreFrozen();
            }finally{game.server().tickRateManager().setFrozen(frozen);}
        }
    }
    public static void run(GameController game){
        require(running==null,"exclusive fixture");running=new Fixture(game);
        try{running.init();}catch(Throwable failure){try{running.close();}catch(Throwable cleanup){failure.addSuppressed(cleanup);}running=null;throw failure;}
    }
    public static void tick(GameController game){
        if(running==null)return;
        try{if(!running.step())return;running.close();running=null;SkyWars2.LOGGER.info("[check] PASS vanity-rollback (production end-tick coordinator, completed construction, repeated black-hole/polymorph/Chef/terrain/actor/player replay, offline real login, native holder death and respawn, packet/load acknowledgements, qualified one-token source acquisition, actual Carpet player restoration, private curse/rocket/MK2 flight restoration, repeated offline point replacement and online-role reconciliation, paused nonempty native Nexus acquisition cage/reward/CENTER replay)");}
        catch(Throwable failure){try{running.close();}catch(Throwable cleanup){failure.addSuppressed(cleanup);}running=null;SkyWars2.LOGGER.error("[check] FAIL vanity-rollback",failure);}
    }
}
