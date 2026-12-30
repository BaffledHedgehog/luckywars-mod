package me.skywars2.game.gui.hud;

import java.util.*;

import me.skywars2.game.net.metrics.ServerTickMetrics;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.*;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

/** A fixed-format LIST component aligns heart sprites and ping without changing player names. */
public final class TabPresentation {
    static final Identifier HEART_FONT=Identifier.parse("skywars2:tab_hearts");
    static final Style HEART_STYLE=Style.EMPTY.withFont(new FontDescription.Resource(HEART_FONT)).withColor(ChatFormatting.WHITE).withoutShadow();
    private static final int[] ADVANCES=advances();
    private static final String DIGITS="0123456789.-";
    private static final int[] NUMBER_ADVANCES=numberAdvances();
    private static final int NUMBER_CELL=Arrays.stream(NUMBER_ADVANCES).max().orElseThrow();
    private static final Map<ServerGamePacketListenerImpl,Component> HEADERS=new IdentityHashMap<>();
    private record PublishedName(Component name,FrameBounds bounds){}
    private static final Map<UUID,PublishedName> NAMES=new HashMap<>();
    static FrameBounds bounds(ServerPlayer player){
        var cached=NAMES.get(player.getUUID());
        return cached==null?FrameBounds.measure(player.getTabListDisplayName()):cached.bounds();
    }
    private static boolean namesDirty=true;
    private static MinecraftServer owner;private static long sampled;private static Component header;
    private TabPresentation(){}
    private static int[] advances(){
        try(var in=TabPresentation.class.getResourceAsStream("/skywars2/tab_heart_metrics.json")){
            var rows=com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(Objects.requireNonNull(in),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("glyphs");
            int[] result=new int[rows.size()];for(int i=0;i<result.length;i++)result[i]=rows.get(i).getAsJsonObject().get("advance").getAsInt();return result;
        }catch(java.io.IOException error){throw new IllegalStateException("Cannot load TAB heart metrics",error);}
    }
    private static int[] numberAdvances(){
        try(var in=TabPresentation.class.getResourceAsStream("/skywars2/tab_heart_metrics.json")){
            var rows=com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(Objects.requireNonNull(in),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("numbers");
            int[] result=new int[rows.size()];for(int i=0;i<result.length;i++)result[i]=rows.get(i).getAsJsonObject().get("advance").getAsInt();return result;
        }catch(java.io.IOException error){throw new IllegalStateException("Cannot load TAB number metrics",error);}
    }
    private static void glyph(StringBuilder text,int index){text.append((char)(0xE000+index));}
    private static void space(StringBuilder text,int pixels){while(pixels!=0){int step=Math.max(-16,Math.min(16,pixels));text.append((char)(0xE200+step+16));pixels-=step;}}
    private static void number(StringBuilder text,String value){
        for(int i=0;i<value.length();i++){
            int digit=DIGITS.indexOf(value.charAt(i));
            if(digit<0)throw new IllegalArgumentException(value);
            text.append((char)(0xE100+digit));
            space(text,NUMBER_CELL-NUMBER_ADVANCES[digit]);
        }
    }
    private static int heartStep(int score){return Math.min(86/(Math.max(score,20)/2),9);}
    private static int shownHealth(int score){return score/2+score%2;}
    private static String healthNumber(int score){return Integer.toString(shownHealth(score));}

    /** The numeric layout rounds up to whole hearts. Sprite layouts still show half hearts. */
    public static boolean sameHealthDisplay(int a,int b){
        return a==b || heartStep(a)<=3 && heartStep(b)<=3 && shownHealth(a)==shownHealth(b);
    }
    private static int heartWidth(int score){if(score<=0)return 0;int slots=Math.max(score,20)/2,step=heartStep(score);return step<=3?healthNumber(score).length()*NUMBER_CELL:(Math.max((score+1)/2,slots)-1)*step+9;}
    public static Component score(int health,int ping){
        // One font run for the sprites and both gaps. Ping inherits it, overriding only colour.
        String value=ping<0?"-":Integer.toString(ping);
        int color=ping<0?0xAAAAAA:ping<150?0x55FF55:ping<300?0xFFFF55:0xFF5555;
        var text=new StringBuilder(96);
        var style=hearts(text,health);
        space(text,94-heartWidth(health));
        space(text,(5-value.length())*NUMBER_CELL);
        var result=Component.literal(text.toString()).setStyle(style);
        text.setLength(0);
        number(text,value);
        return result.append(Component.literal(text.toString()).withColor(color));
    }
    private static Style hearts(StringBuilder text,int score){
        if(score<=0)return HEART_STYLE;
        int full=(score+1)/2,slots=Math.max(score,20)/2,step=heartStep(score);
        if(step<=3){
            number(text,healthNumber(score));
            return HEART_STYLE.withColor(0x00FF00);
        }
        int count=Math.max(full,slots);
        for(int i=0;i<count;i++){
            glyph(text,0);int end=ADVANCES[0];
            if(i<full){space(text,-end);int fill=i*2+1<score?(i>=10?3:1):(i>=10?4:2);glyph(text,fill);end=ADVANCES[fill];}
            space(text,(i==count-1?9:step)-end);
        }
        return HEART_STYLE;
    }
    private static Component rate(int seconds,double target){
        double value=ServerTickMetrics.recentTps(seconds,target);
        var color=target<=0?ChatFormatting.GRAY:value>=target*.9?ChatFormatting.GREEN:
                value>=target*.75?ChatFormatting.YELLOW:ChatFormatting.RED;
        return Component.literal(String.format(Locale.ROOT,"%.1f",value)).withStyle(color);
    }

    private static Component performanceHeader(MinecraftServer server,long now){
        double target=server.tickRateManager().isFrozen()?0:server.tickRateManager().tickrate();
        double peak=ServerTickMetrics.longestTickNanos(server,now)/1_000_000d;
        var peakColor=target<=0?ChatFormatting.GRAY:peak<=1000/target?ChatFormatting.GREEN:
                peak<=2000/target?ChatFormatting.YELLOW:ChatFormatting.RED;
        var rates=Component.translatableWithFallback("skywars2.tab.tps.windows",
                "1с %s | 5с %s | 10с %s | 1мин %s | 5мин %s",
                rate(1,target),rate(5,target),rate(10,target),rate(60,target),rate(300,target))
                .withStyle(ChatFormatting.GRAY);
        var longest=Component.translatableWithFallback("skywars2.tab.tps.peak",
                "  Макс. тик (1мин) %s мс",Component.literal(String.format(Locale.ROOT,"%.1f",peak)).withStyle(peakColor));
        return Component.literal("TPS: ").withStyle(s->s.withColor(ChatFormatting.AQUA).withoutShadow())
                .append(rates).append(longest);
    }

    public static void tick(MinecraftServer server){
        if(owner!=server){stop();owner=server;}
        long now=System.nanoTime();boolean resample=header==null||now-sampled>=1_000_000_000L;
        if(resample){
            sampled=now;
            var next=performanceHeader(server,now);
            // Share the same immutable header reference until the displayed values change.
            if(!next.equals(header))header=next;
        }
        HEADERS.keySet().removeIf(c->c.player.connection!=c||server.getPlayerList().getPlayer(c.player.getUUID())!=c.player);
        for(var player:server.getPlayerList().getPlayers()){var c=player.connection;if(c!=null&&c.hasClientLoaded()&&header!=HEADERS.get(c)){c.send(new ClientboundTabListPacket(header,Component.empty()));HEADERS.put(c,header);}}
        // Team mutations can happen many times during one round transition. Publish
        // their final names together; the slow fallback also catches external aliases.
        if(namesDirty||resample){
            namesDirty=false;var players=server.getPlayerList().getPlayers();
            var present=new HashSet<UUID>();for(var player:players)present.add(player.getUUID());
            NAMES.keySet().retainAll(present);publishNames(server,players,false);
        }
        TabSpacers.tick(server);
    }
    static void namesChanged(){namesDirty=true;}
    public static void refreshNames(MinecraftServer server,Collection<ServerPlayer> players){
        if(owner!=server){stop();owner=server;}
        publishNames(server,players,true);
    }
    private static void publishNames(MinecraftServer server,Collection<ServerPlayer> players,boolean force){
        var changed=new ArrayList<ServerPlayer>();
        for(var player:new LinkedHashSet<>(players)){
            if(player.connection==null)continue;var id=player.getUUID();var name=player.getTabListDisplayName();
            var previous=NAMES.get(id);
            if(force||previous==null||!Objects.equals(previous.name(),name)){
                NAMES.put(id,new PublishedName(name==null?null:LbcNameplates.frozen(name),FrameBounds.measure(name)));
                changed.add(player);
            }
        }
        if(!changed.isEmpty())server.getPlayerList().broadcastAll(new ClientboundPlayerInfoUpdatePacket(
                EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME),changed));
    }
    public static void forget(ServerPlayer player){TabSpacers.forget(player);HEADERS.keySet().removeIf(c->c.player==player);NAMES.remove(player.getUUID());namesDirty=true;}
    public static void stop(){TabSpacers.stop();HEADERS.clear();NAMES.clear();namesDirty=true;owner=null;sampled=0;header=null;}
}
