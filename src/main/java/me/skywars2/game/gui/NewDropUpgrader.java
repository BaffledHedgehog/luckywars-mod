package me.skywars2.game.gui;

import com.google.gson.Gson;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.WeakHashMap;
import me.skywars2.game.GameController;
import me.skywars2.game.gui.loadouts.LbcLoadouts;
import me.skywars2.game.match.checkpoints.MatchValueSnapshot;
import me.skywars2.game.players.NewYearDrops;
import me.skywars2.game.skills.levelups.Santofact;
import me.skywars2.game.skills.levelups.SantofactMath;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.CommonButtonData;
import net.minecraft.server.dialog.CommonDialogData;
import net.minecraft.server.dialog.DialogAction;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.NoticeDialog;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.dialog.body.DialogBody;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStackTemplate;
import me.skywars2.game.players.PlayerStore;

/** Native two-column dialogs. Offers contain quality only, never a pre-rolled output. */
public final class NewDropUpgrader {
    private static final Gson JSON=new Gson();
    private static final int PAGE_SIZE=8;
    private final GameController game;
    private final Map<ServerPlayer,Session> sessions=new WeakHashMap<>();
    private final Set<UUID> active=new LinkedHashSet<>();
    private final Map<UUID,Decoded> pendingCache=new HashMap<>();
    private final Map<ServerPlayer,NewDropRoulette.Frame> renderedFrames=new WeakHashMap<>();
    private record Decoded(String source,Pending pending) {}
    public record Pending(int version,String token,String input,double inputQuality,double targetQuality,
                          NewYearDrops.Drop output,int phase) {
        public Pending {
            UUID.fromString(token);UUID.fromString(input);
            SantofactMath.chance(inputQuality,targetQuality);
            if((version!=1 && version!=2) || phase<0 || phase>=NewDropRoulette.duration(version) || output!=null &&
                    (!NewYearDrops.ARTIFACT.equals(output.kind()) || Math.abs(output.artifact().quality()-targetQuality)>1e-7))
                throw new IllegalArgumentException("Malformed committed upgrade; retain for repair");
        }
    }
    private record Session(String token,String epoch,int page,List<NewYearDrops.Drop> visible,
                           NewYearDrops.Drop input,double target) {}
    public record Receipt(String token,String input,double inputQuality,double targetQuality,
                          boolean success,String output) {}
    public NewDropUpgrader(GameController game){this.game=game;}

    private boolean allowed(ServerPlayer player){
        return game.server().getPlayerList().getPlayer(player.getUUID())==player
                && game.canUseMenus(player) && !game.items().actionsBlocked(player);
    }
    private static ActionButton button(Component label,Component hint,Identifier id){
        return new ActionButton(new CommonButtonData(label,Optional.ofNullable(hint),150),
                id==null?Optional.empty():Optional.of(new StaticAction(new ClickEvent.Custom(id,Optional.empty()))));
    }
    private static Identifier action(Session session,String verb,int index){
        return Identifier.parse("skywars2:new_drop/"+session.token()+"/"+verb+"/"+index);
    }
    private static CommonDialogData common(List<DialogBody> body){
        return new CommonDialogData(Component.translatable("skywars2.upgrader.name"),Optional.empty(),
                true,false,DialogAction.CLOSE,body,List.of());
    }
    public void open(ServerPlayer player){show(player,0,null,Double.NaN);}

    private List<NewYearDrops.Drop> inputs(ServerPlayer player) {
        return NewYearDrops.read(game.players().get(player.getUUID())).stream()
                .filter(d->NewYearDrops.ARTIFACT.equals(d.kind())).toList();
    }
    public boolean hasInputs(ServerPlayer player){return !inputs(player).isEmpty();}

    private static PlainMessage help() {
        return new PlainMessage(Component.translatable("skywars2.upgrader.help")
                .withStyle(style->style.withColor(ChatFormatting.AQUA).withItalic(false)),310);
    }
    private static PlainMessage emptyMessage() {
        return new PlainMessage(Component.translatable("skywars2.upgrader.empty")
                .withStyle(style->style.withColor(ChatFormatting.RED).withItalic(false)),310);
    }
    private static ActionButton close(Session session) {
        return button(Component.translatable("skywars2.upgrader.back"),null,action(session,"close",0));
    }

    private void show(ServerPlayer player,int page,NewYearDrops.Drop input,double target){
        if(!allowed(player))return;
        var profile=game.players().get(player.getUUID());
        try {
            if(!profile.newYearUpgradePending.isEmpty()) {
                active.add(player.getUUID());showProgress(player,readPending(player));return;
            }
            var all=inputs(player);
            page=Math.clamp(page,0,Math.max(0,(all.size()-1)/PAGE_SIZE));
            var visible=List.copyOf(all.subList(Math.min(page*PAGE_SIZE,all.size()),Math.min((page+1)*PAGE_SIZE,all.size())));
            if(input!=null && !input.equals(NewYearDrops.find(profile,input.id()))){input=null;target=Double.NaN;}
            var session=new Session(UUID.randomUUID().toString(),game.items().epoch(),page,visible,input,target);
            sessions.put(player,session);
            var body=new ArrayList<DialogBody>();
            body.add(help());
            if(input!=null&&Double.isFinite(target)) {
                body.add(NewDropRoulette.body(new NewDropRoulette.Frame(
                        NewDropRoulette.sector(SantofactMath.chance(input.artifact().quality(),target)),0)));
                body.add(rouletteCaption(input.artifact().quality(),target));
            }
            var actions=new ArrayList<ActionButton>();
            if(all.isEmpty())body.add(emptyMessage());
            else {
                Component chosen=input==null?Component.translatable("skywars2.upgrader.choose_input")
                        :Component.translatable("skywars2.upgrader.selected_input",SantofactIcons.number(input.artifact().quality()));
                actions.add(button(chosen,null,action(session,"inputs",0)));
                Component desired=Component.translatable("skywars2.upgrader.choose_output");
                if(input!=null&&Double.isFinite(target))desired=Component.translatable("skywars2.upgrader.selected_output",
                        SantofactIcons.number(target),SantofactIcons.number(100*SantofactMath.chance(input.artifact().quality(),target)));
                actions.add(button(desired,null,input==null?null:action(session,"targets",0)));
                if(input!=null&&Double.isFinite(target))actions.add(button(Component.translatable("skywars2.upgrader.confirm"),
                        Component.translatable("skywars2.upgrader.consumed"),action(session,"roll",0)));
            }
            actions.add(close(session));
            player.openDialog(Holder.direct(new MultiActionDialog(common(body),actions,Optional.empty(),2)));
        } catch(RuntimeException invalid){failure(player,invalid);}
    }

    /** Separate selectors keep the left/right overview compact without fake grid buttons. */
    private void showInputs(ServerPlayer player,Session previous,int requestedPage) {
        var all=inputs(player);
        if(all.isEmpty()){show(player,0,null,Double.NaN);return;}
        int page=Math.clamp(requestedPage,0,(all.size()-1)/PAGE_SIZE);
        var visible=List.copyOf(all.subList(page*PAGE_SIZE,Math.min((page+1)*PAGE_SIZE,all.size())));
        var next=new Session(UUID.randomUUID().toString(),game.items().epoch(),page,visible,previous.input(),previous.target());
        sessions.put(player,next);var actions=new ArrayList<ActionButton>();
        for(int row=0;row<visible.size();row++)actions.add(button(Component.translatable("skywars2.upgrader.input_option",
                page*PAGE_SIZE+row+1,SantofactIcons.number(visible.get(row).artifact().quality())),null,action(next,"pick",row)));
        if(page>0)actions.add(button(Component.translatable("skywars2.santofact.previous"),null,action(next,"input_page",page-1)));
        if((page+1)*PAGE_SIZE<all.size())actions.add(button(Component.translatable("skywars2.santofact.next"),null,action(next,"input_page",page+1)));
        actions.add(button(Component.translatable("skywars2.upgrader.overview"),null,action(next,"page",page)));
        actions.add(close(next));
        player.openDialog(Holder.direct(new MultiActionDialog(common(List.of(help())),actions,Optional.empty(),1)));
    }
    private void showTargets(ServerPlayer player,Session previous) {
        if(previous.input()==null)return;
        var next=new Session(UUID.randomUUID().toString(),game.items().epoch(),previous.page(),previous.visible(),previous.input(),previous.target());
        sessions.put(player,next);var actions=new ArrayList<ActionButton>();
        for(int mode=0;mode<4;mode++) {
            double quality=previous.input().artifact().quality();
            double target=mode==3?1000:SantofactMath.target(quality,new int[]{2,5,10}[mode]);
            Component label=mode==3?Component.translatable("skywars2.upgrader.maximum")
                    :Component.translatable("skywars2.upgrader.multiplier",new int[]{2,5,10}[mode]);
            actions.add(button(Component.translatable("skywars2.upgrader.target",label,SantofactIcons.number(target),
                    SantofactIcons.number(100*SantofactMath.chance(quality,target))),null,action(next,"target",mode)));
        }
        actions.add(button(Component.translatable("skywars2.upgrader.overview"),null,action(next,"page",previous.page())));
        actions.add(close(next));
        player.openDialog(Holder.direct(new MultiActionDialog(common(List.of(help())),actions,Optional.empty(),1)));
    }

    public void click(ServerPlayer player,Identifier id){
        try { handleClick(player,id); }
        catch(RuntimeException invalid) { failure(player,invalid); }
    }

    private void handleClick(ServerPlayer player,Identifier id){
        if(!allowed(player))return;
        Session session=sessions.get(player);String[] path=id.getPath().split("/");
        if(session==null || path.length!=4 || !path[0].equals("new_drop") || !path[1].equals(session.token())
                || !game.items().epoch().equals(session.epoch()))return;
        final int index;
        try{index=Integer.parseInt(path[3]);}catch(NumberFormatException invalid){return;}
        switch(path[2]) {
            case "inputs" -> showInputs(player,session,session.page());
            case "input_page" -> {if(index>=0)showInputs(player,session,index);}
            case "targets" -> showTargets(player,session);
            case "pick" -> {if(index>=0&&index<session.visible().size())show(player,session.page(),session.visible().get(index),Double.NaN);}
            case "target" -> {
                if(session.input()==null||index<0||index>3)return;
                double quality=session.input().artifact().quality();
                show(player,session.page(),session.input(),index==3?1000:SantofactMath.target(quality,new int[]{2,5,10}[index]));
            }
            case "page" -> {if(index>=0)show(player,index,session.input(),session.target());}
            case "close", "back" -> {sessions.remove(player);renderedFrames.remove(player);player.closeContainer();}
            case "roll" -> {if(index==0)attempt(player,session);}
            default -> { }
        }
    }

    private void attempt(ServerPlayer player,Session session){
        if(session.input()==null || !Double.isFinite(session.target()))return;
        var profile=game.players().get(player.getUUID());
        if(!profile.newYearUpgradePending.isEmpty()){open(player);return;}
        if(!session.input().equals(NewYearDrops.find(profile,session.input().id())))return;
        // Consume the capability before any RNG or persistence. Repeated packets cannot
        // reroll either outcome or hidden effects, even while the old dialog is visible.
        sessions.remove(player);
        var before=new MatchValueSnapshot(profile);
        try {
            double chance=SantofactMath.chance(session.input().artifact().quality(),session.target());
            boolean success=player.getRandom().nextDouble()<chance;
            var result=success?NewYearDrops.Drop.artifact(Santofact.generate(new Random(player.getRandom().nextLong()),
                    session.target(),trait->SantofactIcons.supported(player,trait)).withUniqueIdentity()):null;
            NewYearDrops.replace(profile,session.input().id(),null);
            writePending(player,new Pending(2,session.token(),session.input().id(),session.input().artifact().quality(),
                    session.target(),result,0));
            game.players().saveAtomic();
        } catch(IOException|RuntimeException failure){before.restore();pendingCache.remove(player.getUUID());failure(player,failure);return;}
        // Projection is after the canonical commit; failure here must never refund a committed attempt.
        if(game.playing()&&game.menus().debugAccess(player))
            game.lbc().refreshDebugSelection(player,LbcLoadouts.Kind.LEVELUPS);
        active.add(player.getUUID());showProgress(player,readPending(player));
    }

    public void joined(ServerPlayer player) {
        left(player);
        if(!game.players().get(player.getUUID()).newYearUpgradePending.isEmpty())active.add(player.getUUID());
    }
    public void left(ServerPlayer player) {
        active.remove(player.getUUID());pendingCache.remove(player.getUUID());sessions.remove(player);renderedFrames.remove(player);
    }
    private Pending readPending(ServerPlayer player) {
        String source=game.players().get(player.getUUID()).newYearUpgradePending;
        if(source.isEmpty())return null;
        var cached=pendingCache.get(player.getUUID());
        if(cached!=null && cached.source()==source)return cached.pending();
        var result=JSON.fromJson(source,Pending.class);
        if(result==null)throw new IllegalStateException("Missing committed upgrade");
        pendingCache.put(player.getUUID(),new Decoded(source,result));return result;
    }
    private void writePending(ServerPlayer player,Pending pending) {
        String source=pending==null?"":JSON.toJson(pending);
        game.players().get(player.getUUID()).newYearUpgradePending=source;
        if(pending==null)pendingCache.remove(player.getUUID());
        else pendingCache.put(player.getUUID(),new Decoded(source,pending));
    }
    /** One service advance per game tick. UI refresh never advances or rerolls this journal. */
    public void tick() {
        for(var id:List.copyOf(active)) {
            var player=game.server().getPlayerList().getPlayer(id);
            if(player==null){active.remove(id);pendingCache.remove(id);continue;}
            if(game.items().timeStop().stopped(player.level()))continue;
            var profile=game.players().get(id);
            var before=new MatchValueSnapshot(profile);
            Pending settled=null;
            try {
                var pending=readPending(player);
                if(pending==null){active.remove(id);continue;}
                if(pending.phase()<NewDropRoulette.duration(pending.version())-1) {
                    var next=new Pending(pending.version(),pending.token(),pending.input(),pending.inputQuality(),pending.targetQuality(),
                            pending.output(),pending.phase()+1);
                    writePending(player,next);
                    if(sessions.containsKey(player) && allowed(player)
                            && !NewDropRoulette.frame(next).equals(renderedFrames.get(player)))showProgress(player,next);
                    continue;
                }
                if(pending.output()!=null)NewYearDrops.grant(profile,pending.output());
                profile.newYearUpgradeReceipt=JSON.toJson(new Receipt(pending.token(),pending.input(),pending.inputQuality(),
                        pending.targetQuality(),pending.output()!=null,pending.output()==null?"":pending.output().id()));
                writePending(player,null);game.players().saveAtomic();active.remove(id);
                settled=pending;
            } catch(IOException|RuntimeException failure) {
                // A failed settlement keeps the committed outcome and debit, never a new roll.
                before.restore();pendingCache.remove(id);active.remove(id);failure(player,failure);
            }
            // A failed dialog projection must never undo an already durable payout.
            if(settled!=null) {
                try {present(player,settled);}
                catch(RuntimeException failure){failure(player,failure);}
            }
        }
    }
    private void showProgress(ServerPlayer player,Pending pending) {
        var viewer=sessions.get(player);
        if(viewer==null || viewer.input()!=null) {
            viewer=new Session(UUID.randomUUID().toString(),game.items().epoch(),0,List.of(),null,Double.NaN);
            sessions.put(player,viewer);
        }
        var frame=NewDropRoulette.frame(pending);
        player.openDialog(Holder.direct(new NoticeDialog(common(List.of(
                NewDropRoulette.body(frame),rouletteCaption(pending.inputQuality(),pending.targetQuality()),
                new PlainMessage(Component.translatable("skywars2.upgrader.spinning")
                        .withStyle(ChatFormatting.AQUA),310))),close(viewer))));
        renderedFrames.put(player,frame);
    }
    private static PlainMessage rouletteCaption(double input,double target) {
        return new PlainMessage(Component.translatable("skywars2.upgrader.roulette_chance",
                SantofactIcons.number(100*SantofactMath.chance(input,target)))
                .withStyle(style->style.withColor(ChatFormatting.GOLD).withItalic(false)),310);
    }
    private void present(ServerPlayer player,Pending pending) {
        var result=pending.output();
        renderedFrames.remove(player);
        player.sendSystemMessage(Component.translatable(result==null?"skywars2.upgrader.lost":"skywars2.upgrader.success"));
        if(!allowed(player)||!sessions.containsKey(player))return;
        var body=new ArrayList<DialogBody>();
        body.add(NewDropRoulette.body(NewDropRoulette.frame(pending)));
        body.add(new PlainMessage(Component.translatable(result==null?"skywars2.upgrader.lost":"skywars2.upgrader.success"),310));
        if(result!=null) {
            var stack=SantofactIcons.artifact(result);var text=stack.getHoverName().copy();
            body.add(new ItemBody(ItemStackTemplate.fromNonEmptyStack(stack,1),Optional.empty(),false,true,32,32));
            for(var line:stack.get(net.minecraft.core.component.DataComponents.LORE).lines())text.append("\n").append(line);
            body.add(new PlainMessage(text,310));
        }
        var next=new Session(UUID.randomUUID().toString(),game.items().epoch(),0,List.of(),null,Double.NaN);
        sessions.put(player,next);
        player.openDialog(Holder.direct(new MultiActionDialog(common(body),
                List.of(button(Component.translatable("skywars2.upgrader.again"),null,action(next,"page",0)),
                        close(next)),Optional.empty(),2)));
    }
    private static void failure(ServerPlayer player,Exception failure){
        System.err.println("New Drop retained committed inventory: "+failure.getClass().getSimpleName());
        player.sendSystemMessage(Component.translatable("commands.generic.failed"));
    }
}
