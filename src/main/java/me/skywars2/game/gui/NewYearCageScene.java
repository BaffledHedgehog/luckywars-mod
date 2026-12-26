package me.skywars2.game.gui;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.attachment.ChunkAttachment;
import eu.pb4.polymer.virtualentity.api.elements.EntityElement;
import eu.pb4.polymer.virtualentity.api.elements.VirtualElement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import me.skywars2.game.GameController;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/** Tickless packet-only appearances: no world entity can be pushed, targeted or hurt. */
public final class NewYearCageScene {
    private final GameController game;
    private final Map<UUID,ElementHolder> scenes=new LinkedHashMap<>();
    public NewYearCageScene(GameController game){this.game=game;}
    public void show(ServerPlayer owner,ServerLevel level,BlockPos feet) {
        remove(owner.getUUID());
        var holder=new ElementHolder();var center=Vec3.atBottomCenterOf(feet);
        var variants=new ArrayList<>(List.of(1,2,3,4,5,6));
        // Cosmetic randomness must not consume the player's gameplay stream.
        Collections.shuffle(variants,new Random(owner.getUUID().getLeastSignificantBits()^feet.asLong()^game.items().epoch().hashCode()));
        var offsets=List.of(new Vec3(-1,0,0),new Vec3(1,0,0),new Vec3(0,0,-1),new Vec3(0,0,1));
        for(int i=0;i<4;i++) {
            Mob body=game.items().summons().cunnyDecoration(level,variants.get(i));
            if(body==null){holder.destroy();return;}
            body.setPos(center.add(offsets.get(i)));
            body.lookAt(EntityAnchorArgument.Anchor.EYES,owner.getEyePosition());
            body.setYHeadRot(body.getYRot());body.setYBodyRot(body.getYRot());
            var element=new EntityElement<>(body,level,VirtualElement.InteractionHandler.EMPTY);
            element.setOffset(offsets.get(i));holder.addElement(element);
        }
        scenes.put(owner.getUUID(),holder);
        // No tick callback: these native bodies are never registered or advanced.
        ChunkAttachment.of(holder,level,center);
    }
    public void remove(UUID owner){var holder=scenes.remove(owner);if(holder!=null)holder.destroy();}
    public void clear(){for(var holder:scenes.values())holder.destroy();scenes.clear();}
    public List<ElementHolder> views(){return List.copyOf(scenes.values());}
}
