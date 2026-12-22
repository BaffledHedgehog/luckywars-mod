package me.skywars2.game.world.chess;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** Durable, exact restoration of the two reach attributes, including modifier lifetimes. */
final class ChessReach {
    private ChessReach() {}
    private static final List<net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute>> TYPES=
            List.of(Attributes.BLOCK_INTERACTION_RANGE,Attributes.ENTITY_INTERACTION_RANGE);
    static void capture(ServerPlayer player,CompoundTag state){
        var saved=new CompoundTag();
        for(int i=0;i<TYPES.size();i++){
            var value=player.getAttribute(TYPES.get(i));if(value==null)continue;
            var tag=new CompoundTag();tag.putDouble("base",value.getBaseValue());
            var permanent=List.copyOf(value.getPermanentModifiers());
            var temporary=value.getModifiers().stream().filter(m->!permanent.contains(m)).toList();
            tag.put("permanent",AttributeModifier.CODEC.listOf().encodeStart(NbtOps.INSTANCE,permanent).getOrThrow());
            tag.put("temporary",AttributeModifier.CODEC.listOf().encodeStart(NbtOps.INSTANCE,temporary).getOrThrow());
            saved.put(Integer.toString(i),tag);
        }
        state.put("chess_reach",saved);
    }
    static void hold(ServerPlayer player){
        for(var type:TYPES){
            var value=player.getAttribute(type);if(value==null)continue;
            if(!value.getModifiers().isEmpty())value.removeModifiers();
            // Vanilla 26.3 sanitizes this to 64 on both server/client, which covers
            // the entire 20x20 room. Preserve the requested raw base of 100.
            if(value.getBaseValue()!=100)value.setBaseValue(100);
        }
    }
    static void restore(ServerPlayer player,CompoundTag state){
        var saved=state.getCompoundOrEmpty("chess_reach");
        for(int i=0;i<TYPES.size();i++){
            var tag=saved.getCompoundOrEmpty(Integer.toString(i));if(tag.isEmpty())continue;
            var value=player.getAttribute(TYPES.get(i));if(value==null)continue;
            value.removeModifiers();value.setBaseValue(tag.getDoubleOr("base",value.getBaseValue()));
            if(tag.get("permanent")!=null)for(var modifier:AttributeModifier.CODEC.listOf().parse(NbtOps.INSTANCE,tag.get("permanent")).getOrThrow())value.addPermanentModifier(modifier);
            if(tag.get("temporary")!=null)for(var modifier:AttributeModifier.CODEC.listOf().parse(NbtOps.INSTANCE,tag.get("temporary")).getOrThrow())value.addTransientModifier(modifier);
        }
    }
}
