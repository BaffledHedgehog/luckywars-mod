package me.skywars2.game.players;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import me.skywars2.game.GameController;
import me.skywars2.game.match.rooms.RoomHost;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/** Private restore data only. Retained real logout bodies are never registered, revived or simulated. */
public final class MatchOfflinePlayers {
    private record Scope(GameController game,Map<UUID,ServerPlayer> bodies){}
    private static final ThreadLocal<Scope> CURRENT=new ThreadLocal<>();
    private MatchOfflinePlayers(){}
    public static <T>T using(GameController game,Map<UUID,ServerPlayer> bodies,Supplier<T> action){
        var old=CURRENT.get();CURRENT.set(new Scope(game,bodies));
        try{return action.get();}finally{if(old==null)CURRENT.remove();else CURRENT.set(old);}
    }
    /** A nested call in another room must not inherit the previous match's offline graph. */
    private static Scope current(){
        var scope=CURRENT.get();
        return scope!=null && RoomHost.current(scope.game)==scope.game ? scope : null;
    }
    public static ServerPlayer find(UUID id){
        var scope=current();return scope==null?null:scope.bodies.get(id);
    }
    public static boolean retained(Entity body){
        var scope=current();return body instanceof ServerPlayer player&&scope!=null
                &&scope.bodies.get(player.getUUID())==player&&scope.game.member(player.getUUID())==null;
    }
    public static boolean alias(Entity body){
        var scope=current();return body instanceof ServerPlayer player&&scope!=null
                &&scope.bodies.get(player.getUUID())==player&&scope.game.member(player.getUUID())!=null
                &&scope.game.member(player.getUUID())!=player;
    }
    public static List<ServerPlayer> inventoryBodies(){
        var scope=current();return scope==null?List.of():scope.bodies.values().stream().filter(body->scope.game.member(body.getUUID())!=body).toList();
    }
    static List<ServerPlayer> aliases(){
        var scope=current();return scope==null?List.of():scope.bodies.values().stream().filter(MatchOfflinePlayers::alias).toList();
    }
}
