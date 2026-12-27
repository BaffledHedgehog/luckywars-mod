package me.skywars2.media.client;

import me.skywars2.media.MediaPackets;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

/** Use the existing LuckyWars capability; no synthetic profiles, heads or latency icons. */
public final class ClientTabSpacing {
    private ClientTabSpacing(){}
    private static boolean enabled(){return Minecraft.getInstance().getConnection()!=null&&ClientPlayNetworking.canSend(MediaPackets.Hello.TYPE);}
    public static int stride(int vanilla){
        return enabled()?vanilla*2:vanilla;
    }
    static int fitRows(int vanilla,int guiHeight){return Math.min(vanilla,Math.max(1,(guiHeight-64)/18));}
    public static int maxRows(int vanilla){return enabled()?fitRows(vanilla,Minecraft.getInstance().getWindow().getGuiScaledHeight()):vanilla;}
}
