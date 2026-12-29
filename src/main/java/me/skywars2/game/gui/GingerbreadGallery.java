package me.skywars2.game.gui;

import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.entity.decoration.painting.PaintingVariant;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Private packet entities. No world tick, supporting wall or drops on the map. */
final class GingerbreadGallery {
    private static final int COLUMNS=32, ROWS=18;
    private final Map<UUID,View> views=new HashMap<>();
    private final Map<UUID,View> foreground=new HashMap<>();
    private final List<Item> choices=BuiltInRegistries.ITEM.stream().filter(item->item!=Items.AIR).toList();

    private record Picture(Vec3 center,int width,int height) {}

    private static final class View {
        final List<Integer> ids=new ArrayList<>(40);
        final List<Picture> pictures=new ArrayList<>(40);
        final int[] rows=new int[ROWS];
        final List<Holder.Reference<PaintingVariant>> deck=new ArrayList<>();
        final Vec3 center,right,up;
        Direction face;
        BlockPos origin;
        boolean replaced;

        View(ServerPlayer player){
            var look=player.getLookAngle();
            center=player.getEyePosition().add(look.scale(2.6));
            right=Vec3.directionFromRotation(0,player.getYRot()+90);
            up=right.cross(look).normalize();
        }

        // A 32-bit mask per row. Choose the free rectangle nearest the sight line.
        BlockPos reserve(int w,int h){
            int best=Integer.MAX_VALUE,bx=-1,by=-1;
            int bits=(1<<w)-1;
            for(int y=0;y<=ROWS-h;y++){
                int occupied=0;
                for(int j=y;j<y+h;j++)occupied|=rows[j];
                for(int x=0;x<=COLUMNS-w;x++){
                    if((occupied&(bits<<x))!=0)continue;
                    int dx=2*x+w-COLUMNS,dy=2*y+h-ROWS;
                    int distance=dx*dx+3*dy*dy;
                    if(distance<best){best=distance;bx=x;by=y;}
                }
            }
            if(bx<0)return null;
            for(int j=by;j<by+h;j++)rows[j]|=bits<<bx;
            // Vanilla adds a half-cell towards counterclockwise/up for even spans.
            return origin.relative(face.getCounterClockWise(),bx+(w-1)/2-COLUMNS/2)
                    .above(by+(h-1)/2-ROWS/2);
        }
    }

    void items(ServerPlayer player){
        var view=foreground.computeIfAbsent(player.getUUID(),id->new View(player));
        int i=view.ids.size();
        var point=view.center.add(view.right.scale((i%5-2)*.61)).add(view.up.scale((1.5-i/5)*.61));
        var item=choices.get(ThreadLocalRandom.current().nextInt(choices.size()));
        var display=display(player,point,new ItemStack(item),.51f,.51f);
        display.setBillboardConstraints(Display.BillboardConstraints.CENTER);
        display.setItemTransform(ItemDisplayContext.FIXED);
        var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();
        add(packets,view,display);
        player.connection.send(new ClientboundBundlePacket(packets));
    }

    void paintings(ServerPlayer player){
        var view=views.computeIfAbsent(player.getUUID(),id->new View(player));
        var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();
        if(view.origin==null){
            view.face=Direction.fromYRot(player.getYRot()).getOpposite();
            view.origin=BlockPos.containing(player.getEyePosition().add(player.getLookAngle().scale(15)));
            view.deck.addAll(player.level().registryAccess().lookupOrThrow(Registries.PAINTING_VARIANT)
                    .listElements().toList());
            Collections.shuffle(view.deck,ThreadLocalRandom.current());
        }
        // Draw without replacement. A single cell is always available on the stock map.
        while(!view.deck.isEmpty()){
            var holder=view.deck.removeLast();
            var art=holder.value();
            var pos=view.reserve(art.width(),art.height());
            if(pos==null)continue;
            var painting=new Painting(player.level(),pos,view.face,holder);
            view.pictures.add(new Picture(painting.position(),art.width(),art.height()));
            add(packets,view,painting);
            break;
        }
        if(!packets.isEmpty())player.connection.send(new ClientboundBundlePacket(packets));
    }

    void replace(ServerPlayer player){
        var view=views.get(player.getUUID());
        if(view==null||view.replaced||view.pictures.isEmpty())return;
        view.replaced=true;
        var packets=new ArrayList<Packet<? super ClientGamePacketListener>>();
        remove(packets,view);
        for(var picture:view.pictures){
            var stack=new ItemStack(Items.PAPER);
            int w=picture.width,h=picture.height;
            int gcd=w;
            for(int divisor=h;divisor!=0;){
                int remainder=gcd%divisor;
                gcd=divisor;
                divisor=remainder;
            }
            stack.set(DataComponents.ITEM_MODEL,Identifier.parse("skywars2:gingerbread_gallery/"+(w/gcd)+"x"+(h/gcd)));
            var display=display(player,picture.center,stack,w,h);
            display.setYRot(view.face.toYRot());
            add(packets,view,display);
        }
        player.connection.send(new ClientboundBundlePacket(packets));
    }

    private static Display.ItemDisplay display(ServerPlayer player,Vec3 pos,ItemStack stack,float w,float h){
        var display=new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY,player.level());
        display.setPos(pos);
        display.setItemStack(stack);
        display.setItemTransform(ItemDisplayContext.NONE);
        display.setBrightnessOverride(new Brightness(15,15));
        display.setTransformation(new Transformation(new Vector3f(),new Quaternionf(),
                new Vector3f(w,h,1),new Quaternionf()));
        return display;
    }

    private static void add(List<Packet<? super ClientGamePacketListener>> packets,View view,Entity entity){
        view.ids.add(entity.getId());
        if(entity instanceof Painting painting){
            packets.add(new ClientboundAddEntityPacket(painting,painting.getDirection().get3DDataValue(),painting.getPos()));
        }else{
            packets.add(new ClientboundAddEntityPacket(entity.getId(),entity.getUUID(),entity.getX(),entity.getY(),
                    entity.getZ(),entity.getXRot(),entity.getYRot(),entity.getType(),0,Vec3.ZERO,0));
        }
        var data=entity.getEntityData().getNonDefaultValues();
        if(data!=null&&!data.isEmpty())packets.add(new ClientboundSetEntityDataPacket(entity.getId(),data));
    }

    private static void remove(List<Packet<? super ClientGamePacketListener>> packets,View view){
        if(!view.ids.isEmpty()){
            packets.add(new ClientboundRemoveEntitiesPacket(view.ids.stream().mapToInt(Integer::intValue).toArray()));
            view.ids.clear();
        }
    }

    private static void clear(ServerPlayer player,View view){
        if(view!=null&&!view.ids.isEmpty()){
            player.connection.send(new ClientboundRemoveEntitiesPacket(view.ids.stream().mapToInt(Integer::intValue).toArray()));
        }
    }

    void clearItems(ServerPlayer player){clear(player,foreground.remove(player.getUUID()));}
    void clear(ServerPlayer player){
        clearItems(player);
        clear(player,views.remove(player.getUUID()));
    }
    void clearAll(){views.clear();foreground.clear();}
}
