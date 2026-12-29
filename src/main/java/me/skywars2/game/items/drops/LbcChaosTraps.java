package me.skywars2.game.items.drops;

import java.util.ArrayList;
import java.util.List;

import me.skywars2.game.GameController;
import me.skywars2.game.GameController.Stage;
import me.skywars2.game.items.ItemData;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import me.skywars2.game.combat.LbcSpellSource;

/** Chaos uses the original native loot table, then the ordinary causal dropped-item lifecycle. */
public final class LbcChaosTraps {
    public static final ResourceKey<LootTable> TABLE=ResourceKey.create(Registries.LOOT_TABLE,Identifier.parse("lbc:traps"));
    // Santa may use only impact-local entries. The original table also contains
    // player-centred cages, pits, scares, island raising, a 150 HP drone and a boss.
    // Projectiles may home after launch, but their origins remain at the present.
    public enum SantaTrap {
        TNT("tnt","explode"), CORROSION("corrosion","korrosion"), CREEPERS("creepers","creepers"),
        BOB("bob","bob"), SKELETON("fat","skeleton"), VEX("vex","vex"),
        POTION_SPAWNER("potions","badspawner"), BULLETS("shulker","bullets"), SLAB("slab","slab"),
        EVIL_BLOCKS("lucky_blocks","evilluckyblock"), TNT_ZOMBIES("tnt_zombies","zombietnt"),
        AIMBOB("aimbob","aimbob"), FOREST("shish","forest"), ULTRAPONOS("ponos","ultraponos");

        private final ResourceKey<LootTable> table;
        public final String flag;
        SantaTrap(String name,String flag){
            this.table=ResourceKey.create(Registries.LOOT_TABLE,Identifier.parse("lbc:items/trap_"+name));
            this.flag=flag;
        }
    }
    private final GameController game;

    public LbcChaosTraps(GameController game){this.game=game;}

    /** /loot spawn has a chest context and default luck zero, independent of the wearer's Luck. */
    public List<ItemEntity> spawn(ServerPlayer owner,Vec3 pos){return spawn(owner,pos,true,false);}
    public List<ItemEntity> spawnArmor(ServerPlayer owner,Vec3 pos){return spawn(owner,pos,true,true);}
    public List<ItemEntity> spawnUnjammed(ServerPlayer owner,Vec3 pos){return spawn(owner,pos,false,false);}
    /** A previously admitted flight keeps its original world when its author leaves, dies or changes dimensions. */
    public List<ItemEntity> spawnSanta(ServerLevel level,ServerPlayer retainedAuthor,Vec3 pos,SantaTrap trap){
        if(retainedAuthor==null||!game.playing()||game.stage()==GameController.Stage.ENDING
                ||level!=game.maps().level()||game.items().timeStop().stopped(level))return List.of();
        // Resolve this outcome at impact. A dropped forest token would start the long-running trap.
        if(trap==SantaTrap.FOREST){
            game.items().chaosTrapActors().santaSpruce(level,retainedAuthor,pos);
            return List.of();
        }
        return spawnAt(level,retainedAuthor,pos,false,trap);
    }
    private List<ItemEntity> spawn(ServerPlayer owner,Vec3 pos,boolean magical,boolean helmet){
        if(owner==null||!game.playing()||game.stage()==GameController.Stage.ENDING
                ||owner.level()!=game.maps().level()||game.isObserver(owner)
                ||game.items().timeStop().stopped(owner.level())
                ||magical&&game.items().magic().beaconSuppressed(owner.position()))return List.of();
        var level=owner.level();
        return spawnAt(level,owner,pos,helmet,null);
    }
    private List<ItemEntity> spawnAt(ServerLevel level,ServerPlayer owner,Vec3 pos,boolean helmet,SantaTrap trap){
        if(level.getChunkSource().getChunkNow(((int)Math.floor(pos.x))>>4,((int)Math.floor(pos.z))>>4)==null)return List.of();
        var params=new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN,pos)
                .withParameter(LootContextParams.THIS_ENTITY,owner).create(LootContextParamSets.CHEST);
        var table=game.server().reloadableRegistries().getLootTable(trap==null?TABLE:trap.table);
        var spawned=new ArrayList<ItemEntity>();
        for(var stack:table.getRandomItems(params))if(!stack.isEmpty()){
            if(trap!=null&&ItemData.intValue(stack,trap.flag,0)!=1)continue;
            var token=new ItemEntity(level,pos.x,pos.y,pos.z,stack.copy());
            // Thrower is set before ENTITY_LOAD; pickup target must never become the trap's author.
            token.setThrower(owner);
            token.setDefaultPickUpDelay();
            if(helmet)game.items().spellSources().bind(token,new LbcSpellSource.Source(token.getUUID(),owner.getUUID(),game.items().epoch(),game.items().indirectKills().wildCause(owner),java.util.Set.of()).helmetLoot());
            game.items().markCurrentItemEpoch(token);
            game.items().timeStop().prepareFrozen(token);
            if(level.addFreshEntity(token)){
                game.items().specialDrops().loaded(token);
                spawned.add(token);
            }else token.discard();
        }
        return List.copyOf(spawned);
    }
}
