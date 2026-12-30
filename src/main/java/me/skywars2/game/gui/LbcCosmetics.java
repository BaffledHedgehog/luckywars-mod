package me.skywars2.game.gui;

import java.util.*;

import me.skywars2.game.GameController;
import me.skywars2.game.players.NewYearDrops;
import me.skywars2.game.combat.LbcDamage;
import me.skywars2.game.combat.LbcIndirectKills;
import me.skywars2.game.combat.LbcSpellSource;
import me.skywars2.game.combat.MatchDamageSources;
import me.skywars2.game.effects.LbcFrost;
import me.skywars2.game.effects.magic.LbcOverload;
import me.skywars2.game.entities.drones.LbcFpvDrone;
import me.skywars2.game.gui.hud.LbcNameplates;
import me.skywars2.game.gui.hud.TabPresentation;
import me.skywars2.game.items.tools.LbcMidas;
import me.skywars2.game.items.wands.LbcStonekivi;
import me.skywars2.game.match.checkpoints.MatchAuthorityCheckpoint;
import me.skywars2.game.match.checkpoints.MatchQueuedWorkCheckpoint;
import me.skywars2.game.match.checkpoints.MatchSpellCheckpoint;
import me.skywars2.game.modes.bedwars.LbcBedwarsRoleGuards;
import me.skywars2.game.players.PlayerStore;
import me.skywars2.game.players.PlayerStore.Profile;
import me.skywars2.game.world.maps.MapManager;
import me.skywars2.game.world.terrain.EffectTerrain;
import net.minecraft.ChatFormatting;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.*;

/** Source cosmetic runtime draft; no menu/economy engine. Shared native work owns every actor.
 * No code in this file reads entity NBT after explicit native actor construction. */
public final class LbcCosmetics {
    public enum Kind { SOUND,CAGE,SUFFIX,WIN,KILL }
    public interface Policy extends LbcMidas.Policy {
        boolean has(ServerPlayer player,String exactSourceKey);
        /** Narrow mode/phase/role guard. ENDING must be explicitly admitted for Q27 source default. */
        boolean death(ServerPlayer victim);
        boolean kill(ServerPlayer killer,LivingEntity actualVictim);
        boolean winner(ServerPlayer winner);
        boolean postgame(String epoch);
        boolean mobTarget(ServerPlayer author,LivingEntity target);
        boolean explosion(ServerPlayer author,ServerLevel level,Vec3 at);
        /** Only MapManager calls cage() and owns the original blocks and restore/removal set. */
        void cageWrite(ServerLevel level,BlockPos at,BlockState state);
    }
    private static final TagKey<Block> SOLID=TagKey.create(Registries.BLOCK,Identifier.parse("minecraft:solid"));
    private static final TagKey<Block> AIRS=TagKey.create(Registries.BLOCK,Identifier.parse("minecraft:airs"));
    private static final TagKey<Block> TANNER=TagKey.create(Registries.BLOCK,Identifier.parse("minecraft:tannerkivi"));
    private static final TagKey<net.minecraft.world.entity.EntityType<?>> MOBS=TagKey.create(Registries.ENTITY_TYPE,Identifier.parse("minecraft:mobs"));
    private static final String ACTOR="skywars2.cosmetic";
    private static final int NORTH_POLE=3;
    private static final String NORTH_POLE_ADVANCEMENT="lbc:true_advancements/event/new_year/father_frost_staff";
    private static final Identifier ICE_CRYSTAL_MODEL=Identifier.parse("lbc:ice_crystal_small");
    private static final EntityTypeTest<Entity,Mob> NORTH_POLE_MOBS=EntityTypeTest.forClass(Mob.class);
    private static final List<BlockState> WINTER_BLOCKS=List.of(Blocks.SNOW_BLOCK.defaultBlockState(),
            Blocks.POWDER_SNOW.defaultBlockState(),Blocks.ICE.defaultBlockState(),
            Blocks.BLUE_ICE.defaultBlockState(),Blocks.PACKED_ICE.defaultBlockState());
    private static final int ARENA_FIRST_CHUNK=(-MapManager.OUTER_ARENA_LIMIT)>>4;
    private static final int ARENA_CHUNK_WIDTH=(MapManager.OUTER_ARENA_LIMIT>>4)-ARENA_FIRST_CHUNK+1;
    private static final int ARENA_CHUNKS=ARENA_CHUNK_WIDTH*ARENA_CHUNK_WIDTH;
    private static final class WinterSweep {
        final int origin;
        final int[] chunks=new int[ARENA_CHUNKS];
        int scanned,count,index,strip,offset,passes;
        WinterSweep(int origin){this.origin=origin;}
        void nextPass(){scanned=count=index=strip=offset=0;passes++;}
        WinterSweep copy(){
            var copy=new WinterSweep(origin);
            System.arraycopy(chunks,0,copy.chunks,0,count);
            copy.scanned=scanned;copy.count=count;copy.index=index;
            copy.strip=strip;copy.offset=offset;copy.passes=passes;
            return copy;
        }
    }
    private static final int CRYSTAL_CELLS_PER_TICK=24;
    private record CrystalFill(BoundingBox bounds,long cursor){}
    private static final String[] SOUNDS={"entity.piglin.hurt","entity.zombie.hurt","entity.witch.celebrate","entity.bee.death","entity.horse.death","entity.chicken.death","entity.pig.death","entity.wolf.growl","entity.villager.death","entity.vindicator.death","entity.lightning_bolt.thunder","entity.ender_dragon.ambient","entity.ghast.hurt"};
    private static final String[] SUFFIX={"","★","۞","♛","♔","♠","♣","♥","♦","♪","☉","20㎝","☠","卍","✟","❤","🤩","\uE186","\uE187","\uE188","\uE189","\uE190","\uE191","\uE192","\uE193","\uE194","\uE195","\uE207","\uE208","\uE209"};
    private static final DyeColor[] RAINBOW={DyeColor.RED,DyeColor.YELLOW,DyeColor.GREEN,DyeColor.BLUE,DyeColor.PURPLE};
    private static final double[][] SWORD_ORIGINS={{-3,0},{-2,1},{-1,2},{-.25,2.5},{.25,2.5},{1,2},{2,1},{3,0}};
    private static final String HAMMER="{view_range:10f,teleport_duration:1,item:{id:'minecraft:carrot_on_a_stick',count:1,components:{'minecraft:item_model':'lbc:banhammer3d'}},transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[2f,2f,2f]}}";
    private static final String SWORD="{interpolation_duration:1,shadow_radius:0f,shadow_strength:0f,teleport_duration:1,item_display:'fixed',transformation:[0f,0f,2.5f,0f,1.7678f,-1.7678f,0f,0f,1.7678f,1.7678f,0f,0f,0f,0f,0f,3f],item:{id:'minecraft:golden_sword',count:1}}";
    private final GameController game;private final Policy policy;private final LbcMidas midas;private final LbcNameplates nameplates;
    private Set<Job> jobs=new LinkedHashSet<>();private Map<UUID,Entity> nativeActors=new LinkedHashMap<>();
    private boolean restoring;private int callbacks;
    private final NewYearCageScene giftCages;
    public LbcCosmetics(GameController game,Policy policy){this.game=game;this.policy=Objects.requireNonNull(policy);midas=new LbcMidas(game,policy);nameplates=new LbcNameplates(game);
        giftCages=new NewYearCageScene(game);game.maps().onCageRemoval(giftCages::clear);}
    public NewYearCageScene giftCages(){return giftCages;}
    public LbcNameplates nameplates(){return me.skywars2.game.match.rooms.RoomHost.nameplates(nameplates);}
    public boolean unlocked(ServerPlayer player,Kind kind,int id){
        if(id==0)return true;if(id<0)return false;
        if(kind==Kind.SOUND){
            var sound=NewYearDrops.deathSound(id);
            if(sound!=null)return NewYearDrops.count(game.players().get(player.getUUID()),sound.kind())>0;
        }
        String seasonal=switch(kind) {
            case SUFFIX -> NewYearDrops.suffixKind(id);
            case WIN -> NewYearDrops.winKind(id);
            default -> null;
        };
        if(seasonal!=null)return NewYearDrops.count(game.players().get(player.getUUID()),seasonal)>0;
        if(kind==Kind.CAGE&&id==me.skywars2.game.players.NewYearDrops.GIFT_CAGE_ID)
            return me.skywars2.game.players.NewYearDrops.count(game.players().get(player.getUUID()),me.skywars2.game.players.NewYearDrops.GIFT_CAGE)>0;
        if(kind==Kind.KILL&&id==me.skywars2.game.players.NewYearDrops.LEDALITY_ID)
            return me.skywars2.game.players.NewYearDrops.count(game.players().get(player.getUUID()),me.skywars2.game.players.NewYearDrops.LEDALITY)>0;
        String key=unlockKey(kind,id);return key!=null&&policy.has(player,key);
    }
    public static String unlockKey(Kind kind,int id){
        if(id<=0)return null;
        return switch(kind){
            case SOUND -> id<=13?"swrg.sound"+id:null;
            case CAGE -> id<=20?"swrg.bars"+id:null;
            case SUFFIX -> id<=26?"swrg:rewards/suffix_"+id:id<=29?"swrg:rewards/turnir/trophy"+(id-26):null;
            case WIN -> switch(id){
                case 1->"lbc:true_advancements/event/pumpkin_sword";
                case 2->"swrg:rewards/turnir/trophy1";
                case NORTH_POLE->NORTH_POLE_ADVANCEMENT;
                default->null;
            };
            case KILL -> id==1?"lbc:true_advancements/event/soulcorrupt_wand_upgraded":id==2?"lbc:true_advancements/event/soulhunter_mace":id==3?"swrg:rewards/turnir/killer":null;
        };
    }
    public int choice(ServerPlayer p,Kind kind){
        if(game.balanceLegacy()&&(kind==Kind.SUFFIX||kind==Kind.WIN||kind==Kind.KILL))return 0;
        var profile=game.players().get(p.getUUID());int id=switch(kind){case SOUND->profile.killSound;case CAGE->profile.cage;case SUFFIX->profile.suffix;case WIN->profile.winEffect;case KILL->profile.killEffect;};
        return unlocked(p,kind,id)?id:0;
    }
    private static final String DISCONNECT_OWNER="skywars2:death.disconnect_owner";
    private record PendingSound(int id,long seed){}
    // Keep only the accepted selection, never a profile or the replacement player's later choice.
    private final Map<ServerPlayer,PendingSound> returningSounds=new WeakHashMap<>();
    /** One call at every actual life-lost boundary, including BedWars respawn deaths. */
    public void deathSound(ServerPlayer victim){
        if(restoring||!policy.death(victim))return;int id=choice(victim,Kind.SOUND);if(id==0)return;
        long seed=victim.getRandom().nextLong();
        for(var listener:game.roster()){
            // A dimension change replaces the client's level and stops every playing sound.
            // Only defer this listener, and only if a real respawn will return them to the arena.
            if(listener==victim&&victim.isDeadOrDying()&&victim.level()!=game.maps().level()){
                returningSounds.put(victim,new PendingSound(id,seed));
            }else sendDeathSound(id,listener,listener==victim,seed,10_000_000f);
        }
    }
    public void respawned(ServerPlayer retired,ServerPlayer replacement){
        var pending=returningSounds.remove(retired);
        if(pending!=null&&!restoring&&retired.getUUID().equals(replacement.getUUID()))
            sendDeathSound(pending.id(),replacement,true,pending.seed(),10_000_000f);
    }
    void previewDeathSound(ServerPlayer player){
        if(restoring)return;
        int id=choice(player,Kind.SOUND);if(id==0)return;
        var random=java.util.concurrent.ThreadLocalRandom.current();
        var sound=NewYearDrops.deathSound(id);
        boolean alternate=sound!=null&&sound.kind().equals(NewYearDrops.DEATH_DISCONNECT)&&random.nextBoolean();
        sendDeathSound(id,player,alternate,random.nextLong(),1);
    }
    private static void sendDeathSound(int id,ServerPlayer listener,boolean owner,long seed,float volume){
        var seasonal=NewYearDrops.deathSound(id);
        String event=seasonal==null?"minecraft:"+SOUNDS[id-1]:seasonal.event();
        // The client uses the resolved audio sample's attenuation_distance, ignoring SoundEvent's
        // fixedRange. Private aliases keep a teleport audible without changing world sound volumes.
        if(owner)event=seasonal!=null&&seasonal.kind().equals(NewYearDrops.DEATH_DISCONNECT)
                ?DISCONNECT_OWNER:"skywars2:death.owner_"+id;
        var sound=Holder.direct(SoundEvent.createVariableRangeEvent(Identifier.parse(event)));
        float pitch=id==1?.8f:id==3?.9f:1;
        var at=LbcFpvDrone.viewpoint(listener);
        listener.connection.send(new ClientboundSoundPacket(sound,SoundSource.MASTER,at.x,at.y,at.z,volume,pitch,seed));
    }
    static final int IGOR_MARKER=0xFEBA01;
    public static final net.minecraft.network.chat.FontDescription.Resource IGOR_FONT =
            new net.minecraft.network.chat.FontDescription.Resource(Identifier.parse("skywars2:suffix_30"));
    private static final Map<Integer,net.minecraft.network.chat.FontDescription.Resource> SUFFIX_FONTS = Map.of(
            NewYearDrops.IGOR_ID, IGOR_FONT,
            NewYearDrops.FISH_ID, new net.minecraft.network.chat.FontDescription.Resource(Identifier.parse("skywars2:suffix_31")),
            NewYearDrops.SOB_ID, new net.minecraft.network.chat.FontDescription.Resource(Identifier.parse("skywars2:suffix_32")),
            NewYearDrops.CORRECTION_ID, new net.minecraft.network.chat.FontDescription.Resource(Identifier.parse("skywars2:suffix_33")));
    public static Component suffix(int id){
        var font=SUFFIX_FONTS.get(id);
        if(font!=null)
            return Component.literal(" ").withStyle(s->s.withBold(false).withItalic(false))
                    .append(Component.literal("\uE000").withStyle(s->s.withFont(font)
                            .withColor(id==NewYearDrops.IGOR_ID?IGOR_MARKER:0xffffff).withBold(false).withItalic(false).withoutShadow()));
        if(id<=0||id>=SUFFIX.length)return Component.empty();var result=Component.literal(" "+SUFFIX[id]).withStyle(s->s.withBold(false));
        return id>=17?result.withStyle(s->s.withColor(0x4E5C24)):result;
    }
    /** Q26: each server-rendered name uses its own canonical selection. Gameplay teams stay shared. */
    public Component displayName(ServerPlayer player,Component original){
        if(game.balanceLegacy()) {
            return player.getName().copy().setStyle(original.getStyle());
        }
        int id=choice(player,Kind.SUFFIX);
        var framed=me.skywars2.game.gui.hud.NameFrames.decorate(original,player.getScoreboardName(),
                me.skywars2.game.gui.hud.NameFrames.selected(game.players().get(player.getUUID())));
        return id==0?framed:framed.copy().append(suffix(id));
    }
    /** A queued PlayerInfo packet must not keep live mutable team text. */
    public Component tabName(ServerPlayer player,Component original){
        if(game.isObserver(player))return Component.literal(player.getScoreboardName())
                .withStyle(style->style.withColor(net.minecraft.ChatFormatting.GRAY).withItalic(true).withoutShadow());
        int frame=game.balanceLegacy()?0:me.skywars2.game.gui.hud.NameFrames.selected(game.players().get(player.getUUID()));
        return LbcNameplates.tabName(original==null?player.getDisplayName():displayName(player,original),
                player.getScoreboardName(),frame);
    }
    /** Native TAB entries cache their component, so publish after selection, join and rewind. */
    public void refreshSuffixes(Collection<ServerPlayer> players){
        if(players.isEmpty())return;
        nameplates().refresh(players);
        TabPresentation.refreshNames(game.server(),players);
    }
    /** Remove only the old source cosmetic projection; preserve unrelated team formatting. */
    public void startSuffixes(Collection<ServerPlayer> participants,long seed){
        var teams=new HashSet<net.minecraft.world.scores.PlayerTeam>();
        for(var player:participants){var team=player.getTeam();if(team!=null&&teams.add(team)){
            for(int id=1;id<SUFFIX.length;id++)if(team.getPlayerSuffix().equals(suffix(id))){team.setPlayerSuffix(Component.empty());break;}
        }}
        refreshSuffixes(participants);
    }
    /** Caller has built canonical glass; zero/bedwars3/4 do nothing. Every write is tracked by MapManager. */
    public void cage(ServerPlayer player,ServerLevel level,BlockPos feet,int mode){
        giftCages.remove(player.getUUID());
        int id=choice(player,Kind.CAGE);if(id==0||mode==3||mode==4)return;
        boolean gift=id==me.skywars2.game.players.NewYearDrops.GIFT_CAGE_ID;
        for(int y=-2;y<=4;y++)for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
            var at=feet.offset(x,y,z);BlockState wanted=null;
            if(id==19&&Math.abs(x)==1&&Math.abs(z)==1&&y<=3)wanted=Blocks.IRON_CHAIN.defaultBlockState();
            else if(level.getBlockState(at).is(Blocks.GLASS)){
                if(id<=16)wanted=Blocks.STAINED_GLASS.pick(DyeColor.values()[id-1]).defaultBlockState();
                else if(id==17||id==19||gift)wanted=Blocks.BARRIER.defaultBlockState();
                else if(id==18)wanted=Blocks.ICE.defaultBlockState();
                else if(y<=2)wanted=Blocks.STAINED_GLASS.pick(RAINBOW[y+2]).defaultBlockState();
            }
            if(wanted!=null)policy.cageWrite(level,at,wanted);
        }
        if(gift) {
            for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)policy.cageWrite(level,feet.offset(x,-1,z),Blocks.SNOW_BLOCK.defaultBlockState());
            giftCages.show(player,level,feet);
        }
    }
    public record DropBody(UUID identity,boolean experience,int sourceAgeBucket,Vec3 position){
        public DropBody { if(sourceAgeBucket<0||sourceAgeBucket>1)throw new IllegalArgumentException("Original native death body age must be 0 or 1"); }
    }
    /** Native die admission precedes AFTER_DEATH cleanup/awaitingRespawn; no scope survives a checkpoint. */
    public record AcceptedKill(ServerPlayer killer,LivingEntity victim,ServerLevel level,Vec3 killerAt,Vec3 victimAt,
                        int selected,LbcIndirectKills.Owner cause,String epoch,net.minecraft.world.phys.AABB victimBounds){}
    public AcceptedKill acceptKill(ServerPlayer killer,LivingEntity victim){
        if(restoring||!policy.kill(killer,victim))return null;int id=choice(killer,Kind.KILL);if(id==0)return null;
        return new AcceptedKill(killer,victim,(ServerLevel)victim.level(),killer.position(),victim.position(),id,
                game.items().indirectKills().wildCause(killer),game.items().epoch(),victim.getBoundingBox());
    }
    /** Call once after the actual native death scope closes. Pass only original successful publications.
     * Copies from Looting/Hakurei and unrelated same-tick deaths never enter this list. */
    public void killed(ServerPlayer killer,LivingEntity victim,List<DropBody> originalBodies){
        killed(acceptKill(killer,victim),originalBodies);
    }
    public void killed(AcceptedKill accepted,List<DropBody> originalBodies){
        if(accepted==null||restoring||!policy.active(accepted.epoch))return;
        var killer=accepted.killer;var victim=accepted.victim;int id=accepted.selected;
        var level=accepted.level;var at=accepted.victimAt;var cause=accepted.cause;
        if(victim instanceof ServerPlayer){
            if(id==NewYearDrops.LEDALITY_ID){
                announce(Component.translatable("skywars2.new_year.ledality.message",
                        killer.getScoreboardName(),victim.getScoreboardName()).withStyle(ChatFormatting.AQUA,ChatFormatting.BOLD));
                particles(level,ParticleTypes.SNOWFLAKE,at.add(0,.6,0),100,.5,.5,.5,.2,false);
                particles(level,new ItemParticleOption(ParticleTypes.ITEM,Items.ICE),at.add(0,.6,0),100,.4,.6,.4,.35,false);
                sound(level,at,"minecraft:block.glass.break",1,1,0,0);
                game.items().iceWand().cosmeticBurst(killer,accepted.victimBounds);return;
            }
            if(id==2){announce(victim,"wagnerkilled",true);sound(level,at,"minecraft:block.bell.use",3,1,0,0);enqueue(new Job(killer,level,at.add(0,11,0),cause,Effect.HAMMER));}
            else if(id==3){particles(level,new ItemParticleOption(ParticleTypes.ITEM,Items.REDSTONE_BLOCK),at.add(0,1,0),1000,.3,.6,.3,.8,false);announce(victim,"bloodshedkilled",false);}
        }
        if(id==1||id==3){
            var job=new Job(killer,level,accepted.killerAt,cause,Effect.DROPS);job.selected=id;job.drops=List.copyOf(originalBodies);job.due=game.server().getTickCount();enqueue(job);
            if(id==3){int random=job.random(9);sound(level,accepted.killerAt,"minecraft:lbcsounds.meat"+(random%3+1),1,new float[]{1,1.5f,.8f}[random/3],20,.4f);}
        }
    }
    private void announce(LivingEntity victim,String key,boolean hammer){
        var translated=Component.translatable(key).withStyle(s->s.withColor(hammer?0xAA0000:0xFF5555).withBold(hammer));
        announce(Component.empty().append(victim.getDisplayName()).append(translated));
    }
    private void announce(Component text){
        for(var viewer:game.roster())viewer.sendSystemMessage(text);
    }
    /** Return true to suppress MatchEvents' old fallback fireworks for a selected source celebration. */
    public boolean winner(ServerPlayer winner,int sourceTicker){
        if(restoring||!policy.winner(winner))return false;int id=choice(winner,Kind.WIN);if(id==0)return false;
        var cause=game.items().indirectKills().wildCause(winner);var level=(ServerLevel)winner.level();
        if(id==NewYearDrops.GINGERBREAD_ID){game.gingerbread().start(winner);return game.gingerbread().active();}
        if(id==NewYearDrops.SPIRAL_ID||id==NewYearDrops.GOLEM_ID)return game.startSeasonalVictory(winner,id);
        if(id==NORTH_POLE){
            if(level!=game.maps().level()||!policy.postgame(game.items().epoch()))return false;
            if(jobs.stream().anyMatch(job->job.effect==Effect.NORTH_POLE&&job.active()))return true;
            var job=new Job(winner,level,winner.position(),cause,Effect.NORTH_POLE);
            int x=(winner.blockPosition().getX()>>4)-ARENA_FIRST_CHUNK;
            int z=(winner.blockPosition().getZ()>>4)-ARENA_FIRST_CHUNK;
            job.cursor=Math.floorMod(x+z*ARENA_CHUNK_WIDTH,ARENA_CHUNKS);
            job.winter=new WinterSweep(job.cursor);
            enqueue(job);
            sound(level,winner.position(),"minecraft:lbcsounds.snow_wand",2,.8f,0,0);
        }
        else if(id==1){for(int n=0;n<5;n++){var job=new Job(winner,level,winner.position(),cause,Effect.PUMPKIN);job.spreadCenter=Vec3.ZERO;job.spreadRange=190;job.spreading=true;enqueue(job);}sound(level,winner.position(),"minecraft:lbcsounds.halloween",.7f,0,0,.7f);}
        else {var job=new Job(winner,level,winner.position(),cause,Effect.WINNER);job.age=Math.floorMod(sourceTicker,60);enqueue(job);}return true;
    }
    private enum Effect { DROPS,SOUL,BLOOD,HAMMER,PUMPKIN,WINNER,SWORD,FILL,NORTH_POLE }
    private void enqueue(Job job){jobs.add(job);game.items().stonekivi().queuedWork(job);}
    private final class Job implements LbcStonekivi.Work {
        ServerPlayer author;final ServerLevel level;final LbcIndirectKills.Owner cause;final String epoch;final Effect effect;
        Vec3 at,direction=Vec3.ZERO,spreadCenter=Vec3.ZERO;Entity display;List<DropBody> drops=List.of();
        List<BlockPos> cells=List.of();BlockState fill;TagKey<Block> replace;Job dependency;
        Set<BlockPos> crystals=Set.of();CrystalFill crystalFill;WinterSweep winter;
        int due,age,selected,cursor,stage,spreadRange,spreadAttempts,spreadY=Integer.MIN_VALUE;long rng;
        boolean closed,spreading,impact,postgame,air1,air2;Vec3 candidate;
        Job(ServerPlayer author,ServerLevel level,Vec3 at,LbcIndirectKills.Owner cause,Effect effect){
            this(author,level,at,cause,effect,author.getRandom().nextLong());
        }
        Job(ServerPlayer author,ServerLevel level,Vec3 at,LbcIndirectKills.Owner cause,Effect effect,long seed){
            this.author=author;this.level=level;this.at=at;this.cause=cause;this.effect=effect;epoch=game.items().epoch();
            due=game.server().getTickCount();rng=seed;postgame=effect==Effect.PUMPKIN||effect==Effect.WINNER||effect==Effect.SWORD||effect==Effect.NORTH_POLE;
            if(effect==Effect.NORTH_POLE)crystals=new HashSet<>();
            if(effect==Effect.SOUL||effect==Effect.BLOOD||effect==Effect.HAMMER||effect==Effect.SWORD)age=1;
        }
        long next(){rng+=0x9E3779B97F4A7C15L;long z=rng;z=(z^(z>>>30))*0xBF58476D1CE4E5B9L;z=(z^(z>>>27))*0x94D049BB133111EBL;return z^(z>>>31);}
        int random(int bound){return (int)Long.remainderUnsigned(next(),bound);}
        double unit(){return (next()>>>11)*0x1.0p-53;}
        boolean active(){return !closed&&policy.active(epoch)&&(!postgame||policy.postgame(epoch));}
        /** Wire to a new default-false capability on the EXISTING shared Work interface. */
        public boolean postgame(){return postgame;}
        public boolean ready(){return !restoring&&(closed||!active()||!game.items().timeStop().stopped(level)&&game.server().getTickCount()>=due&&(dependency==null||dependency.closed));}
        public boolean snapshotIdle(){return true;}
        boolean loaded(Vec3 pos){return loaded(BlockPos.containing(pos));}
        boolean loaded(BlockPos pos){if(level.hasChunkAt(pos))return true;game.maps().prepareChunk(level,new ChunkPos(pos.getX()>>4,pos.getZ()>>4));return false;}
        public boolean step(){
            if(restoring)return false;callbacks++;game.items().stonekivi().beginNativeWork();
            try{
                if(!active()){cancel();return true;}if(!ready())return false;
                if(effect!=Effect.NORTH_POLE&&!loaded(at))return false;
                if(display!=null&&display.isRemoved()){
                    if(display.getRemovalReason()==Entity.RemovalReason.UNLOADED_TO_CHUNK)return false;cancel();return true;
                }
                if(display!=null&&game.items().timeStop().frozen(display))return false;
                boolean finished=switch(effect){
                    case DROPS->dropActors();case SOUL->soul();case BLOOD->blood();case HAMMER->hammer();
                    case PUMPKIN->pumpkin();case WINNER->goldWinner();case SWORD->sword();case FILL->fill();
                    case NORTH_POLE->northPole();
                };
                if(finished){cancel();return true;}return false;
            }finally{game.items().stonekivi().endNativeWork();callbacks--;}
        }
        void nextTick(){age++;due=game.server().getTickCount()+1;}
        boolean dropActors(){
            // Four SOURCE buckets: actual original item/XP published in the two relevant native ticks.
            var selectedBodies=new LinkedHashMap<Integer,DropBody>();var seen=new HashSet<UUID>();
            for(var body:drops){if(body.position.distanceToSqr(at)>625||!seen.add(body.identity))continue;
                int bucket=(body.experience?2:0)+body.sourceAgeBucket;var previous=selectedBodies.get(bucket);
                if(previous==null||body.position.distanceToSqr(at)<previous.position.distanceToSqr(at))selectedBodies.put(bucket,body);
            }
            for(var body:selectedBodies.values()){
                var child=new Job(author,level,body.position,cause,selected==1?Effect.SOUL:Effect.BLOOD);child.postgame=postgame;enqueue(child);
                if(selected==3)particles(level,block(Blocks.REDSTONE_BLOCK),body.position.add(0,.3,0),200,.3,.1,.3,.3,false);
            }return true;
        }
        boolean soul(){
            particles(level,ParticleTypes.SOUL_FIRE_FLAME,at,4,.2,.2,.2,0,false);
            var closest=level.getNearestPlayer(at.x,at.y,at.z,Double.MAX_VALUE,p->!p.isSpectator());
            if(closest!=null){
                double step=.4;
                var target=closest.position().lerp(closest.getEyePosition(),.5);
                var to=target.subtract(at);
                // A fixed step can orbit a small hitbox; arrival uses the same point as steering.
                if(to.lengthSqr()<=step*step)return true;
                at=at.add(to.normalize().scale(step));
                if(at.distanceToSqr(target)<=step*step)return true;
            }
            nextTick();return false;
        }
        boolean blood(){
            particles(level,new ItemParticleOption(ParticleTypes.ITEM,Blocks.STAINED_GLASS_PANE.pick(DyeColor.RED).asItem()),at.add(0,.1,0),0,0,1,0,.5,true);
            particles(level,block(Blocks.REDSTONE_WIRE),at.add(0,.3,0),5,.3,.1,.3,.3,false);
            if(age>=80)return true;nextTick();return false;
        }
        boolean hammer(){
            if(display==null){display=display(level,at,HAMMER,cause);if(display==null)return false;}
            if(age<6){at=at.add(0,-2,0);display.setPos(at);}
            else{
                if(!impact){impact=true;particles(level,block(Blocks.REDSTONE_BLOCK),at.add(0,1.2,0),5,.5,.8,.5,0,false);particles(level,block(Blocks.REDSTONE_BLOCK),at.add(0,.1,0),1000,1,.1,1,0,false);sound(level,at,"minecraft:entity.generic.explode",3,0,0,0);}
                if(random(100)==0)return true;
            }nextTick();return false;
        }
        boolean spread(){
            // Exact mapped 26.3 SpreadPlayersCommand.Position getSpawnY/isSafe, resumed by column.
            // Source spreadDistance=0: independent square candidates require no pairwise relaxation.
            if(candidate==null)candidate=spreadCenter.add((unit()*2-1)*spreadRange,0,(unit()*2-1)*spreadRange);
            if(!loaded(candidate))return false;int x=BlockPos.containing(candidate).getX(),z=BlockPos.containing(candidate).getZ();
            int maxHeight=level.getMaxY()+1;
            if(spreadY==Integer.MIN_VALUE){spreadY=maxHeight+1;air2=level.getBlockState(new BlockPos(x,spreadY,z)).isAir();spreadY--;air1=level.getBlockState(new BlockPos(x,spreadY,z)).isAir();}
            int reads=0;while(spreadY>level.getMinY()&&reads++<64){
                spreadY--;var state=level.getBlockState(new BlockPos(x,spreadY,z));boolean air=state.isAir();
                if(!air&&air1&&air2){
                    if(spreadY<maxHeight&&!state.liquid()&&state.is(BlockTags.ENTITIES_CAN_TELEPORT_TO)){
                        at=new Vec3(x+.5,spreadY+1,z+.5);candidate=null;spreadY=Integer.MIN_VALUE;spreadAttempts=0;spreading=false;return true;
                    }
                    return rejectCandidate();
                }air2=air1;air1=air;
            }
            return spreadY<=level.getMinY()?rejectCandidate():false;
        }
        boolean rejectCandidate(){
            candidate=null;spreadY=Integer.MIN_VALUE;
            // Original failed spreadplayers leaves the marker at its current position.
            if(++spreadAttempts>=10000){spreadAttempts=0;spreading=false;return true;}return false;
        }
        boolean pumpkin(){
            if(spreading&&!spread())return false;
            if(stage==0){selected=random(10);stage=1;}
            if(stage==1){
                if(selected<3){var direction=new Vec3(0,100,0).subtract(at).normalize();if(!falling(level,at.add(direction),Blocks.PUMPKIN,cause))return false;}
                dependency=fillJob(this,at,5,Blocks.PUMPKIN.defaultBlockState(),TANNER,false);stage=2;return false;
            }
            blast(author,level,at,4,cause);spreadCenter=at;spreadRange=25;spreading=true;stage=0;dependency=null;nextTick();return false;
        }
        boolean goldWinner(){
            if(author.isRemoved()||author.level()!=level)return true;at=author.position();
            int phase=age%60;if(phase>=30)phase=60-phase;
            var ingotAt=at.add(0,5,0).add(local(author.getYRot()+phase*6,0,0,0,phase*.1));
            if(!loaded(ingotAt))return false;var ingot=new ItemEntity(level,ingotAt.x,ingotAt.y,ingotAt.z,new ItemStack(Items.GOLD_INGOT));
            // /summon item uses the zero-Motion entity constructor, unlike native dropped-stack scatter.
            ingot.setDeltaMovement(Vec3.ZERO);
            if(!publish(ingot,cause))return false;
            var offset=SWORD_ORIGINS[random(8)];var origin=author.getEyePosition().add(local(author.getYRot(),author.getXRot(),offset[0],offset[1],0));
            var child=new Job(author,level,origin,cause,Effect.SWORD);child.direction=author.getLookAngle();enqueue(child);nextTick();return false;
        }
        boolean sword(){
            if(display==null){display=display(level,at,SWORD,cause);if(display==null)return false;display.setYRot(author.getYRot());display.setXRot(author.getXRot());
                particles(level,block(Blocks.GOLD_BLOCK),at,15,.4,.4,.4,0,false);sound(level,at,"minecraft:block.iron.break",.3f,1.2f,0,0);}
            if(stage==0){
                for(int n=0;n<4;n++){
                    var point=at.add(direction.scale(n));if(!loaded(point))return false;
                    particles(level,block(Blocks.GOLD_BLOCK),point,1,0,0,0,0,true);
                    boolean hit=!level.getBlockState(BlockPos.containing(point)).is(AIRS);
                    if(!hit)hit=!level.getEntitiesOfClass(LivingEntity.class,new AABB(point,point.add(1,1,1)),e->e.getType().builtInRegistryHolder().is(MOBS)&&!e.isSpectator()&&policy.mobTarget(author,e)).isEmpty();
                    if(hit){at=point;stage=1;selected=random(5);display.setPos(at);break;}
                }
                if(stage==0){at=at.add(direction.scale(3));display.setPos(at);if(age>=30)return true;nextTick();return false;}
            }
            return terminal();
        }
        boolean terminal(){
            switch(selected){
                case 0,3->{fillJob(this,at,3,selected==0?Blocks.GOLD_BLOCK.defaultBlockState():Blocks.RAW_GOLD_BLOCK.defaultBlockState(),SOLID,true);LbcOverload.sound(level,at,"minecraft:block.iron.place",SoundSource.BLOCKS,1,1,0,0);}
                case 1->{var pos=BlockPos.containing(at);if(policy.admittedCell(author,level,pos))policy.write(author,level,pos,Blocks.RAW_GOLD_BLOCK.defaultBlockState(),cause);midas.launch(author,level,pos,cause);}
                case 2->{while(cursor<18){double angle=Math.toRadians(display.getYRot()+cursor*10);var offset=new Vec3(-Math.sin(angle)*.5,1,Math.cos(angle)*.5);
                    if(!loaded(at.add(offset))||!falling(level,at.add(offset),Blocks.GOLD_BLOCK,cause))return false;cursor++;}blast(author,level,at,3,cause);}
                case 4->{fillJob(this,at,1,Blocks.GOLD_BLOCK.defaultBlockState(),null,false);LbcOverload.sound(level,at,"minecraft:block.iron.place",SoundSource.BLOCKS,1,1,0,0);}
            }return true;
        }
        boolean fill(){
            int visits=0;long deadline=Math.min(EffectTerrain.deadlineNanos(),System.nanoTime()+350_000);
            while(cursor<cells.size()&&visits++<128&&System.nanoTime()<deadline){
                var pos=cells.get(cursor);if(!loaded(pos))return false;
                var current=level.getBlockState(pos);if((replace==null||current.is(replace))&&policy.admittedCell(author,level,pos))policy.write(author,level,pos,fill,cause);cursor++;
            }return cursor==cells.size();
        }
        boolean northPole(){
            if(level!=game.maps().level())return true;
            // The match removes the lobby overlay before play and stops these jobs before placing it again.
            // A local packet per viewer keeps the storm immediate even on a warm map.
            for(var viewer:level.players()){
                var eyes=LbcFpvDrone.viewpoint(viewer).add(0,4,0);
                level.sendParticles(viewer,ParticleTypes.SNOWFLAKE,false,false,
                        eyes.x,eyes.y,eyes.z,64,5,2.5,5,.35);
            }
            int crystalCells=crystalFill==null?0:advanceCrystals(CRYSTAL_CELLS_PER_TICK);
            // Keep the first enclosure immediate, but don't give the winner extra snowfall.
            int origin=winter.origin;
            var near=arenaChunk(origin);
            if(near!=null&&crystalFill==null&&crystalCells<CRYSTAL_CELLS_PER_TICK&&queueCrystals(near))
                crystalCells+=advanceCrystals(CRYSTAL_CELLS_PER_TICK-crystalCells);
            long start=System.nanoTime();
            for(int probes=0;probes<64&&crystalFill==null&&crystalCells<CRYSTAL_CELLS_PER_TICK;probes++){
                int index=cursor;
                cursor=(cursor+131)%ARENA_CHUNKS;
                if(index==origin)continue;
                var chunk=arenaChunk(index);
                if(chunk!=null&&queueCrystals(chunk))
                    crystalCells+=advanceCrystals(CRYSTAL_CELLS_PER_TICK-crystalCells);
                if(System.nanoTime()-start>=350_000L)break;
            }
            // The resident heightmap is already maintained by Minecraft. Walk it in short
            // server-thread slices so every write goes straight into normal client updates.
            winterSurface(start);
            nextTick();return false;
        }
        LevelChunk arenaChunk(int index){
            return level.getChunkSource().getChunkNow(ARENA_FIRST_CHUNK+index%ARENA_CHUNK_WIDTH,
                    ARENA_FIRST_CHUNK+index/ARENA_CHUNK_WIDTH);
        }
        void winterSurface(long start){
            var sweep=winter;
            // Keep only coordinates, never chunk references or tickets. Rediscover each
            // pass so unloaded islands and late edits do not leave stale work behind.
            for(int n=0;n<512&&sweep.scanned<ARENA_CHUNKS;n++){
                int index=(sweep.origin+131*sweep.scanned++)%ARENA_CHUNKS;
                var chunk=arenaChunk(index);
                if(chunk!=null&&MapManager.hasTerrain(chunk))sweep.chunks[sweep.count++]=index;
                if((n&31)==31&&System.nanoTime()-start>=450_000L)break;
            }
            // Visit a scattered 32-column strip per chunk before the next strip.
            // 73 is coprime to 256, so every column is visited exactly once per pass.
            long deadline=start+2_400_000L;
            for(int visits=0;visits<8192&&System.nanoTime()<deadline;){
                if(sweep.index>=sweep.count){
                    if(sweep.scanned<ARENA_CHUNKS)return;
                    sweep.index=0;
                    if(sweep.count==0||++sweep.strip==8){
                        sweep.nextPass();
                        return;
                    }
                }
                int key=sweep.chunks[sweep.index];
                var chunk=arenaChunk(key);
                if(chunk!=null){
                    while(sweep.offset<32){
                        int column=((sweep.strip*32+sweep.offset++)*73+key*31)&255;
                        winterColumn(chunk,column);
                        visits++;
                        if((visits&7)==0&&System.nanoTime()>=deadline)return;
                    }
                }else visits+=32;
                sweep.offset=0;
                sweep.index++;
            }
        }
        void winterColumn(LevelChunk chunk,int column){
            int x=chunk.getPos().getMinBlockX()+(column&15),z=chunk.getPos().getMinBlockZ()+(column>>4);
            int top=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15);
            if(top<level.getMinY()||top>level.getMaxY())return;
            var surface=new BlockPos(x,top,z);
            if(!MapManager.insideArena(surface)||crystals.contains(surface))return;
            var current=chunk.getBlockState(surface);
            if(current.isAir())return;
            int layers=current.is(Blocks.SNOW)?current.getValue(SnowLayerBlock.LAYERS):0;
            var ground=layers==0?surface:surface.below();
            if(ground.getY()<level.getMinY()||crystals.contains(ground)||!policy.admittedCell(author,level,ground))return;
            var support=layers==0?current:chunk.getBlockState(ground);
            if(support.isAir())return;
            if(!WINTER_BLOCKS.contains(support)){
                var frozen=WINTER_BLOCKS.get(random(WINTER_BLOCKS.size()));
                if(!policy.write(author,level,ground,frozen,cause))return;
            }
            // Natural snowfall rejects ice and packed ice. These temporary layers use
            // the same known-shape, journaled write as the supporting winter block.
            if(layers<8&&ground.getY()<level.getMaxY()){
                var snow=ground.above();
                var wanted=Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS,Math.min(8,layers+2+random(3)));
                if(!crystals.contains(snow)&&policy.admittedCell(author,level,snow)
                        &&(layers>0||chunk.getBlockState(snow).isAir()))policy.write(author,level,snow,wanted,cause);
            }
            // Only spend time on interior ice once the whole exposed surface has had a turn.
            if(winter.passes>0&&random(4)==0){
                var below=ground.below(1+random(7));
                if(below.getY()<level.getMinY()||crystals.contains(below))return;
                var prior=chunk.getBlockState(below);
                if(!prior.isAir()&&!WINTER_BLOCKS.contains(prior)&&policy.admittedCell(author,level,below))
                    policy.write(author,level,below,WINTER_BLOCKS.get(random(WINTER_BLOCKS.size())),cause);
            }
        }
        boolean queueCrystals(LevelChunk chunk){
            var area=new AABB(chunk.getPos().getMinBlockX(),level.getMinY(),chunk.getPos().getMinBlockZ(),
                    chunk.getPos().getMaxBlockX()+1,level.getMaxY()+1,chunk.getPos().getMaxBlockZ()+1);
            var mobs=new ArrayList<Mob>(2);
            level.getEntities(NORTH_POLE_MOBS,area,mob->mob.isAlive()&&mob.chunkPosition().equals(chunk.getPos())
                    &&MapManager.insideArena(mob.blockPosition())&&policy.admittedCell(author,level,mob.blockPosition())
                    &&LbcBedwarsRoleGuards.affectable(mob),mobs,2);
            for(var mob:mobs){
                var bounds=LbcFrost.enclosureBounds(mob,mob.blockPosition());
                var first=new BlockPos(bounds.minX(),bounds.minY(),bounds.minZ());
                var last=new BlockPos(bounds.maxX(),bounds.maxY(),bounds.maxZ());
                if(!MapManager.insideArena(first)||!MapManager.insideArena(last)
                        ||!policy.admittedCell(author,level,first)||!policy.admittedCell(author,level,last))continue;
                if(!resident(bounds))continue;
                game.items().frost().clear(mob);
                crystalFill=new CrystalFill(bounds,0);
                mob.discard();
                return true;
            }
            return false;
        }
        boolean resident(BoundingBox bounds){
            for(int x=bounds.minX()>>4;x<=bounds.maxX()>>4;x++)
                for(int z=bounds.minZ()>>4;z<=bounds.maxZ()>>4;z++)
                    if(level.getChunkSource().getChunkNow(x,z)==null)return false;
            return true;
        }
        int advanceCrystals(int allowance){
            var fill=crystalFill;var bounds=fill.bounds();
            long size=(long)bounds.getXSpan()*bounds.getYSpan()*bounds.getZSpan();
            long index=fill.cursor();int processed=0;
            while(index<size&&processed<allowance){
                long row=index/bounds.getXSpan();
                var pos=new BlockPos(bounds.minX()+(int)(index%bounds.getXSpan()),
                        bounds.minY()+(int)(row%bounds.getYSpan()),bounds.minZ()+(int)(row/bounds.getYSpan()));
                if(!crystals.contains(pos)&&!crystallize(pos)){crystalFill=null;return processed;}
                index++;processed++;
            }
            crystalFill=index<size?new CrystalFill(bounds,index):null;
            return processed;
        }
        boolean crystallize(BlockPos pos){
            if(level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)==null
                    ||!policy.admittedCell(author,level,pos))return false;
            var visual=new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY,level);
            var stack=new ItemStack(Items.REPEATING_COMMAND_BLOCK);
            stack.set(DataComponents.ITEM_MODEL,ICE_CRYSTAL_MODEL);
            visual.setItemStack(stack);
            visual.setNoGravity(true);
            visual.setPos(Vec3.atCenterOf(pos));
            if(!publish(visual,cause))return false;
            if(policy.write(author,level,pos,Blocks.BARRIER.defaultBlockState(),cause)){
                crystals.add(pos);
                return true;
            }
            nativeActors.remove(visual.getUUID());visual.discard();return false;
        }
        public void cancel(){closed=true;jobs.remove(this);if(display!=null){nativeActors.remove(display.getUUID());display.discard();display=null;}}
        public MatchQueuedWorkCheckpoint.Image checkpoint(MatchQueuedWorkCheckpoint.Graph graph){
            boundary();var owner=graph.links.key(author);var body=display==null?null:graph.links.key(display);if(dependency!=null)graph.capture(dependency);
            var savedAt=at;var savedDirection=direction;var savedCenter=spreadCenter;var savedCandidate=candidate;var savedCells=List.copyOf(cells);var savedDrops=List.copyOf(drops);var savedDependency=dependency;
            int savedAge=age,savedSelected=selected,savedCursor=cursor,savedStage=stage,savedRange=spreadRange;long savedRng=rng;
            int savedSpreadY=spreadY,savedAttempts=spreadAttempts;boolean savedAir1=air1,savedAir2=air2;
            boolean savedClosed=closed,savedSpreading=spreading,savedImpact=impact,savedPostgame=postgame;var clock=new MatchAuthorityCheckpoint.Clock(game,due,0);
            var savedCrystals=Set.copyOf(crystals);var savedCrystalFill=crystalFill;
            var savedWinter=winter==null?null:winter.copy();
            return links->{boundary();MatchAuthorityCheckpoint.world(game,level);var rebound=(ServerPlayer)links.get(owner);var reboundBody=body==null?null:links.get(body);
                return ()->{author=rebound;display=reboundBody;at=savedAt;direction=savedDirection;spreadCenter=savedCenter;candidate=savedCandidate;cells=savedCells;drops=savedDrops;dependency=savedDependency;
                    age=savedAge;selected=savedSelected;cursor=savedCursor;stage=savedStage;spreadRange=savedRange;rng=savedRng;closed=savedClosed;spreading=savedSpreading;impact=savedImpact;postgame=savedPostgame;due=clock.last(game);
                    spreadY=savedSpreadY;spreadAttempts=savedAttempts;air1=savedAir1;air2=savedAir2;
                    crystals=effect==Effect.NORTH_POLE?new HashSet<>(savedCrystals):Set.of();crystalFill=savedCrystalFill;
                    winter=savedWinter==null?null:savedWinter.copy();};};
        }
    }
    private Job fillJob(Job parent,Vec3 at,int radius,BlockState state,TagKey<Block> replace,boolean cross){
        var job=new Job(parent.author,parent.level,at,parent.cause,Effect.FILL);job.postgame=parent.postgame;job.fill=state;job.replace=replace;
        var center=BlockPos.containing(at);var cells=new ArrayList<BlockPos>();
        for(int x=-radius;x<=radius;x++)for(int y=-radius;y<=radius;y++)for(int z=-radius;z<=radius;z++){
            if(cross){int a=Math.abs(x),b=Math.abs(y),c=Math.abs(z);if(!(a<=2&&b<=2&&c<=2)&&!(a<=1&&b<=3&&c<=1)&&!(a<=3&&b<=1&&c<=1)&&!(a<=1&&b<=1&&c<=3))continue;}
            cells.add(center.offset(x,y,z));
        }job.cells=List.copyOf(cells);enqueue(job);return job;
    }
    private Display.ItemDisplay display(ServerLevel level,Vec3 at,String payload,LbcIndirectKills.Owner cause){
        var entity=new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY,level);load(entity,level,payload);entity.setPos(at);entity.setNoGravity(true);
        if(!publish(entity,cause))return null;return entity;
    }
    private boolean falling(ServerLevel level,Vec3 at,Block block,LbcIndirectKills.Owner cause){
        var entity=new FallingBlockEntity(EntityTypes.FALLING_BLOCK,level);
        String id=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).toString();load(entity,level,"{BlockState:{id:'"+id+"'},Time:0}");entity.setPos(at);return publish(entity,cause);
    }
    private static void load(Entity entity,ServerLevel level,String payload){
        try{entity.load(TagValueInput.create(ProblemReporter.DISCARDING,level.registryAccess(),TagParser.parseCompoundFully(payload)));}
        catch(com.mojang.brigadier.exceptions.CommandSyntaxException error){throw new IllegalStateException("Invalid immutable source cosmetic actor",error);}
    }
    private boolean publish(Entity entity,LbcIndirectKills.Owner cause){
        entity.entityTags().add(ACTOR);entity.entityTags().add("skywars2.cosmetic.author."+cause.player());entity.entityTags().add("skywars2.cosmetic.order."+cause.order());game.items().markCurrentItemEpoch(entity);
        game.items().spellSources().bind(entity,new LbcSpellSource.Source(entity.getUUID(),cause.player(),game.items().epoch(),cause,Set.of()));
        game.items().timeStop().prepareFrozen(entity);nativeActors.put(entity.getUUID(),entity);
        boolean accepted;try(var scope=game.items().spellSources().scope(entity)){accepted=((ServerLevel)entity.level()).addFreshEntity(entity);}if(!accepted){nativeActors.remove(entity.getUUID());entity.discard();}return accepted;
    }
    /** Source fuse0 TNT, native damage/terrain operation. Source still needs existing postgame guards wired. */
    private void blast(ServerPlayer author,ServerLevel level,Vec3 at,float radius,LbcIndirectKills.Owner cause){
        if(!policy.explosion(author,level,at)||!level.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.TNT_EXPLODES))return;
        var source=new PrimedTnt(level,at.x,at.y,at.z,author){@Override public LivingEntity getOwner(){return author;}};
        source.setFuse(0);source.setDeltaMovement(Vec3.ZERO);source.entityTags().add(LbcDamage.UNPROTECTED_TNT);source.entityTags().add(ACTOR);
        source.entityTags().add("skywars2.cosmetic.author."+cause.player());source.entityTags().add("skywars2.cosmetic.order."+cause.order());game.items().markCurrentItemEpoch(source);
        var damage=game.items().indirectKills().captureDamage(level.damageSources().explosion(source,author),cause);
        try(var scope=game.items().spellSources().scope(new LbcSpellSource.Source(source.getUUID(),cause.player(),game.items().epoch(),cause,Set.of()),level)){game.items().indirectKills().capturedWorldChanges(level,cause,()->level.explode(source,damage,null,at.x,at.y,at.z,radius,false,Level.ExplosionInteraction.TNT));}
        finally{game.items().academy().blastFinished(source);game.items().exoperso().blastFinished(source);source.discard();}
    }
    private static Vec3 local(float yaw,float pitch,double left,double up,double forward){
        double y=Math.toRadians(yaw),p=Math.toRadians(pitch);var f=new Vec3(-Math.sin(y)*Math.cos(p),-Math.sin(p),Math.cos(y)*Math.cos(p));
        var l=new Vec3(Math.cos(y),0,Math.sin(y));var u=f.cross(l);return l.scale(left).add(u.scale(up)).add(f.scale(forward));
    }
    private static BlockParticleOption block(Block block){return new BlockParticleOption(ParticleTypes.BLOCK,block.defaultBlockState());}
    private static void particles(ServerLevel level,ParticleOptions particle,Vec3 at,int count,double x,double y,double z,double speed,boolean forced){level.sendParticles(particle,forced,false,at.x,at.y,at.z,count,x,y,z,speed);}
    private static void sound(ServerLevel level,Vec3 at,String id,float volume,float pitch,double radius,float min){LbcOverload.sound(level,at,id,volume,pitch,radius,min);}
    public static boolean managed(Entity entity){return entity!=null&&entity.entityTags().contains(ACTOR);}
    public void loaded(Entity entity){
        if(!managed(entity))return;if(!policy.active(game.items().epoch())||!game.items().currentEpoch(entity)){entity.discard();return;}
        nativeActors.put(entity.getUUID(),entity);for(var job:jobs)if(job.display!=null&&job.display.getUUID().equals(entity.getUUID()))job.display=entity;
    }
    public void unloaded(Entity entity){if(entity.getRemovalReason()!=Entity.RemovalReason.UNLOADED_TO_CHUNK)nativeActors.remove(entity.getUUID());}
    public LbcIndirectKills.Owner cause(Entity entity){
        if(!managed(entity))return null;UUID owner=null;long order=0;
        for(var tag:entity.entityTags())try{if(tag.startsWith("skywars2.cosmetic.author."))owner=UUID.fromString(tag.substring("skywars2.cosmetic.author.".length()));
            else if(tag.startsWith("skywars2.cosmetic.order."))order=Long.parseLong(tag.substring("skywars2.cosmetic.order.".length()));}catch(IllegalArgumentException ignored){}
        return owner==null||order<=0?null:new LbcIndirectKills.Owner(owner,order,true,false);
    }
    public ServerPlayer owner(Entity entity){var cause=cause(entity);return cause==null?null:game.member(cause.player());}
    public LbcMidas midas(){return midas;}
    public void stop(){boundary();giftCages.clear();game.items().iceWand().stopCosmetics();for(var job:List.copyOf(jobs))job.cancel();for(var entity:List.copyOf(nativeActors.values()))entity.discard();nativeActors.clear();midas.stop();}

    /** Keep only harmless, already accepted death visuals across the real gameplay-epoch retirement. */
    record EndingVisual(ServerPlayer author,ServerLevel level,Vec3 at,LbcIndirectKills.Owner cause,
                        Effect effect,int age,int selected,boolean impact,long rng,int delay,List<DropBody> drops){}
    public void beginCelebration(){
        boundary();
        for(var job:jobs)if(switch(job.effect){case DROPS,SOUL,BLOOD,HAMMER->true;default->false;})job.postgame=true;
    }
    List<EndingVisual> finishVisuals(){
        boundary();int now=game.server().getTickCount();
        return jobs.stream().filter(j->!j.closed&&switch(j.effect){case DROPS,SOUL,BLOOD,HAMMER->true;default->false;})
                .map(j->new EndingVisual(j.author,j.level,j.at,j.cause,j.effect,j.age,j.selected,j.impact,j.rng,
                        Math.max(0,j.due-now),j.drops)).toList();
    }
    void resumeVisuals(List<EndingVisual> images){
        boundary();if(game.stage()!=GameController.Stage.ENDING)return;
        for(var image:images){
            var job=new Job(image.author,image.level,image.at,image.cause,image.effect,image.rng);
            job.age=image.age;job.selected=image.selected;job.impact=image.impact;job.drops=image.drops;
            job.due=game.server().getTickCount()+image.delay;job.postgame=true;enqueue(job);
        }
    }
    public void boundary(){if(callbacks!=0)throw new IllegalStateException("Finish cosmetic native quantum before capture/replay");}
    public void prepareFrozen(){boundary();restoring=true;jobs=new LinkedHashSet<>();nativeActors=new LinkedHashMap<>();midas.prepareFrozen();}
    public void publishFrozen(){boundary();restoring=false;midas.publishFrozen();refreshSuffixes(game.roster());}
    public void cancelFrozen(){boundary();stop();restoring=false;midas.publishFrozen();}
    public Checkpoint checkpoint(MatchQueuedWorkCheckpoint.Graph graph){boundary();return new Checkpoint(graph);}
    public final class Checkpoint {
        final Set<Job> saved;final LbcMidas.Checkpoint gold;final List<MatchDamageSources.Ref> bodies;
        Checkpoint(MatchQueuedWorkCheckpoint.Graph graph){saved=new LinkedHashSet<>(jobs);saved.forEach(graph::capture);gold=midas.checkpoint(graph);bodies=nativeActors.values().stream().filter(e->!e.isRemoved()).map(graph.links::key).toList();}
        public Runnable prepare(MatchSpellCheckpoint.Links links){var next=new LinkedHashMap<UUID,Entity>();for(var ref:bodies){var entity=links.get(ref);next.put(entity.getUUID(),entity);}
            return ()->{jobs=new LinkedHashSet<>(saved);nativeActors=next;gold.prepare().run();};}
    }
}
