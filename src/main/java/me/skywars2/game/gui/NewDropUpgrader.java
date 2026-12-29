package me.skywars2.game.gui;

import com.google.gson.Gson;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.WeakHashMap;
import me.skywars2.game.GameController;
import me.skywars2.game.gui.loadouts.LbcLoadouts;
import me.skywars2.game.gui.builds.GameBuilds;
import me.skywars2.game.items.loot.LbcDropRequests;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.dialog.Input;
import net.minecraft.server.dialog.action.CustomAll;
import net.minecraft.server.dialog.input.NumberRangeInput;
import me.skywars2.game.match.checkpoints.MatchValueSnapshot;
import me.skywars2.game.players.NewYearDrops;
import me.skywars2.game.skills.levelups.Santofact;
import me.skywars2.game.skills.levelups.SantofactMath;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundClearDialogPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.CommonButtonData;
import net.minecraft.server.dialog.CommonDialogData;
import net.minecraft.server.dialog.DialogAction;
import net.minecraft.server.dialog.ConfirmationDialog;
import net.minecraft.server.dialog.NoticeDialog;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.dialog.body.DialogBody;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.server.level.ServerPlayer;

/** One native canvas for inventory, hidden-quality offers and the committed roulette. */
public final class NewDropUpgrader {
    private static final Gson JSON=new Gson();
    private static final int PAGE_SIZE=NewDropCanvas.PAGE_SIZE;
    // Keep catalog IDs stable for icons and actions. Only the displayed order is sorted.
    private static final List<Integer> OFFER_ORDER=offerOrder();
    private static List<Integer> offerOrder(){
        var catalog=NewYearDrops.fixedOutputs();
        var modes=new ArrayList<>(List.of(0,1,2,3));
        for(int i=0;i<catalog.size();i++)modes.add(i+4);
        modes.subList(4,modes.size()).sort(Comparator.comparingDouble(id->catalog.get(id-4).quality()));
        return List.copyOf(modes);
    }
    private final GameController game;
    private final Map<ServerPlayer,Session> sessions=new WeakHashMap<>();
    // Keep only browsing state across dialog closes, never an old click token or deposit.
    private record Browsing(int page,int offers,int mode) {}
    private final Map<ServerPlayer,Browsing> browsing=new WeakHashMap<>();
    private final Set<UUID> active=new LinkedHashSet<>();
    private final Map<UUID,Decoded> pendingCache=new HashMap<>();
    private final Map<ServerPlayer,NewDropRoulette.Frame> renderedFrames=new WeakHashMap<>();
    private final Map<ServerPlayer,Reward> rewards=new WeakHashMap<>();
    private record Reward(Set<String> keys,NewDropRoulette.Frame finalFrame,boolean caption) {}
    private record Decoded(String source,Pending pending,double mean) {
        Decoded(String source,Pending pending){
            this(source,pending,meanChance(pending));
        }
        private static double meanChance(Pending pending){
            double mean=0;
            for(int i=0;i<pending.size();i++){
                var roll=pending.roll(i);
                mean+=(SantofactMath.chance(roll.inputQuality(),roll.targetQuality())-mean)/(i+1);
            }
            return mean;
        }
    }
    public record Roll(String input,double inputQuality,double targetQuality,NewYearDrops.Drop output) {
        public Roll {
            UUID.fromString(input);
            SantofactMath.chance(inputQuality,targetQuality);
            if(output!=null&&Math.abs(output.quality()-targetQuality)>1e-7)
                throw new IllegalArgumentException("Invalid frozen reward");
        }
    }
    // Keep v1/v2 fields intact. Only series carry additional rolls. Validate this
    // immutable list once on creation/recovery, never once per animation tick.
    public record Series(List<Roll> rest) {
        public Series {
            rest=List.copyOf(rest);
            if(rest.isEmpty())throw new IllegalArgumentException("Empty series");
        }
    }
    public record Pending(int version,String token,String input,double inputQuality,double targetQuality,
                          NewYearDrops.Drop output,int phase,Series series) {
        public Pending(int version,String token,String input,double inputQuality,double targetQuality,
                       NewYearDrops.Drop output,int phase) {
            this(version,token,input,inputQuality,targetQuality,output,phase,null);
        }
        public Pending {
            UUID.fromString(token);UUID.fromString(input);
            SantofactMath.chance(inputQuality,targetQuality);
            if(version<1||version>3||(version==3)!=(series!=null)||phase<0||
                    (version!=3&&phase>=NewDropRoulette.duration(version))||
                    (phase==0&&output!=null&&Math.abs(output.quality()-targetQuality)>1e-7))
                throw new IllegalArgumentException("Malformed committed upgrade; retain for repair");
        }
        public int size(){return series==null?1:1+series.rest().size();}
        public Roll roll(int index){
            return index==0?new Roll(input,inputQuality,targetQuality,output):series.rest().get(index-1);
        }
        public Object planKey(){return token;}
        Pending next(){return new Pending(version,token,input,inputQuality,targetQuality,output,phase+1,series);}
    }
    private record Slot(NewYearDrops.Drop item,int copies,double quality) {}
    private record Inventory(List<NewYearDrops.Drop> source,List<Slot> slots) {}
    private final Map<ServerPlayer,Inventory> inventories=new WeakHashMap<>();
    private record Selection(List<Slot> slots,Set<String> ids,int threshold) {
        boolean includes(NewYearDrops.Drop item){return ids.contains(item.id());}
        double chance(int mode) {
            return slots.stream().mapToDouble(slot->SantofactMath.chance(slot.quality(),target(slot.quality(),mode))).average().orElseThrow();
        }
    }
    private record Session(String token,String epoch,int page,List<Slot> visible,
                           NewYearDrops.Drop input,double target,int mode,int offers,
                           Selection selection,int limit,int initial,int cutoff) {
        boolean ready(){return input!=null&&Double.isFinite(target);}
        double chance(){return selection==null?SantofactMath.chance(input.quality(),target):selection.chance(mode);}
        Session renew(int quality){
            return new Session(UUID.randomUUID().toString(),epoch,page,visible,input,target,mode,offers,selection,limit,initial,quality);
        }
    }
    private static final int UNLOCK_AT=10;
    private static final int DEFAULT_CUTOFF=10, MAX_CUTOFF=30;
    public record Receipt(String token,String input,double inputQuality,double targetQuality,
                          boolean success,String output,Integer singles) {}

    // Older receipts existed only after a paid roll. Their absent counter grants
    // access immediately. New progress is saved atomically with the same receipt.
    private int progress(ServerPlayer player){
        String source=game.players().get(player.getUUID()).newYearUpgradeReceipt;
        if(source==null||source.isBlank())return 0;
        try{
            var last=JSON.fromJson(source,Receipt.class);
            if(last==null||last.token()==null||last.input()==null)return 0;
            return last.singles()==null?UNLOCK_AT:Math.clamp(last.singles(),0,UNLOCK_AT);
        }catch(RuntimeException malformed){return 0;}
    }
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
        return common(body,List.of());
    }
    private static CommonDialogData common(List<DialogBody> body,List<Input> inputs){
        return new CommonDialogData(Component.translatable("skywars2.upgrader.name"),Optional.empty(),
                true,false,DialogAction.NONE,body,inputs);
    }
    public void open(ServerPlayer player){
        if(!allowed(player))return;
        int initialPage=0;
        if(!hasInputs(player)&&game.players().get(player.getUUID()).newYearUpgradePending.isEmpty()) {
            returnToCases(player);return;
        }
        if(game.players().get(player.getUUID()).newYearUpgradePending.isEmpty()) {
            // The existing durable receipt restores the latest surviving reward's mark.
            try {
                var receipt=JSON.fromJson(game.players().get(player.getUUID()).newYearUpgradeReceipt,Receipt.class);
                var won=receipt!=null&&receipt.success()?NewYearDrops.find(game.players().get(player.getUUID()),receipt.output()):null;
                if(won!=null) {
                    rewards.put(player,new Reward(Set.of(slotKey(won)),new NewDropRoulette.Frame(0,0),false));
                    initialPage=pageOf(inputs(player),won);
                }
            } catch(RuntimeException ignored) { /* Cosmetic history never repairs or changes inventory. */ }
            NewDropAudio.opening(player);
        } else NewDropAudio.stopAll(player);
        var saved=browsing.get(player);
        if(saved==null)show(player,initialPage,null,Double.NaN);
        else show(player,saved.page(),null,Double.NaN,saved.mode(),saved.offers());
    }

    private void closeViewer(ServerPlayer player) {
        sessions.remove(player);renderedFrames.remove(player);rewards.remove(player);NewDropAudio.stopMoving(player);
        player.connection.send(ClientboundClearDialogPacket.INSTANCE);player.closeContainer();
    }
    private void returnToCases(ServerPlayer player) {
        closeViewer(player);
        if(allowed(player))game.menus().open(player,GameMenus.Page.CASES);
    }

    private static String slotKey(NewYearDrops.Drop drop) {
        return NewYearDrops.ARTIFACT.equals(drop.kind())?drop.id():drop.kind();
    }
    private static int pageOf(List<Slot> slots,NewYearDrops.Drop drop) {
        String key=slotKey(drop);
        for(int i=0;i<slots.size();i++)if(key.equals(slotKey(slots.get(i).item())))return i/PAGE_SIZE;
        return 0;
    }
    private List<Slot> inputs(ServerPlayer player) {
        // NewYearDrops.read returns the same immutable snapshot until a write.
        // Parse each artifact quality once, never inside the sort comparator.
        var source=NewYearDrops.read(game.players().get(player.getUUID()));
        var cached=inventories.get(player);
        if(cached!=null&&cached.source()==source)return cached.slots();
        var slots=new LinkedHashMap<String,Slot>();
        for(var drop:source)if(drop.depositable()) {
            slots.compute(slotKey(drop),(key,slot)->slot==null
                    ?new Slot(drop,1,drop.quality()):new Slot(drop,slot.copies()+1,slot.quality()));
        }
        // Stable ties keep acquisition order. Spend the newest copy in each stack.
        var sorted=slots.values().stream().sorted(Comparator
                .comparing((Slot s)->NewYearDrops.ARTIFACT.equals(s.item().kind()))
                .thenComparingDouble(Slot::quality)).toList();
        inventories.put(player,new Inventory(source,sorted));
        return sorted;
    }
    public boolean hasInputs(ServerPlayer player){
        return NewYearDrops.read(game.players().get(player.getUUID())).stream().anyMatch(NewYearDrops.Drop::depositable);
    }

    private static PlainMessage help() {
        return new PlainMessage(Component.translatable("skywars2.upgrader.help")
                .withStyle(style->style.withColor(ChatFormatting.AQUA).withItalic(false)),NewDropCanvas.WIDTH);
    }
    private static PlainMessage emptyMessage() {
        return new PlainMessage(Component.translatable("skywars2.upgrader.empty")
                .withStyle(style->style.withColor(ChatFormatting.RED).withItalic(false)),310);
    }
    private static ActionButton close(Session session) {
        return button(Component.translatable("skywars2.upgrader.back"),null,action(session,"close",0));
    }

    private void show(ServerPlayer player,int page,NewYearDrops.Drop input,double target){
        show(player,page,input,target,-1);
    }
    private void show(ServerPlayer player,int page,NewYearDrops.Drop input,double target,int mode){
        show(player,page,input,target,mode,0);
    }
    private void show(ServerPlayer player,int page,NewYearDrops.Drop input,double target,int mode,int offers){
        show(player,page,input,target,mode,offers,null,1);
    }
    private void show(ServerPlayer player,int page,NewYearDrops.Drop input,double target,int mode,int offers,
                      Selection selection,int initial){
        if(!allowed(player))return;
        var profile=game.players().get(player.getUUID());
        try {
            if(!profile.newYearUpgradePending.isEmpty()) {
                active.add(player.getUUID());showProgress(player,readPending(player));return;
            }
            var all=inputs(player);
            if(all.isEmpty()){returnToCases(player);return;}
            page=Math.clamp(page,0,Math.max(0,(all.size()-1)/PAGE_SIZE));
            var visible=List.copyOf(all.subList(Math.min(page*PAGE_SIZE,all.size()),Math.min((page+1)*PAGE_SIZE,all.size())));
            if(input!=null && !input.equals(NewYearDrops.find(profile,input.id()))){input=null;target=Double.NaN;selection=null;}
            if(!available(player,mode)){mode=-1;target=Double.NaN;}
            int lastOfferPage=(offers(player).size()-1)/NewDropCanvas.OFFER_COUNT;
            int limit=selection==null&&progress(player)>=UNLOCK_AT?copies(all,input):1;
            var prior=sessions.get(player);
            int cutoff=selection!=null?selection.threshold():prior==null?DEFAULT_CUTOFF:prior.cutoff();
            var session=new Session(UUID.randomUUID().toString(),game.items().epoch(),page,visible,input,target,mode,
                    Math.clamp(offers,0,lastOfferPage),selection,limit,Math.clamp(initial,1,limit),cutoff);
            sessions.put(player,session);
            browsing.put(player,new Browsing(page,session.offers(),mode));
            var reward=rewards.get(player);
            if(reward!=null)rewards.put(player,new Reward(reward.keys(),reward.finalFrame(),false));
            renderIdle(player,session,all.size());
        } catch(RuntimeException invalid){failure(player,invalid);}
    }

    private static int copies(List<Slot> slots,NewYearDrops.Drop item){
        if(item!=null&&!NewYearDrops.ARTIFACT.equals(item.kind()))
            for(var slot:slots)if(item.kind().equals(slot.item().kind()))return slot.copies();
        return 1;
    }
    private void renderIdle(ServerPlayer player,Session session,int count) {
        var reward=rewards.get(player);
        var frame=session.input()!=null&&Double.isFinite(session.target())
                ?new NewDropRoulette.Frame(NewDropRoulette.sector(session.chance()),0)
                :reward!=null&&reward.caption()?reward.finalFrame():new NewDropRoulette.Frame(0,0);
        var body=board(player,session,count,frame,false);
        if(reward!=null&&reward.caption())body.set(1,new PlainMessage(success(),NewDropCanvas.WIDTH));
        showBoard(player,session,body);
    }

    private static ActionButton submit(Component label,Component hint,Identifier id){
        return new ActionButton(new CommonButtonData(label,Optional.ofNullable(hint),150),
                Optional.of(new CustomAll(id,Optional.empty())));
    }
    private static Component link(Component text,Identifier action){
        return text.copy().withStyle(s->s.withColor(ChatFormatting.AQUA).withUnderlined(true)
                .withClickEvent(new ClickEvent.Custom(action,Optional.empty())));
    }
    private void showBoard(ServerPlayer player,Session session,List<DialogBody> body) {
        boolean unlocked=progress(player)>=UNLOCK_AT;
        boolean stack=unlocked&&session.limit()>1;
        var controls=Component.empty();
        boolean artifacts=unlocked&&inputs(player).stream().anyMatch(slot->NewYearDrops.ARTIFACT.equals(slot.item().kind()));
        // Vanilla sends slider values only with CustomAll. Preview the group on
        // this board before enabling a separate, token-bound spending action.
        if(artifacts&&session.input()==null){
            var quality=new Input("quality",new NumberRangeInput(300,
                    Component.translatable("skywars2.upgrader.threshold"),"options.generic_value",
                    new NumberRangeInput.RangeInfo(0,MAX_CUTOFF,Optional.of((float)session.cutoff()),Optional.of(1f))));
            var choose=submit(Component.translatable("skywars2.upgrader.select"),
                    Component.translatable("skywars2.upgrader.protected"),action(session,"filter",0));
            player.openDialog(Holder.direct(new ConfirmationDialog(common(body,List.of(quality)),choose,close(session))));
            return;
        }
        if(artifacts) {
            var label=session.selection()==null?Component.translatable("skywars2.upgrader.bulk"):
                    Component.translatable("skywars2.upgrader.selected",SantofactIcons.number(session.selection().threshold()),
                            session.selection().slots().size());
            controls.append(link(label,action(session,"bulk",0)));
        }
        if(stack) {
            if(!controls.getSiblings().isEmpty())controls.append("    ");
            controls.append(link(Component.translatable("skywars2.upgrader.leave_one"),action(session,"minus",0)));
        }
        if(!controls.getSiblings().isEmpty()){
            // Share the caption row so a stack slider still fits compact GUI scales.
            var caption=((PlainMessage)body.get(1)).contents();
            var line=Component.empty().append(caption).append(session.ready()?"   ":"\n").append(controls);
            body.set(1,new PlainMessage(line,NewDropCanvas.WIDTH));
        }
        List<Input> inputs=stack?List.of(new Input("quantity",new NumberRangeInput(300,
                Component.translatable("skywars2.upgrader.quantity"),"options.generic_value",
                new NumberRangeInput.RangeInfo(1,session.limit(),Optional.of((float)session.initial()),Optional.of(1f))))):List.of();
        if(!session.ready()){
            player.openDialog(Holder.direct(new NoticeDialog(common(body,inputs),close(session))));
            return;
        }
        var label=Component.translatable("skywars2.upgrader.confirm");
        var hint=Component.translatable("skywars2.upgrader.consumed");
        var id=action(session,"roll",0);
        player.openDialog(Holder.direct(new ConfirmationDialog(common(body,inputs),
                stack?submit(label,hint,id):button(label,hint,id),close(session))));
    }

    private Selection select(ServerPlayer player,int threshold){
        var profile=game.players().get(player.getUUID());
        var protectedIds=new java.util.HashSet<>(GameBuilds.savedSantofacts(profile));
        java.util.Collections.addAll(protectedIds,profile.santofactSlots);
        var slots=new ArrayList<Slot>();var ids=new LinkedHashSet<String>();
        for(var slot:inputs(player)){
            var item=slot.item();
            if(NewYearDrops.ARTIFACT.equals(item.kind())&&slot.quality()<=threshold&&!protectedIds.contains(item.id())){
                slots.add(slot);ids.add(item.id());
            }
        }
        return new Selection(List.copyOf(slots),Set.copyOf(ids),threshold);
    }
    private void filter(ServerPlayer player,Session session,CompoundTag payload){
        if(session.input()!=null||payload==null||!(payload.get("quality") instanceof FloatTag value))return;
        float limit=value.floatValue();
        if(!Float.isFinite(limit)||limit<0||limit>MAX_CUTOFF||limit!=(int)limit)return;
        var group=select(player,(int)limit);
        if(group.slots().isEmpty()){
            var next=session.renew((int)limit);
            sessions.put(player,next);
            var body=board(player,next,inputs(player).size(),new NewDropRoulette.Frame(0,0),false);
            body.set(1,new PlainMessage(Component.translatable("skywars2.upgrader.no_match")
                    .withStyle(ChatFormatting.RED),NewDropCanvas.WIDTH));
            showBoard(player,next,body);
            return;
        }
        var input=group.slots().getFirst().item();
        int mode=session.mode();
        show(player,session.page(),input,mode<0?Double.NaN:target(input,mode),mode,session.offers(),group,1);
    }

    private static double target(NewYearDrops.Drop input,int mode) {
        return target(input==null?0:input.quality(),mode);
    }
    private static double target(double quality,int mode) {
        return mode<4?(mode==3?1000:SantofactMath.target(quality,new int[]{2,5,10}[mode]))
                :NewYearDrops.fixedOutputs().get(mode-4).quality();
    }
    private boolean available(ServerPlayer player,int mode) {
        if(mode<0||mode>=4+NewYearDrops.fixedOutputs().size())return false;
        return mode<4||!NewYearDrops.REQUEST.equals(NewYearDrops.fixedOutputs().get(mode-4).kind())
                ||!me.skywars2.game.items.loot.LbcDropRequests.availableNewYear(player,game.players().get(player.getUUID())).isEmpty();
    }
    private static Component offer(Session session,int offer,boolean locked) {
        if(locked&&session.selection()!=null){
            return offer<4?NewDropCanvas.target(offer,offer==3?1000:Double.NaN,session.mode()==offer,false,Component.empty(),null)
                    :NewDropCanvas.fixedTarget(offer-4,session.mode()==offer,false,Component.empty(),null);
        }
        if(offer<4) {
            Component label=offer==3?Component.translatable("skywars2.upgrader.maximum")
                    :Component.translatable("skywars2.upgrader.multiplier",new int[]{2,5,10}[offer]);
            Component hint=Component.empty().append(label).append("\n").append(Component.translatable("skywars2.upgrader.choose_input"));
            double quality=session.input()!=null||offer==3?target(session.input(),offer):Double.NaN;
            if(session.input()!=null) {
                hint=Component.translatable("skywars2.upgrader.target",label,SantofactIcons.number(quality),
                        SantofactIcons.number(100*SantofactMath.chance(session.input().quality(),quality)));
            }
            hint=hint.copy().append("\n").append(Component.translatable("skywars2.upgrader.random_bonuses")
                    .withStyle(ChatFormatting.AQUA));
            if(session.selection()!=null){
                quality=offer==3?1000:Double.NaN;
                hint=label.copy().append("\n").append(average(session.selection().chance(offer)))
                        .append("\n").append(Component.translatable("skywars2.upgrader.random_bonuses").withStyle(ChatFormatting.AQUA));
            }
            return NewDropCanvas.target(offer,quality,offer==session.mode(),!locked,hint,action(session,"target",offer));
        } else {
            var entry=NewYearDrops.fixedOutputs().get(offer-4);
            var title=NewYearRewardIcons.upgraderName(entry.kind()).withStyle(NewYearRewardIcons.rarityColor(entry.quality()));
            var hint=session.input()==null
                    ?title.append("\n").append(Component.translatable("skywars2.new_year.quality",SantofactIcons.number(entry.quality())))
                    :Component.translatable("skywars2.upgrader.target",title,SantofactIcons.number(entry.quality()),
                            SantofactIcons.number(100*SantofactMath.chance(session.input().quality(),entry.quality())));
            if(session.selection()!=null)hint=title.copy().append("\n")
                    .append(Component.translatable("skywars2.new_year.quality",SantofactIcons.number(entry.quality())))
                    .append("\n").append(average(session.selection().chance(offer)));
            return NewDropCanvas.fixedTarget(offer-4,session.mode()==offer,!locked,hint,action(session,"target",offer));
        }
    }
    private List<Integer> offers(ServerPlayer player) {
        return OFFER_ORDER.stream().filter(mode->available(player,mode)).toList();
    }
    private List<DialogBody> board(ServerPlayer player,Session session,int count,NewDropRoulette.Frame frame,boolean locked) {
        var body=new ArrayList<DialogBody>();
        var modes=offers(player);
        int page=Math.min(session.offers(),(modes.size()-1)/NewDropCanvas.OFFER_COUNT);
        var canvas=Component.literal("\n");
        boolean navigation=!locked&&(count>PAGE_SIZE||modes.size()>NewDropCanvas.OFFER_COUNT);
        int rows=navigation||session.visible().size()>PAGE_SIZE-NewDropCanvas.COLUMNS?NewDropCanvas.ROWS:NewDropCanvas.ROWS-1;
        for(int row=0;row<rows;row++) {
            for(int col=0;col<NewDropCanvas.COLUMNS;col++) {
                int index=row*NewDropCanvas.COLUMNS+col;
                if(index>=session.visible().size())canvas.append(NewDropCanvas.gap(24));
                else {
                    var slot=session.visible().get(index);
                    var drop=slot.item();
                    var reward=rewards.get(player);
                    canvas.append(NewDropCanvas.artifact(player,drop,slot.copies(),
                            session.selection()==null?drop.equals(session.input()):session.selection().includes(drop),locked?null:action(session,"pick",index),
                            !locked&&reward!=null&&reward.keys().contains(slotKey(drop))));
                }
            }
            if(row==0)canvas.append(NewDropCanvas.gap(7)).append(NewDropCanvas.wheel(frame)).append(NewDropCanvas.gap(8));
            else if(row==NewDropCanvas.ROWS-1&&!locked&&count>PAGE_SIZE) {
                // Use the free space below the wheel, keeping the canvas four rows high.
                var hint=Component.translatable("skywars2.upgrader.inventory_page",session.page()*PAGE_SIZE+1,
                        Math.min((session.page()+1)*PAGE_SIZE,count),count);
                canvas.append(NewDropCanvas.gap(16));
                canvas.append(session.page()>0?NewDropCanvas.navigation(false,action(session,"page",session.page()-1),hint):NewDropCanvas.gap(24));
                canvas.append(NewDropCanvas.gap(16));
                canvas.append((session.page()+1)*PAGE_SIZE<count?NewDropCanvas.navigation(true,action(session,"page",session.page()+1),hint):NewDropCanvas.gap(24));
                canvas.append(NewDropCanvas.gap(16));
            } else canvas.append(NewDropCanvas.gap(96));
            if(row==NewDropCanvas.ROWS-1) {
                var hint=Component.translatable("skywars2.upgrader.result_pages");
                canvas.append(!locked&&page>0?NewDropCanvas.navigation(false,action(session,"offers",page-1),hint):NewDropCanvas.gap(24));
                canvas.append(NewDropCanvas.gap(NewDropCanvas.OFFER_COLUMNS*NewDropCanvas.OFFER_WIDTH-48));
                canvas.append(!locked&&(page+1)*NewDropCanvas.OFFER_COUNT<modes.size()?NewDropCanvas.navigation(true,action(session,"offers",page+1),hint):NewDropCanvas.gap(24));
            } else for(int column=0;column<NewDropCanvas.OFFER_COLUMNS;column++) {
                int index=page*NewDropCanvas.OFFER_COUNT+row*NewDropCanvas.OFFER_COLUMNS+column;
                canvas.append(index<modes.size()?offer(session,modes.get(index),locked):NewDropCanvas.gap(NewDropCanvas.OFFER_WIDTH));
            }
            // Vanilla trims trailing space glyphs before centering each line. A non-space
            // anchor preserves every column; extra widget width avoids boundary wraps.
            canvas.append(NewDropCanvas.anchor());
            if(row<rows-1)canvas.append("\n\n\n");
        }
        canvas.append("\n");body.add(new PlainMessage(canvas,NewDropCanvas.WIDTH));
        body.add(!locked&&session.ready()
                ?session.selection()==null?rouletteCaption(session.input().quality(),session.target())
                :new PlainMessage(average(session.chance()),NewDropCanvas.WIDTH):help());
        return body;
    }

    private static Component average(double chance){
        return Component.translatable("skywars2.upgrader.average",SantofactIcons.number(100*chance))
                .withStyle(ChatFormatting.GOLD);
    }

    public void click(ServerPlayer player,Identifier id,Optional<Tag> payload){
        try { handleClick(player,id,payload.orElse(null) instanceof CompoundTag tag?tag:null); }
        catch(RuntimeException invalid) { failure(player,invalid); }
    }

    private void handleClick(ServerPlayer player,Identifier id,CompoundTag payload){
        Session session=sessions.get(player);String[] path=id.getPath().split("/");
        if(session==null || path.length!=4 || !path[0].equals("new_drop") || !path[1].equals(session.token()))return;
        final int index;
        try{index=Integer.parseInt(path[3]);}catch(NumberFormatException invalid){return;}
        // Closing a viewer never mutates the committed attempt and must still work
        // after a match transition or a temporary restriction on gameplay actions.
        if(path[2].equals("close")||path[2].equals("back")) {
            closeViewer(player);
            finishPending(player);
            if(!hasInputs(player)&&allowed(player))game.menus().open(player,GameMenus.Page.CASES);
            return;
        }
        if(!allowed(player)||!game.items().epoch().equals(session.epoch()))return;
        if(!game.players().get(player.getUUID()).newYearUpgradePending.isEmpty()
                && !path[2].equals("close") && !path[2].equals("back"))return;
        if((session.selection()!=null||session.limit()>1||path[2].equals("bulk")||path[2].equals("filter"))
                &&progress(player)<UNLOCK_AT)return;
        switch(path[2]) {
            case "bulk" -> {
                if(index==0&&session.input()!=null)
                    show(player,session.page(),null,Double.NaN,session.mode(),session.offers());
            }
            case "filter" -> {if(index==0)filter(player,session,payload);}
            case "minus" -> {if(index==0&&session.limit()>1)redraw(player,session,session.limit()-1);}
            case "pick" -> {
                if(index<0||index>=session.visible().size())return;
                var input=session.visible().get(index).item();
                if(session.selection()==null&&input.equals(session.input()))input=null;
                int mode=available(player,session.mode())?session.mode():-1;
                show(player,session.page(),input,input==null||mode<0?Double.NaN:target(input,mode),mode,session.offers());
            }
            case "target" -> {
                if(!available(player,index))return;
                show(player,session.page(),session.input(),session.input()==null?Double.NaN:target(session.input(),index),index,session.offers(),session.selection(),session.initial());
            }
            case "page" -> {if(index>=0)show(player,index,session.input(),session.target(),session.mode(),session.offers(),session.selection(),session.initial());}
            case "offers" -> {if(index>=0&&index<=(3+NewYearDrops.fixedOutputs().size())/NewDropCanvas.OFFER_COUNT)show(player,session.page(),session.input(),session.target(),session.mode(),index,session.selection(),session.initial());}
            case "roll" -> {
                if(index!=0||!session.ready())return;
                int quantity=1;
                if(session.limit()>1){
                    if(payload==null||!(payload.get("quantity") instanceof FloatTag value))return;
                    float amount=value.floatValue();
                    if(!Float.isFinite(amount)||amount<1||amount>session.limit()||amount!=(int)amount)return;
                    quantity=(int)amount;
                }
                attempt(player,session,quantity);
            }
            default -> { }
        }
    }

    private void redraw(ServerPlayer player,Session session,int initial){
        show(player,session.page(),session.input(),session.target(),session.mode(),session.offers(),session.selection(),initial);
    }

    private List<NewYearDrops.Drop> deposits(ServerPlayer player,Session session,int quantity){
        if(session.selection()!=null){
            // A changed build or new inventory must never silently change a confirmed selection.
            var fresh=select(player,session.selection().threshold());
            if(!fresh.equals(session.selection()))return List.of();
            return fresh.slots().stream().map(Slot::item).toList();
        }
        if(quantity==1)return List.of(session.input());
        var owned=NewYearDrops.read(game.players().get(player.getUUID()));
        var copies=owned.reversed().stream().filter(drop->drop.kind().equals(session.input().kind()))
                .limit(quantity).toList();
        return copies.size()==quantity&&copies.getFirst().equals(session.input())?copies:List.of();
    }

    private static NewYearDrops.Drop draw(ServerPlayer player,int mode,double quality,List<Integer> remaining){
        if(mode<4)return NewYearDrops.Drop.artifact(Santofact.generate(new Random(player.getRandom().nextLong()),
                quality,trait->SantofactIcons.supported(player,trait)).withUniqueIdentity());
        var entry=NewYearDrops.fixedOutputs().get(mode-4);
        if(entry.depositable())return NewYearDrops.Drop.fixed(entry.kind());
        if(NewYearDrops.REQUEST.equals(entry.kind()))
            return NewYearDrops.Drop.request(remaining.remove(player.getRandom().nextInt(remaining.size())));
        throw new IllegalStateException("No registered fixed reward factory");
    }

    private void attempt(ServerPlayer player,Session session,int quantity){
        var profile=game.players().get(player.getUUID());
        if(!profile.newYearUpgradePending.isEmpty()){open(player);return;}
        if(!session.input().equals(NewYearDrops.find(profile,session.input().id()))||!available(player,session.mode())){
            show(player,session.page(),null,Double.NaN,session.mode(),session.offers());return;
        }
        var deposits=deposits(player,session,quantity);
        if(deposits.isEmpty()){show(player,session.page(),null,Double.NaN,session.mode(),session.offers());return;}
        // Consume the capability before any RNG or persistence. Repeated packets cannot
        // reroll either outcome or hidden effects, even while the old dialog is visible.
        sessions.remove(player);
        var before=new MatchValueSnapshot(profile);
        try {
            me.skywars2.game.gui.loadouts.LbcSourceUnlocks.importLegacy(player,profile);
            boolean request=session.mode()>=4&&NewYearDrops.REQUEST.equals(NewYearDrops.fixedOutputs().get(session.mode()-4).kind());
            var remaining=request?new ArrayList<>(LbcDropRequests.availableNewYear(player,profile)):new ArrayList<Integer>();
            var rolls=new ArrayList<Roll>(deposits.size());
            for(var item:deposits){
                // Stop spending as soon as the last unique request has been won.
                if(request&&remaining.isEmpty())break;
                double from=item.quality(),to=target(from,session.mode());
                var output=player.getRandom().nextDouble()<SantofactMath.chance(from,to)
                        ?draw(player,session.mode(),to,remaining):null;
                rolls.add(new Roll(item.id(),from,to,output));
            }
            var first=rolls.getFirst();
            NewYearDrops.spendMany(profile,deposits.subList(0,rolls.size()));
            var series=rolls.size()>1?new Series(rolls.subList(1,rolls.size())):null;
            writePending(player,new Pending(series==null?2:3,session.token(),first.input(),first.inputQuality(),
                    first.targetQuality(),first.output(),0,series));
            game.players().saveAtomic();
        } catch(IOException|RuntimeException failure){
            before.restore();pendingCache.remove(player.getUUID());failure(player,failure);
            redraw(player,session,quantity);return;
        }
        // Projection is after the canonical commit; failure here must never refund a committed attempt.
        rewards.remove(player);NewDropAudio.stopAll(player);
        if(NewYearDrops.frameId(session.input().kind())>0||NewYearDrops.IGOR.equals(session.input().kind()))
            game.items().cosmetics().refreshSuffixes(List.of(player));
        sessions.put(player,session.renew(session.cutoff()));
        active.add(player.getUUID());
        if(game.playing()&&game.menus().debugAccess(player))
            game.lbc().refreshDebugSelection(player,LbcLoadouts.Kind.LEVELUPS);
        showProgress(player,readPending(player));
    }

    public void joined(ServerPlayer player) {
        // A restored checkpoint or a crash recovery reattaches to the saved journal.
        detach(player);
        if(!game.players().get(player.getUUID()).newYearUpgradePending.isEmpty())active.add(player.getUUID());
    }
    public void left(ServerPlayer player) {
        detach(player);
        finishPending(player);
    }
    private void detach(ServerPlayer player) {
        inventories.remove(player);
        if(sessions.containsKey(player))NewDropAudio.stopAll(player);
        browsing.remove(player);
        active.remove(player.getUUID());pendingCache.remove(player.getUUID());sessions.remove(player);renderedFrames.remove(player);rewards.remove(player);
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

    /** Close/start finishes the already frozen outcome, without another draw or animation wait. */
    private boolean finishPending(ServerPlayer player) {
        try {
            var pending=readPending(player);
            return pending==null||settle(player,pending);
        } catch(RuntimeException invalid) {failure(player,invalid);return false;}
    }

    /** Settle even for spectators with a hidden dialog before switching rounds. */
    public boolean finishBeforeMatch() {
        boolean complete=true;
        for(var player:game.server().getPlayerList().getPlayers()) {
            if(sessions.containsKey(player)||!game.players().get(player.getUUID()).newYearUpgradePending.isEmpty()) {
                closeViewer(player);
                if(!finishPending(player))complete=false;
            }
        }
        return complete;
    }

    private boolean settle(ServerPlayer player,Pending pending) {
        var profile=game.players().get(player.getUUID());var before=new MatchValueSnapshot(profile);
        try {
            var wins=new ArrayList<NewYearDrops.Drop>();
            var receipt=pending.roll(0);
            for(int i=0;i<pending.size();i++){
                var roll=pending.roll(i);
                if(roll.output()!=null){wins.add(roll.output());receipt=roll;}
            }
            NewYearDrops.receiveMany(profile,wins);
            profile.newYearUpgradeReceipt=JSON.toJson(new Receipt(pending.token(),receipt.input(),receipt.inputQuality(),
                    receipt.targetQuality(),receipt.output()!=null,receipt.output()==null?"":receipt.output().id(),
                    Math.min(UNLOCK_AT,progress(player)+(pending.size()==1?1:0))));
            writePending(player,null);game.players().saveAtomic();active.remove(player.getUUID());
        } catch(IOException|RuntimeException invalid) {
            before.restore();pendingCache.remove(player.getUUID());active.remove(player.getUUID());
            failure(player,invalid);return false;
        }
        // Presentation failure cannot refund or repeat an already durable payout.
        try {present(player,pending);}catch(RuntimeException invalid){failure(player,invalid);}
        return true;
    }
    /** One service advance per game tick. UI refresh never advances or rerolls this journal. */
    public void tick() {
        for(var id:List.copyOf(active)) {
            var player=game.server().getPlayerList().getPlayer(id);
            if(player==null){active.remove(id);pendingCache.remove(id);continue;}
            if(game.items().timeStop().stopped(player.level())) {
                if(renderedFrames.remove(player)!=null)NewDropAudio.pause(player);
                continue;
            }
            var profile=game.players().get(id);
            var before=new MatchValueSnapshot(profile);
            try {
                var pending=readPending(player);
                if(pending==null){active.remove(id);continue;}
                if(pending.phase()<NewDropRoulette.duration(pending)-1) {
                    var next=pending.next();
                    if(next.size()==1)writePending(player,next);
                    else {
                        // The immutable series was saved with the debit. Keep its visual cursor in
                        // memory so a huge list of payloads is never re-encoded every tick.
                        var cached=pendingCache.get(id);
                        pendingCache.put(id,new Decoded(cached.source(),next,cached.mean()));
                    }
                    if(sessions.containsKey(player)&&allowed(player)){
                        int stop=NewDropRoulette.stoppingIndex(next);
                        if(stop>=0)NewDropAudio.result(player,next.roll(stop).output()!=null,next.size());
                        var frame=NewDropRoulette.frame(next);
                        if(!frame.equals(renderedFrames.get(player)))showProgress(player,next,frame);
                    }
                    continue;
                }
                settle(player,pending);
            } catch(RuntimeException failure) {
                // A failed settlement keeps the committed outcome and debit, never a new roll.
                before.restore();pendingCache.remove(id);active.remove(id);failure(player,failure);
            }
        }
    }
    private void showProgress(ServerPlayer player,Pending pending) {
        showProgress(player,pending,NewDropRoulette.frame(pending));
    }
    private void showProgress(ServerPlayer player,Pending pending,NewDropRoulette.Frame frame){
        var viewer=sessions.get(player);
        if(viewer==null) {
            var all=inputs(player);
            viewer=new Session(UUID.randomUUID().toString(),game.items().epoch(),0,
                    List.copyOf(all.subList(0,Math.min(PAGE_SIZE,all.size()))),null,Double.NaN,-1,0,null,1,1,DEFAULT_CUTOFF);
            sessions.put(player,viewer);
        }
        var body=board(player,viewer,viewer.visible().size(),frame,true);
        body.set(1,pending.size()==1?rouletteCaption(pending.inputQuality(),pending.targetQuality())
                :new PlainMessage(average(pendingCache.get(player.getUUID()).mean()),NewDropCanvas.WIDTH));
        player.openDialog(Holder.direct(new NoticeDialog(common(body),close(viewer))));
        NewDropAudio.spin(player,pending);
        renderedFrames.put(player,frame);
    }
    private static Component success() {
        var result=Component.empty().withStyle(style->style.withItalic(false));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.00","Y").withColor(0xff5252));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.01","o").withColor(0xff7952));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.02","u").withColor(0xff9f52));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.03"," ").withColor(0xffc652));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.04","u").withColor(0xffed52));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.05","p").withColor(0xeaff52));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.06","g").withColor(0xc3ff52));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.07","r").withColor(0x9cff52));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.08","a").withColor(0x75ff52));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.09","d").withColor(0x52ff55));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.10","e").withColor(0x52ff7c));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.11","d").withColor(0x52ffa3));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.12"," ").withColor(0x52ffca));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.13","y").withColor(0x52fff1));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.14","o").withColor(0x52e7ff));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.15","u").withColor(0x52c0ff));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.16","r").withColor(0x5299ff));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.17"," ").withColor(0x5272ff));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.18","i").withColor(0x5852ff));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.19","t").withColor(0x7f52ff));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.20","e").withColor(0xa652ff));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.21","m").withColor(0xcd52ff));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.22","!").withColor(0xf452ff));
        result.append(Component.translatableWithFallback("skywars2.upgrader.success.23","").withColor(0xff52e3));
        return result;
    }
    private static PlainMessage rouletteCaption(double input,double target) {
        return new PlainMessage(Component.translatable("skywars2.upgrader.roulette_chance",
                SantofactIcons.number(100*SantofactMath.chance(input,target)))
                .withStyle(style->style.withColor(ChatFormatting.GOLD).withItalic(false)),310);
    }
    private void present(ServerPlayer player,Pending pending) {
        NewDropAudio.stopMoving(player);
        var marks=new LinkedHashSet<String>();
        int wins=0;
        var result=pending.output();
        for(int i=0;i<pending.size();i++){
            var output=pending.roll(i).output();
            if(output==null)continue;
            wins++;result=output;
            if(output.depositable())marks.add(slotKey(output));
            else if(NewYearDrops.REQUEST.equals(output.kind()))LbcDropRequests.announce(player);
        }
        if(pending.size()==1){
            if(result==null)NewDropAudio.loss(player);else NewDropAudio.win(player);
        }
        renderedFrames.remove(player);
        Component outcome=pending.size()>1?Component.translatable("skywars2.upgrader.results",wins,pending.size()-wins)
                .withStyle(wins==0?ChatFormatting.DARK_RED:ChatFormatting.GOLD)
                :result==null?Component.translatable("skywars2.upgrader.lost").withStyle(ChatFormatting.DARK_RED):success();
        player.sendSystemMessage(outcome);
        if(!allowed(player)||!sessions.containsKey(player))return;
        var all=inputs(player);
        if(all.isEmpty()){returnToCases(player);return;}
        var saved=browsing.get(player);
        int page=saved==null&&result!=null?pageOf(all,result):
                saved==null?0:Math.min(saved.page(),(all.size()-1)/PAGE_SIZE);
        int mode=saved!=null&&available(player,saved.mode())?saved.mode():-1;
        int offers=saved==null?0:saved.offers();
        var visible=List.copyOf(all.subList(Math.min(page*PAGE_SIZE,all.size()),Math.min((page+1)*PAGE_SIZE,all.size())));
        var spent=sessions.get(player).input();
        NewYearDrops.Drop retry=null;
        if(result==null&&spent!=null&&spent.id().equals(pending.input())&&!NewYearDrops.ARTIFACT.equals(spent.kind())) {
            for(var slot:all)if(slot.item().kind().equals(spent.kind())){retry=slot.item();break;}
        }
        double quality=retry!=null&&mode>=0?target(retry,mode):Double.NaN;
        var next=new Session(UUID.randomUUID().toString(),game.items().epoch(),page,visible,retry,quality,mode,offers,null,progress(player)>=UNLOCK_AT?copies(all,retry):1,1,sessions.get(player).cutoff());
        browsing.put(player,new Browsing(page,offers,mode));
        sessions.put(player,next);
        if(result!=null&&result.depositable()) {
            rewards.put(player,new Reward(Set.copyOf(marks),NewDropRoulette.frame(pending),pending.size()==1));
            if(pending.size()==1){renderIdle(player,next,all.size());return;}
        }
        var body=board(player,next,all.size(),NewDropRoulette.frame(pending),false);
        body.set(1,new PlainMessage(outcome,NewDropCanvas.WIDTH));
        showBoard(player,next,body);
    }
    private static void failure(ServerPlayer player,Exception failure){
        System.err.println("New Drop retained committed inventory: "+failure.getClass().getSimpleName());
        player.sendSystemMessage(Component.translatable("commands.generic.failed"));
    }
}
