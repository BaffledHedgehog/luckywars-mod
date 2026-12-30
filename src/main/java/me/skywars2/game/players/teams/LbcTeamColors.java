package me.skywars2.game.players.teams;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import me.skywars2.game.gui.hud.LbcNameplates;
import me.skywars2.game.match.MatchSettings;

import java.util.Optional;
import net.minecraft.world.scores.TeamColor;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.Team;
import me.skywars2.game.GameController;

/** Source scoreboard colors and temporary, mutually hostile solo memberships. */
public final class LbcTeamColors {
    private static final List<TeamColor> PALETTE=List.of(TeamColor.AQUA,TeamColor.BLACK,
            TeamColor.BLUE,TeamColor.DARK_AQUA,TeamColor.DARK_BLUE,TeamColor.DARK_GRAY,
            TeamColor.DARK_GREEN,TeamColor.DARK_PURPLE,TeamColor.DARK_RED,TeamColor.GOLD,
            TeamColor.GRAY,TeamColor.GREEN,TeamColor.LIGHT_PURPLE,TeamColor.RED,
            TeamColor.WHITE,TeamColor.YELLOW);
    private record Assignment(PlayerTeam original,PlayerTeam temporary){}
    private record Departure(Assignment assignment,PlayerTeam actual){}
    private final Scoreboard board;
    private boolean bedwars;
    private final Map<String,Assignment> assignments=new LinkedHashMap<>();
    private final Map<String,Departure> departed=new LinkedHashMap<>();
    private final Set<PlayerTeam> temporaryTeams=new LinkedHashSet<>();

    private final String prefix;
    public LbcTeamColors(Scoreboard board){this(board, -1);}
    public LbcTeamColors(Scoreboard board,int room){
        this.board=board;
        this.prefix=room<0 || room==1 ? "" : "lw" + room + "_";
    }

    public String name(int number) { return prefix + number; }
    public int number(String name) {
        if (!name.startsWith(prefix)) return 0;
        try { return Integer.parseInt(name.substring(prefix.length())); }
        catch (NumberFormatException ignored) { return 0; }
    }
    public record Checkpoint(Map<String,Assignment> assignments,Map<String,Departure> departed,Set<PlayerTeam> temporaryTeams,boolean bedwars){}
    public Checkpoint checkpoint(){return new Checkpoint(new LinkedHashMap<>(assignments),new LinkedHashMap<>(departed),new LinkedHashSet<>(temporaryTeams),bedwars);}
    public void restore(Checkpoint image){assignments.clear();assignments.putAll(image.assignments);departed.clear();departed.putAll(image.departed);temporaryTeams.clear();temporaryTeams.addAll(image.temporaryTeams);bedwars=image.bedwars;}
    public static TeamColor color(int number){return PALETTE.get(Math.floorMod(number-1,PALETTE.size()));}
    public void ensurePalette(){
        for(int number=1;number<=32;number++){
            String name=name(number);var team=board.getPlayerTeam(name);
            if(team==null){team=board.addPlayerTeam(name);sourceMetadata(team);}
            var expected = Optional.of(color(number));
            if (!active() && !expected.equals(team.getColor())) team.setColor(expected);
        }
    }
    private static void sourceMetadata(PlayerTeam team){
        team.setSeeFriendlyInvisibles(false);
        team.setDeathMessageVisibility(Team.Visibility.ALWAYS);
        // Source leaves friendly fire, collision and name tags at vanilla defaults.
    }
    public void begin(List<ServerPlayer> participants){
        try (var names = LbcNameplates.batch(board)) {
            stop();ensurePalette();
            var colors=new java.util.ArrayList<>(PALETTE);
            var random=participants.isEmpty()?null:participants.getFirst().level().getRandom();
            for(int i=0;i<participants.size();i++){
                if(i%colors.size()==0)for(int j=colors.size()-1;j>0;j--){
                    int other=random.nextInt(j+1);var value=colors.get(j);colors.set(j,colors.get(other));colors.set(other,value);
                }
                var player=participants.get(i);String name=player.getScoreboardName();var original=board.getPlayersTeam(name);
                var team=i<32?board.getPlayerTeam(name(i+1)):null;
                // Never put a solo participant beside an unrelated player or entity.
                if(team==null||!team.getPlayers().isEmpty()){
                    String base="swrg_s"+player.getUUID().toString().replace("-","").substring(0,8),candidate=base;
                    int suffix=0;while(board.getPlayerTeam(candidate)!=null)candidate=base+(++suffix);
                    team=board.addPlayerTeam(candidate);sourceMetadata(team);team.setColor(Optional.of(color(i+1)));temporaryTeams.add(team);
                }
                var tint = Optional.of(colors.get(i % colors.size()));
                if (!tint.equals(team.getColor())) team.setColor(tint);
                assignments.put(name,new Assignment(original,team));board.addPlayerToTeam(name,team);
            }
            prefixes();
        }
    }
    /** Real BedWars participants may share the same source numeric team; lobby choices remain restorable. */
    public void beginBedwars(List<ServerPlayer> participants,Map<java.util.UUID,Integer> selected){
        try (var names = LbcNameplates.batch(board)) {
            for(var player:participants){var number=selected.get(player.getUUID());if(number==null||number<1||number>16)
                throw new IllegalArgumentException("BedWars requires a complete source team assignment");}
            stop();ensurePalette();bedwars=true;
            for(var player:participants){String name=player.getScoreboardName();var original=board.getPlayersTeam(name);
                var team=board.getPlayerTeam(name(selected.get(player.getUUID())));
                assignments.put(name,new Assignment(original,team));board.addPlayerToTeam(name,team);}
            prefixes();
        }
    }
    private void prefixes(){
        var game=me.skywars2.SkyWars2.game();
        if(game!=null)MatchSettings.prefixes(game,assignments.values().stream().map(Assignment::temporary).toList());
    }
    public PlayerTeam assigned(ServerPlayer player){var assignment=assignments.get(player.getScoreboardName());return assignment==null?null:assignment.temporary();}
    public PlayerTeam original(ServerPlayer player){var assignment=assignments.get(player.getScoreboardName());return assignment==null?null:assignment.original();}
    public boolean active(){return !assignments.isEmpty();}
    /** Keep the bot's match team, but restore the human's own team at round end. */
    public void takeOver(ServerPlayer player,ServerPlayer bot){
        String name=player.getScoreboardName();
        var target=board.getPlayersTeam(bot.getScoreboardName());
        if(target==null)target=assigned(bot);
        if(target==null){rejoin(player);return;}
        var old=assignments.get(name);
        var prior=departed.remove(name);
        if(old==null&&prior!=null)old=prior.assignment();
        assignments.put(name,new Assignment(old==null?board.getPlayersTeam(name):old.original(),target));
        board.addPlayerToTeam(name,target);
    }
    public void leave(ServerPlayer player){
        String name=player.getScoreboardName();
        if(!assignments.isEmpty()||!departed.isEmpty())
            departed.put(name,new Departure(assignments.get(name),board.getPlayersTeam(name)));
        restore(name);removeEmptyTemporaryTeams();
    }
    /** Reattach the match team after elimination or a deliberate operator return after reconnect. */
    public void rejoin(ServerPlayer player){
        String name=player.getScoreboardName();var previous=departed.remove(name);
        var assignment=previous==null?assignments.get(name):previous.assignment();
        PlayerTeam wanted=previous==null?board.getPlayersTeam(name):previous.actual();
        if(wanted==null&&assignment!=null)wanted=assignment.temporary();
        if(wanted!=null){
            PlayerTeam restored;
            if(bedwars){
                // A whole-world rewind may replace a native team object. Keep the canonical number,
                // never create a mutually hostile solo fallback or a suffixed BedWars team.
                if(number(wanted.getName()) < 1 || number(wanted.getName()) > 16)return;
                ensurePalette();restored=board.getPlayerTeam(wanted.getName());
            }else restored=residentTeam(wanted);
            board.addPlayerToTeam(name,restored);
            if(assignment!=null&&wanted==assignment.temporary())
                assignments.put(name,new Assignment(assignment.original(),restored));
            return;
        }
        if(bedwars)return; // Root match membership must assign a BedWars team before an operator return.
        // A late operator has no previous solo team; allocate one without joining another player.
        ensurePalette();PlayerTeam team=null;
        for(int number=1;number<=32;number++)if(board.getPlayerTeam(name(number)).getPlayers().isEmpty()){
            team=board.getPlayerTeam(name(number));break;
        }
        if(team==null){
            String base="swrg_s"+player.getUUID().toString().replace("-","").substring(0,8),candidate=base;
            for(int suffix=1;board.getPlayerTeam(candidate)!=null;suffix++)candidate=base+suffix;
            team=board.addPlayerTeam(candidate);sourceMetadata(team);team.setColor(Optional.of(color(assignments.size()+1)));temporaryTeams.add(team);
        }
        assignments.put(name,new Assignment(null,team));board.addPlayerToTeam(name,team);
    }
    private PlayerTeam residentTeam(PlayerTeam previous){
        if(board.getPlayerTeam(previous.getName())==previous)return previous;
        String name=previous.getName(),base=name;
        for(int suffix=1;board.getPlayerTeam(name)!=null;suffix++)name=base+"_"+suffix;
        var restored=board.addPlayerTeam(name);
        restored.setColor(previous.getColor());restored.setDisplayName(previous.getDisplayName());
        restored.setPlayerPrefix(previous.getPlayerPrefix());restored.setPlayerSuffix(previous.getPlayerSuffix());
        restored.setAllowFriendlyFire(previous.isAllowFriendlyFire());restored.setSeeFriendlyInvisibles(previous.canSeeFriendlyInvisibles());
        restored.setDeathMessageVisibility(previous.getDeathMessageVisibility());restored.setNameTagVisibility(previous.getNameTagVisibility());
        restored.setCollisionRule(previous.getCollisionRule());
        temporaryTeams.add(restored);return restored;
    }
    private void restore(String name){
        var assignment=assignments.remove(name);if(assignment==null)return;
        // Preserve a deliberate external reassignment made during the match.
        if(board.getPlayersTeam(name)!=assignment.temporary())return;
        board.removePlayerFromTeam(name,assignment.temporary());
        var original=assignment.original();
        if(original!=null&&board.getPlayerTeam(original.getName())==original)board.addPlayerToTeam(name,original);
    }
    private void removeEmptyTemporaryTeams(){
        for(var team:List.copyOf(temporaryTeams))if(team.getPlayers().isEmpty()){
            if(board.getPlayerTeam(team.getName())==team)board.removePlayerTeam(team);temporaryTeams.remove(team);
        }
    }
    public void stop() {
        try (var names = LbcNameplates.batch(board)) {
            for (String name : List.copyOf(assignments.keySet())) restore(name);
            removeEmptyTemporaryTeams();
            temporaryTeams.clear();
            departed.clear();
            bedwars = false;
        }
    }
}
