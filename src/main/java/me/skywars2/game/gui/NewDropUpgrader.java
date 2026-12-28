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
    private record Reward(String slotKey,NewDropRoulette.Frame finalFrame,boolean caption) {}
    private record Decoded(String source,Pending pending) {}
    public record Pending(int version,String token,String input,double inputQuality,double targetQuality,
                          NewYearDrops.Drop output,int phase) {
        public Pending {
            UUID.fromString(token);UUID.fromString(input);
            SantofactMath.chance(inputQuality,targetQuality);
            if((version!=1 && version!=2) || phase<0 || phase>=NewDropRoulette.duration(version) || output!=null &&
                    Math.abs(output.quality()-targetQuality)>1e-7)
                throw new IllegalArgumentException("Malformed committed upgrade; retain for repair");
        }
    }
    private record Slot(NewYearDrops.Drop item,int copies,double quality) {}
    private record Inventory(List<NewYearDrops.Drop> source,List<Slot> slots) {}
    private final Map<ServerPlayer,Inventory> inventories=new WeakHashMap<>();
    private record Session(String token,String epoch,int page,List<Slot> visible,
                           NewYearDrops.Drop input,double target,int mode,int offers) {}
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
                true,false,DialogAction.NONE,body,List.of());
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
                    rewards.put(player,new Reward(slotKey(won),new NewDropRoulette.Frame(0,0),false));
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
            if(input!=null && !input.equals(NewYearDrops.find(profile,input.id()))){input=null;target=Double.NaN;}
            if(!available(player,mode)){mode=-1;target=Double.NaN;}
            int lastOfferPage=(offers(player).size()-1)/NewDropCanvas.OFFER_COUNT;
            var session=new Session(UUID.randomUUID().toString(),game.items().epoch(),page,visible,input,target,mode,Math.clamp(offers,0,lastOfferPage));
            sessions.put(player,session);
            browsing.put(player,new Browsing(page,session.offers(),mode));
            var reward=rewards.get(player);
            if(reward!=null)rewards.put(player,new Reward(reward.slotKey(),reward.finalFrame(),false));
            renderIdle(player,session,all.size());
        } catch(RuntimeException invalid){failure(player,invalid);}
    }

    private void renderIdle(ServerPlayer player,Session session,int count) {
        var reward=rewards.get(player);
        var frame=session.input()!=null&&Double.isFinite(session.target())
                ?new NewDropRoulette.Frame(NewDropRoulette.sector(SantofactMath.chance(session.input().quality(),session.target())),0)
                :reward!=null&&reward.caption()?reward.finalFrame():new NewDropRoulette.Frame(0,0);
        var body=board(player,session,count,frame,false);
        if(reward!=null&&reward.caption())body.set(1,new PlainMessage(success(),NewDropCanvas.WIDTH));
        showBoard(player,session,body);
    }

    private static void showBoard(ServerPlayer player,Session session,List<DialogBody> body) {
        if(session.input()!=null&&Double.isFinite(session.target()))player.openDialog(Holder.direct(new ConfirmationDialog(common(body),
                button(Component.translatable("skywars2.upgrader.confirm"),Component.translatable("skywars2.upgrader.consumed"),
                        action(session,"roll",0)),close(session))));
        else player.openDialog(Holder.direct(new NoticeDialog(common(body),close(session))));
    }

    private static double target(NewYearDrops.Drop input,int mode) {
        return mode<4?(mode==3?1000:SantofactMath.target(input.quality(),new int[]{2,5,10}[mode]))
                :NewYearDrops.fixedOutputs().get(mode-4).quality();
    }
    private boolean available(ServerPlayer player,int mode) {
        if(mode<0||mode>=4+NewYearDrops.fixedOutputs().size())return false;
        return mode<4||!NewYearDrops.REQUEST.equals(NewYearDrops.fixedOutputs().get(mode-4).kind())
                ||!me.skywars2.game.items.loot.LbcDropRequests.availableNewYear(player,game.players().get(player.getUUID())).isEmpty();
    }
    private static Component offer(Session session,int offer,boolean locked) {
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
            return NewDropCanvas.target(offer,quality,offer==session.mode(),!locked,hint,action(session,"target",offer));
        } else {
            var entry=NewYearDrops.fixedOutputs().get(offer-4);
            var title=NewYearRewardIcons.upgraderName(entry.kind()).withStyle(NewYearRewardIcons.rarityColor(entry.quality()));
            var hint=session.input()==null
                    ?title.append("\n").append(Component.translatable("skywars2.new_year.quality",SantofactIcons.number(entry.quality())))
                    :Component.translatable("skywars2.upgrader.target",title,SantofactIcons.number(entry.quality()),
                            SantofactIcons.number(100*SantofactMath.chance(session.input().quality(),entry.quality())));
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
                    canvas.append(NewDropCanvas.artifact(player,drop,slot.copies(),drop.equals(session.input()),locked?null:action(session,"pick",index),
                            !locked&&reward!=null&&reward.slotKey().equals(slotKey(drop))));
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
        body.add(session.input()!=null&&Double.isFinite(session.target())
                ?rouletteCaption(session.input().quality(),session.target()):help());
        return body;
    }

    public void click(ServerPlayer player,Identifier id){
        try { handleClick(player,id); }
        catch(RuntimeException invalid) { failure(player,invalid); }
    }

    private void handleClick(ServerPlayer player,Identifier id){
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
        switch(path[2]) {
            case "pick" -> {
                if(index<0||index>=session.visible().size())return;
                var input=session.visible().get(index).item();
                if(input.equals(session.input()))input=null;
                int mode=available(player,session.mode())?session.mode():-1;
                show(player,session.page(),input,input==null||mode<0?Double.NaN:target(input,mode),mode,session.offers());
            }
            case "target" -> {
                if(!available(player,index))return;
                show(player,session.page(),session.input(),session.input()==null?Double.NaN:target(session.input(),index),index,session.offers());
            }
            case "page" -> {if(index>=0)show(player,index,session.input(),session.target(),session.mode(),session.offers());}
            case "offers" -> {if(index>=0&&index<=(3+NewYearDrops.fixedOutputs().size())/NewDropCanvas.OFFER_COUNT)show(player,session.page(),session.input(),session.target(),session.mode(),index);}
            case "roll" -> {if(index==0)attempt(player,session);}
            default -> { }
        }
    }

    private void attempt(ServerPlayer player,Session session){
        if(session.input()==null || !Double.isFinite(session.target()))return;
        var profile=game.players().get(player.getUUID());
        if(!profile.newYearUpgradePending.isEmpty()){open(player);return;}
        if(!session.input().equals(NewYearDrops.find(profile,session.input().id())))return;
        if(!available(player,session.mode())){show(player,session.page(),session.input(),Double.NaN,-1,session.offers());return;}
        // Consume the capability before any RNG or persistence. Repeated packets cannot
        // reroll either outcome or hidden effects, even while the old dialog is visible.
        sessions.remove(player);
        var before=new MatchValueSnapshot(profile);
        try {
            me.skywars2.game.gui.loadouts.LbcSourceUnlocks.importLegacy(player,profile);
            double chance=SantofactMath.chance(session.input().quality(),session.target());
            boolean success=player.getRandom().nextDouble()<chance;
            NewYearDrops.Drop result=null;
            if(success) {
                if(session.mode()<4)result=NewYearDrops.Drop.artifact(Santofact.generate(new Random(player.getRandom().nextLong()),
                        session.target(),trait->SantofactIcons.supported(player,trait)).withUniqueIdentity());
                else if(NewYearDrops.fixedOutputs().get(session.mode()-4).depositable())result=NewYearDrops.Drop.fixed(NewYearDrops.fixedOutputs().get(session.mode()-4).kind());
                else if(NewYearDrops.REQUEST.equals(NewYearDrops.fixedOutputs().get(session.mode()-4).kind())) {
                    var remaining=me.skywars2.game.items.loot.LbcDropRequests.availableNewYear(player,profile);
                    result=NewYearDrops.Drop.request(remaining.get(player.getRandom().nextInt(remaining.size())));
                } else throw new IllegalStateException("No registered fixed reward factory");
            }
            NewYearDrops.replace(profile,session.input().id(),null);
            writePending(player,new Pending(2,session.token(),session.input().id(),session.input().quality(),
                    session.target(),result,0));
            game.players().saveAtomic();
        } catch(IOException|RuntimeException failure){
            before.restore();pendingCache.remove(player.getUUID());failure(player,failure);
            show(player,session.page(),session.input(),session.target(),session.mode(),session.offers());return;
        }
        // Projection is after the canonical commit; failure here must never refund a committed attempt.
        rewards.remove(player);NewDropAudio.stopAll(player);
        if(NewYearDrops.frameId(session.input().kind())>0||NewYearDrops.IGOR.equals(session.input().kind()))
            game.items().cosmetics().refreshSuffixes(List.of(player));
        sessions.put(player,new Session(UUID.randomUUID().toString(),session.epoch(),session.page(),session.visible(),session.input(),session.target(),session.mode(),session.offers()));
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
            if(pending.output()!=null)NewYearDrops.receive(profile,pending.output());
            profile.newYearUpgradeReceipt=JSON.toJson(new Receipt(pending.token(),pending.input(),pending.inputQuality(),
                    pending.targetQuality(),pending.output()!=null,pending.output()==null?"":pending.output().id()));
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
                if(pending.phase()<NewDropRoulette.duration(pending.version())-1) {
                    var next=new Pending(pending.version(),pending.token(),pending.input(),pending.inputQuality(),pending.targetQuality(),
                            pending.output(),pending.phase()+1);
                    writePending(player,next);
                    if(sessions.containsKey(player) && allowed(player)
                            && !NewDropRoulette.frame(next).equals(renderedFrames.get(player)))showProgress(player,next);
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
        var viewer=sessions.get(player);
        if(viewer==null) {
            var all=inputs(player);
            viewer=new Session(UUID.randomUUID().toString(),game.items().epoch(),0,
                    List.copyOf(all.subList(0,Math.min(PAGE_SIZE,all.size()))),null,Double.NaN,-1,0);
            sessions.put(player,viewer);
        }
        var frame=NewDropRoulette.frame(pending);
        var body=board(player,viewer,viewer.visible().size(),frame,true);
        body.set(1,rouletteCaption(pending.inputQuality(),pending.targetQuality()));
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
        var result=pending.output();
        NewDropAudio.stopMoving(player);
        // Only a durably settled loss reaches this method; retries cannot replay it.
        if(result==null)NewDropAudio.loss(player);else NewDropAudio.win(player);
        renderedFrames.remove(player);
        if(result!=null&&NewYearDrops.REQUEST.equals(result.kind()))me.skywars2.game.items.loot.LbcDropRequests.announce(player);
        var outcome=result==null?Component.translatable("skywars2.upgrader.lost").withStyle(ChatFormatting.DARK_RED):success();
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
        var next=new Session(UUID.randomUUID().toString(),game.items().epoch(),page,visible,retry,quality,mode,offers);
        browsing.put(player,new Browsing(page,offers,mode));
        sessions.put(player,next);
        if(result!=null&&result.depositable()) {
            rewards.put(player,new Reward(slotKey(result),NewDropRoulette.frame(pending),true));
            renderIdle(player,next,all.size());return;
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
