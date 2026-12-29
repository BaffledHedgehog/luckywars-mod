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
import me.skywars2.mixin.automation.ChefMannequinAccess;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSwingAnimationPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;

/** Only the holder ticks. The four appearances never enter the world or combat graph. */
public final class NewYearCageScene {
    private static final List<EquipmentSlot> ARMOR=List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET);
    private static final class Scene extends ElementHolder {
        private final Random random;
        private int ticks;
        Scene(Random random){this.random=random;}
        @Override protected void onTick(){
            if(++ticks%3!=0||getWatchingPlayers().isEmpty())return;
            // A real swing on an untracked entity cannot reach its virtual viewers.
            for(int id:getEntityIds())if(random.nextInt(10)<3)
                sendPacket(new ClientboundSwingAnimationPacket(id,InteractionHand.MAIN_HAND,SwingAnimation.DEFAULT));
        }
    }
    private final GameController game;
    private final Map<UUID,ElementHolder> scenes=new LinkedHashMap<>();
    public NewYearCageScene(GameController game){this.game=game;}
    public void show(ServerPlayer owner,ServerLevel level,BlockPos feet) {
        remove(owner.getUUID());
        var center=Vec3.atBottomCenterOf(feet);
        var variants=new ArrayList<>(List.of(1,2,3,4,5,6));
        // Cosmetic randomness must not consume the player's gameplay stream.
        var random=new Random(owner.getUUID().getLeastSignificantBits()^feet.asLong()^game.items().epoch().hashCode());
        Collections.shuffle(variants,random);
        var holder=new Scene(random);
        var offsets=List.of(new Vec3(-1,0,0),new Vec3(1,0,0),new Vec3(0,0,-1),new Vec3(0,0,1));
        for(int i=0;i<4;i++) {
            var costume=game.items().summons().cunnyDecoration(level,variants.get(i));
            if(costume==null){holder.destroy();return;}
            var body=new Mannequin(EntityTypes.MANNEQUIN,level);
            ((ChefMannequinAccess)(Object)body).skywars2$hideDescription(true);
            body.setSilent(true);body.setNoGravity(true);body.noPhysics=true;
            for(var slot:ARMOR)body.setItemSlot(slot,costume.getItemBySlot(slot).copy());
            body.getAttribute(Attributes.SCALE).setBaseValue(costume.getAttributeValue(Attributes.SCALE));
            // Virtual mannequins never tick in the world. Refresh eye height before aiming.
            body.refreshDimensions();
            body.setPos(center.add(offsets.get(i)));
            body.lookAt(EntityAnchorArgument.Anchor.EYES,owner.getEyePosition());
            body.setYHeadRot(body.getYRot());body.setYBodyRot(body.getYRot());
            var element=new EntityElement<>(body,level,VirtualElement.InteractionHandler.EMPTY);
            element.setOffset(offsets.get(i));holder.addElement(element);
        }
        scenes.put(owner.getUUID(),holder);
        ChunkAttachment.ofTicking(holder,level,center);
    }
    public void remove(UUID owner){var holder=scenes.remove(owner);if(holder!=null)holder.destroy();}
    public void clear(){for(var holder:scenes.values())holder.destroy();scenes.clear();}
    public List<ElementHolder> views(){return List.copyOf(scenes.values());}
}
