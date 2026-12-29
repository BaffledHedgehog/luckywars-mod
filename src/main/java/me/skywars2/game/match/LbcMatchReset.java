package me.skywars2.game.match;

import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import me.skywars2.game.GameController;

/** Exact raw legacy operands at whole-match boundaries; native services own their resident cleanup. */
public final class LbcMatchReset {
    private static final Set<String> TAGS;
    private static final Map<String,Integer> SCORES;
    static {
        try(var input=Objects.requireNonNull(LbcMatchReset.class.getResourceAsStream("/skywars2/match_reset.json"));
                var reader=new InputStreamReader(input,StandardCharsets.UTF_8)){
            var root=JsonParser.parseReader(reader).getAsJsonObject();var tags=new HashSet<String>();
            root.getAsJsonArray("tags").forEach(value->tags.add(value.getAsString()));TAGS=Set.copyOf(tags);
            var scores=new HashMap<String,Integer>();
            root.getAsJsonObject("existingScores").entrySet().forEach(entry->scores.put(entry.getKey(),entry.getValue().getAsInt()));
            SCORES=Map.copyOf(scores);
        }catch(java.io.IOException error){throw new ExceptionInInitializerError(error);}
    }
    private LbcMatchReset(){}
    /** Only round-local counters and tags. Never transfer account balances, permissions or achievements. */
    public static void takeOver(GameController game,ServerPlayer player,ServerPlayer bot){
        player(game,player);
        for(var tag:bot.entityTags())if(TAGS.contains(tag))player.entityTags().add(tag);
        // A subsequent respawn must remove the bot's level-up layer before applying the human build.
        var mana=game.items().mana();
        for(var name:List.of("levelup_mana_delta","levelup_manamax_delta","levelup_manaregen_delta","manaregen_visual"))
            mana.score(player,name).set(mana.hudValue(bot,name));
        var board=game.server().getScoreboard();
        for(var name:SCORES.keySet()){
            var objective=board.getObjective(name);
            if(objective==null)continue;
            var score=board.getPlayerScoreInfo(bot,objective);
            if(score!=null)board.getOrCreatePlayerScore(player,objective,true).set(score.value());
        }
    }
    public static void player(GameController game,ServerPlayer player){
        player.entityTags().removeAll(TAGS);
        var board=game.server().getScoreboard();
        for(var entry:SCORES.entrySet()){
            var objective=board.getObjective(entry.getKey());
            if(objective!=null&&board.getPlayerScoreInfo(player,objective)!=null)
                board.getOrCreatePlayerScore(player,objective,true).set(entry.getValue());
        }
    }
    public static void all(GameController game){for(var player:game.server().getPlayerList().getPlayers())player(game,player);}
}
