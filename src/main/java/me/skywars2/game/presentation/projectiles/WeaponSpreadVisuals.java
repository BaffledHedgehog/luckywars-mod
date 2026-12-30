package me.skywars2.game.presentation.projectiles;

import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.elements.ItemDisplayElement;
import me.skywars2.SkyWars2;
import me.skywars2.game.GameController;
import me.skywars2.game.items.weapons.firearms.LbcAk47;
import me.skywars2.game.items.weapons.firearms.LbcLaserMinigun;
import me.skywars2.game.items.weapons.firearms.LbcMagnum;
import me.skywars2.game.items.weapons.ranged.LbcGunAccuracy;
import me.skywars2.game.items.weapons.ranged.LbcShooters;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Vector3f;
import java.util.*;

/** Derived, recipient-only aiming telemetry; weapon state and RNG stay with their original owners. */
public final class WeaponSpreadVisuals {
    static final int MARKER=0xD57600;
    public static final int CONE=1, EULER=2;
    public record Aim(float degrees,int mode,InteractionHand hand) { }
    private record View(ServerPlayer player,ServerLevel level,ElementHolder holder,ItemDisplayElement display) { }
    private static final Map<ServerGamePacketListenerImpl,View> VIEWERS=new IdentityHashMap<>();
    private WeaponSpreadVisuals() { }

    public static Aim sample(GameController game,ServerPlayer player) {
        if(game.balanceLegacy()||game.isObserver(player)||player.isRemoved()||!player.isAlive()||player.isSpectator()
                ||!game.players().get(player.getUUID()).modifiedCrosshair
                ||game.items().polymorph().masked(player)||game.items().fpvDrone().controlling(player)
                ||game.items().rifleZoom().scopeVisible(player))return null;
        var active=player.getUsedItemHand();
        if(game.items().machinegunSkill().overridesAim(player,active))
            return new Aim((float)game.items().machinegunSkill().aimDegrees(player),CONE,active);
        Aim main=held(game,player,InteractionHand.MAIN_HAND);
        if(main!=null)return main;
        var off=held(game,player,InteractionHand.OFF_HAND);
        return game.config().offhandWands||LbcGunAccuracy.nativeWeapon(player.getOffhandItem())?off:null;
    }
    private static Aim held(GameController game,ServerPlayer player,InteractionHand hand) {
        var stack=player.getItemInHand(hand);
        if(hand==InteractionHand.MAIN_HAND&&(LbcMagnum.isMagnum(stack)||LbcShooters.isSlr(stack)))
            return new Aim((float)LbcGunAccuracy.rifleDegrees(game,player),CONE,hand);
        if(LbcAk47.isAk47(stack))return new Aim((float)LbcGunAccuracy.ak47Degrees(player),CONE,hand);
        if(LbcLaserMinigun.isMinigun(stack))
            return new Aim((float)LbcGunAccuracy.minigunNextShotDegrees(game,player),EULER,hand);
        double nativeSpread=LbcGunAccuracy.nativeDegrees(player,stack);
        return nativeSpread<0?null:new Aim((float)nativeSpread,CONE,hand);
    }
    public static void synchronize(GameController game,ServerPlayer player) {
        if(player.connection==null)return;
        var aim=sample(game,player);
        if(aim==null){forget(player);return;}
        var view=VIEWERS.get(player.connection);
        if(view!=null&&(view.player!=player||view.level!=player.level())){
            forget(player);view=null;
        }
        if(view==null){
            var item=new ItemStack(Items.PAPER);
            // Reuse the invisible four-reference-point model; only the private outline marker is new.
            item.set(DataComponents.ITEM_MODEL,Identifier.parse("lbc:black_hole_small"));
            var display=new ItemDisplayElement(item);
            display.setItemDisplayContext(ItemDisplayContext.NONE);
            display.setBillboardMode(Display.BillboardConstraints.FIXED);
            display.setGlowing(true);display.setGlowColorOverride(MARKER);
            display.setDisplaySize(0,0);display.setViewRange(64);
            // Telemetry is current, not a second interpolation of an already changing accuracy value.
            display.setInterpolationDuration(0);display.setTeleportDuration(0);
            var holder=new ElementHolder();holder.addElement(display);
            game.visualTracking().attach(holder,player.level(),
                    ()->player.getEyePosition().add(player.getLookAngle().scale(.5)));
            view=new View(player,player.level(),holder,display);VIEWERS.put(player.connection,view);
            display.setScale(new Vector3f(aim.degrees,aim.mode,1));
            holder.startWatching(player);
        }else view.display.setScale(new Vector3f(aim.degrees,aim.mode,1));
        view.holder.tick();
    }
    public static void tick(MinecraftServer server) {
        var game=SkyWars2.game();if(game==null){stop();return;}
        var connected=Collections.newSetFromMap(new IdentityHashMap<ServerGamePacketListenerImpl,Boolean>());
        for(var player:server.getPlayerList().getPlayers())connected.add(player.connection);
        VIEWERS.entrySet().removeIf(entry->{if(connected.contains(entry.getKey()))return false;entry.getValue().holder.destroy();return true;});
        for(var player:server.getPlayerList().getPlayers())synchronize(SkyWars2.game(player),player);
    }
    public static void forget(ServerPlayer player) {
        var old=VIEWERS.remove(player.connection);if(old!=null)old.holder.destroy();
    }
    public static void stop() {
        for(var view:VIEWERS.values())view.holder.destroy();VIEWERS.clear();
    }
    public static List<ItemDisplayElement> displays(ServerPlayer player) {
        var view=VIEWERS.get(player.connection);return view==null?List.of():List.of(view.display);
    }
}
