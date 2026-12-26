package me.skywars2.game;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import me.skywars2.SkyWars2;
import me.skywars2.game.commands.OwnerCommands;
import me.skywars2.game.gui.LbcCases;
import me.skywars2.game.gui.loadouts.LbcSourceUnlocks;
import me.skywars2.game.items.loot.LbcDropRequests;
import me.skywars2.game.players.PlayerStore;
import me.skywars2.game.players.SavedAdvancements;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Native catalog routing, frozen payouts and online/offline owner administration. */
public final class NewYearDropRequestChecks {
    private static final Gson JSON=new Gson();
    private NewYearDropRequestChecks() {}
    private static void require(boolean value,String why){if(!value)throw new IllegalStateException("New Year requests: "+why);}

    private static Object invoke(LbcCases cases,String name,Class<?>[] types,Object... args) throws Exception {
        var method=LbcCases.class.getDeclaredMethod(name,types);method.setAccessible(true);
        return method.invoke(cases,args);
    }
    @SuppressWarnings("unchecked")
    private static LbcCases.Token token(WoolBucketChecks.Fixture f,String table,long seed) throws Exception {
        return ((List<LbcCases.Token>)invoke(f.game.cases(),"materialize",
                new Class<?>[]{net.minecraft.server.level.ServerPlayer.class,String.class,long.class},f.owner,table,seed)).getFirst();
    }
    private static AdvancementHolder flag(GameController game,String key) {
        return java.util.Objects.requireNonNull(game.server().getAdvancements().get(Identifier.parse(key)),key);
    }
    private static void progress(WoolBucketChecks.Fixture f,String key,boolean done) {
        var value=flag(f.game,key);
        for(var criterion:value.value().criteria().keySet()) {
            if(done)f.owner.getAdvancements().award(value,criterion);else f.owner.getAdvancements().revoke(value,criterion);
        }
    }
    private static void clear(LbcCases cases,PlayerStore.Profile p,net.minecraft.server.level.ServerPlayer player){cases.onLeave(player);p.casePending="";}

    private static void catalogsAndPayouts(WoolBucketChecks.Fixture f) throws Exception {
        var game=f.game;var p=game.players().get(f.owner.getUUID());var cases=game.cases();
        var old=new HashMap<Integer,LbcCases.Token>();var fresh=new HashMap<Integer,LbcCases.Token>();
        // Native seeded loot can correlate the first choice for adjacent small
        // seeds. Use reproducible independent seeds, as actual openings do.
        var samples=new java.util.Random(0x4e59524551554553L);
        for(int sample=0;sample<128;sample++) {
            long seed;do{seed=samples.nextLong();}while(seed==0);
            var a=token(f,"swrg:gui/roll/case4/legendary",seed);
            if(a.family().equals("drop"))old.put(a.value(),a);
            var b=token(f,"swrg:gui/roll/case4/legendary_new_year",seed);
            if(b.family().equals("drop"))fresh.put(b.value(),b);
            require(!token(f,"swrg:gui/roll/case4/legendary_active",seed).family().equals("drop"),"retired requests absent from live non-New-Year legendary pool");
        }
        require(old.keySet().equals(java.util.Set.of(1,2,3))&&fresh.keySet().equals(java.util.Set.of(4,5,6)),"three separate new identities; old replay catalog remains exact: old="+old.keySet()+", new="+fresh.keySet());
        for(int id=1;id<=3;id++)p.legacyUnlocks.add(LbcDropRequests.earnedKey(id));
        require(!LbcSourceUnlocks.has(f.owner,p,LbcDropRequests.earnedKey(4)),"Halloween ownership does not confer New Year ownership");
        for(int season=0;season<3;season++) {
            game.config().eventNewYear=season==2;game.config().eventHalloween=season==1;
            for(int attempt=0;attempt<4;attempt++) {
                clear(cases,p,f.owner);p.keys[4]=1;require(cases.open(f.owner,4),"actual seasonal opening accepted");
                var accepted=JSON.fromJson(p.casePending,LbcCases.Pending.class);
                for(var value:accepted.strip())if(value.seasonal()==null) {
                    require(value.table().equals("swrg:gui/roll/case4/"+(season==2?"select_new_year_v2":"select_active")),"new openings select only the live seasonal catalog");
                    require(!value.family().equals("drop")||value.value()>=4,"no retired request in new accepted strip");
                }
                String image=p.casePending;game.config().eventNewYear=!game.config().eventNewYear;
                cases.onLeave(f.owner);cases.onJoin(f.owner);
                require(image.equals(p.casePending),"season toggle/rejoin cannot reroll an accepted catalog");
                game.config().eventNewYear=season==2;
            }
        }
        // An old opening accepted before retirement must still hydrate and pay its frozen prize.
        var payouts=new ArrayList<LbcCases.Token>();payouts.add(old.get(3));
        for(int id=4;id<=6;id++)payouts.add(fresh.get(id));
        f.owner.getInventory().clearContent();
        for(var value:payouts) {
            clear(cases,p,f.owner);String earned=LbcDropRequests.earnedKey(value.value());
            p.legacyUnlocks.remove(earned);progress(f,earned,false);
            var payout=new LbcCases.Payout(earned,0,0,"new_drop_request",true);
            p.casePending=JSON.toJson(new LbcCases.Pending(2,4,Collections.nCopies(27,value),24,0,payout,false));
            int coins=p.coins,mem=p.memcoins;cases.onJoin(f.owner);cases.tick();
            require(p.legacyUnlocks.contains(earned)&&LbcSourceUnlocks.has(f.owner,p,earned),"frozen manual entitlement is granted and projected");
            require(p.coins==coins&&p.memcoins==mem&&f.owner.getInventory().isEmpty(),"manual request never fabricates the external prize or currency");
            require(PlayerStore.load().get(f.owner.getUUID()).legacyUnlocks.contains(earned),"request ownership survives actual file reload");
            String paid=p.casePending;cases.onLeave(f.owner);cases.onJoin(f.owner);cases.tick();
            require(p.legacyUnlocks.contains(earned)&&JSON.fromJson(paid,LbcCases.Pending.class).paid(),"paid journal stays paid on replay");
            if(value.value()>=4) {
                var strip=new ArrayList<>(Collections.nCopies(27,value));
                invoke(cases,"compensate",new Class<?>[]{net.minecraft.server.level.ServerPlayer.class,PlayerStore.Profile.class,List.class,int.class},f.owner,p,strip,4);
                require(strip.stream().allMatch(t->t.family().equals("rewardcoin")&&t.value()==4),"owned new requests retain the existing legendary duplicate compensation");
            }
        }
        clear(cases,p,f.owner);
    }

    private static void savedFlag(JsonObject data,String key,String criterion) {
        var value=new JsonObject();var criteria=new JsonObject();criteria.addProperty(criterion,"2026-12-26 12:00:00 +0300");
        value.add("criteria",criteria);value.addProperty("done",true);data.add(key,value);
    }
    private static void commands(WoolBucketChecks.Fixture f) throws Exception {
        var game=f.game;var server=game.server();var dispatcher=server.getCommands().getDispatcher();
        var output=new ArrayList<String>();
        CommandSourceStack source=OwnerCommands.withFeedback(OwnerCommandChecks.ownerSource(server),new CommandSource(){
            public void sendSystemMessage(Component text){output.add(text.getString());}
            public boolean acceptsSuccess(){return true;}public boolean acceptsFailure(){return true;}public boolean shouldInformAdmins(){return false;}
        });
        var tree=dispatcher.getRoot().getChild("skywars").getChild("droprequest");
        require(tree.canUse(source)&&!tree.canUse(server.createCommandSourceStack())
                &&!dispatcher.getRoot().getChild("droprequests").canUse(server.createCommandSourceStack()),"existing owner-only access is preserved for both new and old requests");
        String name="qaNYRequests";UUID uuid=GameChecks.offlineUuid(name);var row=game.players().get(uuid,name);
        row.legacyUnlocks.removeIf(LbcDropRequests::requestFlag);row.dropRequestOverrides.clear();
        var files=SavedAdvancements.of(server);Path legacy=files.legacy().resolve(uuid+".json"),current=files.current().resolve(uuid+".json");
        require(!Files.exists(legacy)&&!Files.exists(current),"exclusive native offline advancement files");
        boolean madeDirectory=!Files.exists(files.legacy());Files.createDirectories(files.legacy());
        try {
            var data=new JsonObject();data.addProperty("DataVersion",4325);
            savedFlag(data,LbcDropRequests.earnedKey(4),"s");savedFlag(data,LbcDropRequests.earnedKey(5),"wrong");
            savedFlag(data,LbcDropRequests.earnedKey(6),"s");savedFlag(data,LbcDropRequests.fulfilledKey(6),"s");
            savedFlag(data,"fixture:unrelated","x");byte[] original=JSON.toJson(data).getBytes(java.nio.charset.StandardCharsets.UTF_8);Files.write(legacy,original);
            require(dispatcher.execute("droprequests",source)==1,"new offline requests use the same asynchronous list");
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);
            server.managedBlock(()->output.stream().anyMatch(x->x.startsWith("Unfulfilled manual prizes:"))||System.nanoTime()>=deadline);
            require(output.stream().anyMatch(x->x.startsWith(name+" [")&&x.contains(" drop_4 "))
                    &&output.stream().noneMatch(x->x.startsWith(name+" [")&&(x.contains(" drop_5 ")||x.contains(" drop_6 "))),"list requires earned, incomplete native criteria; ignores bogus done and completed requests");
            require(dispatcher.execute("skywars droprequest made "+name+" 5",source)==0&&!row.legacyUnlocks.contains(LbcDropRequests.earnedKey(5)),"unearned new request cannot be fulfilled or fabricated");
            require(dispatcher.execute("advancement grant "+name+" only "+LbcDropRequests.earnedKey(5),source)==1,"native offline grant uses the same canonical synchronization");
            for(int id=4;id<=6;id++) {
                String earned=LbcDropRequests.earnedKey(id),done=LbcDropRequests.fulfilledKey(id);
                require(dispatcher.execute("skywars droprequest made "+name+" "+id,source)>=0,"all three new IDs accepted by owner command parser");
                require(row.legacyUnlocks.contains(earned)&&row.legacyUnlocks.contains(done)
                        &&files.read(uuid).progress(done,flag(game,done).value().requirements()).isDone(),"offline made preserves ownership and records matching completion");
                require(dispatcher.execute("skywars droprequest unmade "+name+" "+id,source)==1
                        &&LbcDropRequests.pending(row).contains(id)&&row.dropRequestOverrides.contains(Integer.toString(id)),"offline unmade restores only that earned request");
                var disk=PlayerStore.load().get(uuid);
                require(disk.dropRequestOverrides.contains(Integer.toString(id))&&!disk.legacyUnlocks.contains(done),"normalization/reload preserves new explicit unmade authority");
                String query="advancement query "+name+" ";
                require(dispatcher.execute(query+earned,source)==1&&dispatcher.execute(query+done,source)==0,"offline presence/completion query agrees with canonical state");
                byte[] before=Files.readAllBytes(current);Path temp=Path.of("config/luckywars/players.json.tmp");require(!Files.exists(temp),"exclusive failure sentinel");
                Files.createDirectory(temp);Path sentinel=temp.resolve("ny-request");Files.writeString(sentinel,"owned");
                try {require(dispatcher.execute("skywars droprequest made "+name+" "+id,source)==0
                        &&Arrays.equals(before,Files.readAllBytes(current))&&!row.legacyUnlocks.contains(done),"failed offline commit restores both saved progress and profile");}
                finally{Files.deleteIfExists(sentinel);Files.deleteIfExists(temp);}
                require(dispatcher.execute("advancement grant "+name.toLowerCase(java.util.Locale.ROOT)+" only "+done,source)==1
                        &&dispatcher.execute(query+done,source)==1,"new completion supports existing case-insensitive offline advancement commands");
            }
            require(Arrays.equals(original,Files.readAllBytes(legacy))&&files.read(uuid).data().has("fixture:unrelated"),"legacy file and unrelated advancements remain intact");
            var online=game.players().get(f.owner.getUUID());String player=f.owner.getScoreboardName();
            for(int id=4;id<=6;id++) {
                String earned=LbcDropRequests.earnedKey(id),done=LbcDropRequests.fulfilledKey(id);
                require(online.legacyUnlocks.contains(earned),"new online entitlement came from a real committed case payout");
                require(dispatcher.execute("skywars droprequest made "+player+" "+id,source)==1
                        &&f.owner.getAdvancements().getOrStartProgress(flag(game,done)).isDone(),"online made projects the same completion advancement");
                require(dispatcher.execute("skywars droprequest unmade "+player+" "+id,source)==1
                        &&dispatcher.execute("skywars droprequest unmade "+player+" "+id,source)==0,"online unmade is idempotent and keeps earned ownership");
                progress(f,done,true);LbcSourceUnlocks.importLegacy(f.owner,online);
                require(!online.legacyUnlocks.contains(done)&&LbcDropRequests.pending(online).contains(id),"stale native completion cannot override an explicit new unmade");
                LbcSourceUnlocks.publish(f.owner,online);
                require(!f.owner.getAdvancements().getOrStartProgress(flag(game,done)).isDone(),"projection repair clears the stale new completion");
            }
        } finally {
            Files.deleteIfExists(current);Files.deleteIfExists(legacy);if(madeDirectory)Files.deleteIfExists(files.legacy());
        }
    }

    public static void run(GameController game) {
        var profiles=game.players().checkpointProfiles();var savedFlags=new LinkedHashMap<AdvancementHolder,Boolean>();
        boolean newYear=game.config().eventNewYear,halloween=game.config().eventHalloween;
        var stage=game.stage();
        try(var f=new WoolBucketChecks.Fixture(game,false)) {
            var stageField=GameController.class.getDeclaredField("stage");stageField.setAccessible(true);
            var readyField=GameController.class.getDeclaredField("lobbyReady");readyField.setAccessible(true);boolean ready=readyField.getBoolean(game);
            for(int id=1;id<=6;id++)for(String key:List.of(LbcDropRequests.earnedKey(id),LbcDropRequests.fulfilledKey(id))) {
                var value=flag(game,key);savedFlags.put(value,f.owner.getAdvancements().getOrStartProgress(value).isDone());
                require(LbcSourceUnlocks.valid(key)&&!LbcSourceUnlocks.administrativeIds().contains(key),"all six flags retain the separate manual-prize administration boundary");
                progress(f,key,false);
            }
            require(!LbcSourceUnlocks.valid("swrg:rewards/drop_7")&&!LbcSourceUnlocks.valid("swrg:rewards/turnir/trophy4"),"finite request catalog does not expand unrelated trophies");
            try {
                f.prepareParticipants();stageField.set(game,GameController.Stage.LOBBY);readyField.setBoolean(game,true);
                var p=game.players().get(f.owner.getUUID());p.casePending="";p.legacyUnlocks.removeIf(LbcDropRequests::requestFlag);p.dropRequestOverrides.clear();
                catalogsAndPayouts(f);commands(f);
            } finally {
                clear(game.cases(),game.players().get(f.owner.getUUID()),f.owner);f.owner.closeContainer();
                for(var entry:savedFlags.entrySet())for(String criterion:entry.getKey().value().criteria().keySet()) {
                    if(entry.getValue())f.owner.getAdvancements().award(entry.getKey(),criterion);else f.owner.getAdvancements().revoke(entry.getKey(),criterion);
                }
                stageField.set(game,stage);readyField.setBoolean(game,ready);
            }
        } catch(Exception failure){throw new IllegalStateException("Native New Year manual requests",failure);}
        finally {
            game.config().eventNewYear=newYear;game.config().eventHalloween=halloween;game.players().restoreProfiles(profiles);
            try{game.players().saveAtomic();}catch(java.io.IOException failure){throw new IllegalStateException("Restore request profiles",failure);}
        }
        SkyWars2.LOGGER.info("[check] PASS new-year-drop-requests (separate IDs4..6, retired live pools/legacy journal replay, durable native awards and duplicate compensation, owner-only online/offline made/unmade, real criteria/list/query, reload/projection authority and disk rollback)");
    }
}
