package me.skywars2.game;

import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import me.skywars2.SkyWars2;
import me.skywars2.game.academy.LbcAcademy;
import me.skywars2.game.items.ItemData;
import me.skywars2.game.items.loot.LbcAllItemPools;
import me.skywars2.game.items.tmt.LbcTmtAbilities;
import me.skywars2.game.items.tmt.LbcTmtItems;
import me.skywars2.game.world.terrain.LbcConsumedBlock;
import me.skywars2.game.world.terrain.LbcCunnyItems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.entries.*;
import net.minecraft.world.level.storage.loot.parameters.*;

/** Complete set comparisons and native entry/factory execution, never a histogram completeness claim. */
public final class UniformItemPoolChecks {
    private UniformItemPoolChecks(){}
    private static void require(boolean value,String why){if(!value)throw new IllegalStateException("Uniform item pools: "+why);}
    public static void run(GameController game){
        var player=Objects.requireNonNull(game.server().getPlayerList().getPlayer(GameChecks.offlineUuid("TestAlpha")));
        var service=game.items().allItemPools();service.initialize();
        var custom=service.slots(LbcAllItemPools.Domain.CUSTOM);var vanilla=service.slots(LbcAllItemPools.Domain.VANILLA);var union=service.slots(LbcAllItemPools.Domain.UNION);
        require(new HashSet<>(custom).size()==custom.size()&&new HashSet<>(vanilla).size()==vanilla.size()&&new HashSet<>(union).size()==union.size(),"one ticket per named logical slot");
        var expectedVanilla=new TreeSet<String>();
        for(var id:BuiltInRegistries.ITEM.keySet())if(id.getNamespace().equals("minecraft")&&BuiltInRegistries.ITEM.getValue(id)!=Items.AIR)expectedVanilla.add("vanilla/"+id);
        require(expectedVanilla.equals(new TreeSet<>(vanilla)),"exact full current non-AIR vanilla registry membership");
        var expectedUnion=new HashSet<>(custom);expectedUnion.addAll(vanilla);
        require(expectedUnion.equals(new HashSet<>(union))&&union.size()==custom.size()+vanilla.size(),"equal single index over the full union; no fixed branch probability");
        require(Collections.frequency(custom,"factory/tmt")==1&&Collections.frequency(union,"factory/tmt")==1&&!vanilla.contains("factory/tmt"),"exactly one TMT logical ticket across all five forms");
        for(var id:BuiltInRegistries.ITEM.keySet())if(id.getNamespace().equals("skywars2")&&!LbcTmtItems.output(BuiltInRegistries.ITEM.getValue(id))&&!id.toString().equals("skywars2:tmt_token"))
            require(service.representedNativeItems().contains(id)||service.excludedNativeItems().containsKey(id),"every registered native gameplay item represented or explicitly excluded: "+id);
        JsonObject manifest;
        try(var input=UniformItemPoolChecks.class.getResourceAsStream("/skywars2/all_item_pools.json")){
            require(input!=null,"packaged structural membership oracle");manifest=JsonParser.parseReader(new InputStreamReader(input,StandardCharsets.UTF_8)).getAsJsonObject();
        }catch(Exception error){throw new IllegalStateException("Uniform pool oracle",error);}
        var chefSword=Identifier.parse("skywars2:oguzok_sword");
        require(service.excludedNativeItems().containsKey(chefSword)&&!service.representedNativeItems().contains(chefSword)
                &&!union.contains("native/"+chefSword),"Chef weapon is never a random reward");
        require(UniformItemPoolChecks.class.getResource("/data/lbc/loot_table/items/oguzok_sword.json")==null,
                "Chef weapon has no generated singleton loot table");
        var expectedCustom=new HashSet<String>();
        var upgradeSlots=new HashSet<String>();var coinSlots=new HashSet<String>();
        for(var value:manifest.getAsJsonArray("custom")){
            var row=value.getAsJsonObject();String id=row.get("id").getAsString();
            var carrier=Identifier.parse(row.getAsJsonObject("identity").get("carrier").getAsString());
            boolean upgrade=LbcAcademy.baseWandItem(BuiltInRegistries.ITEM.getValue(carrier))!=BuiltInRegistries.ITEM.getValue(carrier);
            boolean coin=row.getAsJsonArray("sources").asList().stream().anyMatch(source->source.getAsString().startsWith("lbc:new_year/memcoin"));
            if(coin)coinSlots.add(id);
            require(expectedCustom.add(id)&&custom.contains(id)!=(upgrade||coin),"no Academy or currency identities in lottery: "+id);
            if(upgrade){
                upgradeSlots.add(id);
                require(!union.contains(id)&&service.excludedNativeItems().containsKey(carrier),"no Academy upgrade in mixed lottery: "+id);
            }
            require(!row.getAsJsonArray("profiles").isEmpty(),"authored slot keeps its contextual source profiles");
            for(var profile:row.getAsJsonArray("profiles"))require(manifest.getAsJsonObject("entryNodes").has(profile.getAsJsonObject().get("entry").getAsString()),"all source profile roots resolve into the interned native graph");
        }
        require(!upgradeSlots.isEmpty(),"Academy-only slots exercised");
        require(coinSlots.size()==4&&Collections.disjoint(union,coinSlots),"all four coin templates excluded from mixed lottery");
        for(var type:service.types())for(var domain:List.of(LbcAllItemPools.Domain.CUSTOM,LbcAllItemPools.Domain.UNION))
            require(!service.slots(domain,List.of(type)).contains("native/"+chefSword)
                    &&Collections.disjoint(service.slots(domain,List.of(type)),upgradeSlots)
                    &&Collections.disjoint(service.slots(domain,List.of(type)),coinSlots),"no Chef, Academy or currency templates in "+domain+"/"+type);
        require(custom.stream().filter(id->id.startsWith("custom/")).allMatch(expectedCustom::contains),"no invented authored identity or silent authored omission");
        for(var value:manifest.getAsJsonArray("accounting")){
            var row=value.getAsJsonArray();String disposition=row.get(2).getAsString();
            require(!disposition.startsWith("custom/")||expectedCustom.contains(disposition),"every accounted source leaf maps to an actual logical slot");
            require(manifest.getAsJsonObject("sourceHashes").has(row.get(0).getAsString())&&manifest.getAsJsonObject("origins").has(row.get(1).getAsString()),"every membership claim retains its exact source closure");
        }
        require(manifest.getAsJsonArray("blocked").isEmpty(),"no silently unsupported source entry/composite/reference");
        var params=new LootParams.Builder(player.level()).withParameter(LootContextParams.ORIGIN,player.position()).withOptionalParameter(LootContextParams.THIS_ENTITY,player).create(LootContextParamSets.COMMAND);
        var context=new LootContext.Builder(params).withOptionalRandomSource(net.minecraft.util.RandomSource.create(0x554e49464f524dL)).create(Optional.empty());
        legacyDropRoot(game,params);
        String consumed="native/skywars2:consumed_block";
        require(Collections.frequency(custom,consumed)==1&&Collections.frequency(union,consumed)==1&&!vanilla.contains(consumed),"playable consumed block has exactly one native logical ticket in custom and union");
        require(!service.excludedNativeItems().containsKey(Identifier.parse("skywars2:consumed_block"))
                &&manifest.getAsJsonObject("allowedDefaultNative").has("skywars2:consumed_block"),"real consumed block admission is separate from TMT ability classification");
        var consumedOutput=new ArrayList<ItemStack>();service.drawSlot(LbcAllItemPools.Domain.CUSTOM,custom.indexOf(consumed),context,consumedOutput::add);
        require(consumedOutput.size()==1&&ItemStack.matches(consumedOutput.getFirst(),LbcConsumedBlock.ITEM.getDefaultInstance())
                &&Identifier.parse("lbc:consumed_block").equals(consumedOutput.getFirst().get(DataComponents.ITEM_MODEL))
                &&consumedOutput.getFirst().getItem() instanceof BlockItem blockItem&&blockItem.getBlock()==LbcConsumedBlock.BLOCK,"consumed block output retains the complete native registered model and real placeable block item");
        for(var evidence:manifest.getAsJsonObject("nativeEvidence").entrySet()){
            String nativeId=evidence.getKey();
            var authored=java.util.stream.StreamSupport.stream(manifest.getAsJsonArray("custom").spliterator(),false)
                    .map(JsonElement::getAsJsonObject).filter(row->row.getAsJsonObject("identity").get("carrier").getAsString().equals(nativeId)).toList();
            require(!authored.isEmpty(),"audited native extra has full authored profiles: "+nativeId);
            for(var row:authored){
                var output=new ArrayList<ItemStack>();
                String id=row.get("id").getAsString();
                if(upgradeSlots.contains(id)){
                    var command=new JsonObject();command.addProperty("type","skywars2:uniform_item");
                    command.addProperty("domain","custom");command.addProperty("slot",id);
                    var ops=game.server().reloadableRegistries().lookup().createSerializationContext(JsonOps.INSTANCE);
                    var entry=LootPoolEntries.CODEC.parse(ops,command).getOrThrow();
                    entry.expand(context,choice->choice.createItemStack(output::add,context));
                }else service.drawSlot(LbcAllItemPools.Domain.CUSTOM,custom.indexOf(id),context,output::add);
                require(output.size()==1&&BuiltInRegistries.ITEM.getKey(output.getFirst().getItem()).toString().equals(nativeId),"audited native extra uses its exact native transport");
                var stack=output.getFirst();require(stack.has(DataComponents.CUSTOM_NAME)&&stack.has(DataComponents.LORE)&&stack.has(DataComponents.ITEM_MODEL),"full native source presentation, no bare transport: "+nativeId);
                if(nativeId.startsWith("skywars2:academy_"))require(ItemData.intValue(stack,"upgraded",0)==1&&ItemData.intValue(stack,"mode",0)==1&&ItemData.intValue(stack,"upgrade_available",0)==1&&ItemData.intValue(stack,"upgradable",1)==0,"qualified Academy final native flags retained");
                else if(nativeId.startsWith("skywars2:cunny_"))require(LbcCunnyItems.variant(stack)==Integer.parseInt(nativeId.substring("skywars2:cunny_".length())),"exact authored indexed Cunny profile");
            }
        }
        for(String nativeId:List.of("skywars2:mana_potion","skywars2:mana_splash_potion","skywars2:mana_lingering_potion")){
            require(!custom.contains("native/"+nativeId),"bare mana transport cannot add an empty-dose ticket");boolean found=false;
            for(var value:manifest.getAsJsonArray("custom")){
                var row=value.getAsJsonObject();if(!row.getAsJsonObject("identity").get("carrier").getAsString().equals(nativeId))continue;
                var output=new ArrayList<ItemStack>();service.drawSlot(LbcAllItemPools.Domain.CUSTOM,custom.indexOf(row.get("id").getAsString()),context,output::add);
                require(output.size()==1&&output.getFirst().getOrDefault(DataComponents.POTION_CONTENTS,net.minecraft.world.item.alchemy.PotionContents.EMPTY).hasEffects(),"every authored mana logical dose retains its actual payload");found=true;
            }
            require(found,"mana transport represented by its real source dose domain");
        }
        require(service.complete(),"all current registered native IDs have an authored or explicitly audited complete-default admission");
        guiIsolation(game,player,manifest,custom);
        shockQuantityBoundary(game,manifest,params);
        // Raw authored quantities include zero and overstack outcomes. Validate their
        // unchanged components, then the actual native public materialization boundary.
        // Positive count/max-stack wrappers are independently checked below.
        int restoredDrops=0;
        for(int i=0;i<custom.size();i++){
            var output=new ArrayList<ItemStack>();service.drawSlot(LbcAllItemPools.Domain.CUSTOM,i,context,output::add);
            require(output.size()==1&&output.getFirst().getCount()>=0,"every raw custom index emits exactly one source stack callback: "+custom.get(i));
            var stack=output.getFirst();
            require(!LbcAcademy.isUpgradedWand(stack.getItem()),"normal draw cannot bypass Academy");
            require(!ItemData.contains(stack,"new_year_memcoin"),"random draw cannot issue currency: "+custom.get(i));
            if(stack.is(Items.REPEATING_COMMAND_BLOCK)&&ItemData.intValue(stack,"imba",0)==1&&ItemData.intValue(stack,"drop",0)==1){
                require(stack.has(DataComponents.CUSTOM_NAME)&&stack.has(DataComponents.LORE)
                        &&stack.get(DataComponents.ITEM_MODEL)!=null&&stack.get(DataComponents.ITEM_MODEL).getNamespace().equals("lbc"),
                        "IMBA payload inherits the authored model, translated name and lore: "+custom.get(i));
                restoredDrops++;
            }
            rawBoundary(stack,player.level(),custom.get(i));
        }
        require(restoredDrops==41,"all 41 IMBA drops retain flags and authored presentation");
        allCustomWrappers(game,params,custom);
        // The index seam covers every vanilla ticket with real native output.
        for(int i=0;i<vanilla.size();i++){
            var output=new ArrayList<ItemStack>();service.drawSlot(LbcAllItemPools.Domain.VANILLA,i,context,output::add);
            require(output.size()==1&&("vanilla/"+BuiltInRegistries.ITEM.getKey(output.getFirst().getItem())).equals(vanilla.get(i)),"every vanilla index materializes its own native item exactly once");
        }
        var forms=new HashSet<Item>();var tmt=new ArrayList<ItemStack>();int factory=custom.indexOf("factory/tmt");
        for(int i=0;i<128;i++){
            var output=new ArrayList<ItemStack>();service.drawSlot(LbcAllItemPools.Domain.CUSTOM,factory,context,output::add);
            require(output.size()==1&&LbcTmtItems.matches(output.getFirst())&&LbcTmtItems.output(output.getFirst().getItem()),"winning TMT ticket invokes the real fresh runtime generator");
            var stack=output.getFirst();forms.add(stack.getItem());tmt.add(stack);
        }
        require(forms.size()==5,"all five genuine native forms reached by the one seeded factory slot");
        require(tmt.getFirst()!=tmt.get(1)&&!ItemStack.isSameItemSameComponents(tmt.getFirst(),tmt.get(1)),"each winning factory ticket creates fresh private properties");
        var second=tmt.get(1).copy();tmt.getFirst().setCount(0);require(ItemStack.matches(second,tmt.get(1)),"generated outputs do not alias private state");
        wrappers(game,context,params,factory,custom.size());
        SkyWars2.LOGGER.info("[check] PASS uniform-item-pools (exact authored/native/vanilla membership, one union index, source-profile closure, one fresh five-form TMT factory and native count wrappers); complete={} findings={}",service.complete(),service.findings().size());
    }
    private static void guiIsolation(GameController game,net.minecraft.server.level.ServerPlayer player,JsonObject manifest,List<String> custom){
        require(!custom.contains("custom/60130d839b46a36fe6ee"),"orphaned legacy menu paper cannot reappear through the all-item pool");
        require(manifest.getAsJsonObject("excludedSourceRoots").has("lbc:item_defs/minecraft/paper__60130d839b46"),"copied UI definition has an explicit service exclusion");
        for(String carrier:List.of("skywars2:lucky_block","skywars2:kill_button","skywars2:win_button"))
            require(java.util.stream.StreamSupport.stream(manifest.getAsJsonArray("custom").spliterator(),false)
                    .anyMatch(value->value.getAsJsonObject().getAsJsonObject("identity").get("carrier").getAsString().equals(carrier)),
                    "playable item stays eligible even when used as a menu preview or named a button: "+carrier);
        var gui=game.lbc().rollTable(player.level(),player.position(),player,"lbc:gui/page/9000/9");
        require(gui.size()==1&&Identifier.parse("lbc:windik").equals(gui.getFirst().get(DataComponents.ITEM_MODEL)),
                "actual GUI loot table still returns its original menu icon");
    }
    /** validateComponents is private in26.3; public strict validation of an identical
     * count1 copy runs that native validator without conflating raw loot quantity. */
    private static void rawBoundary(ItemStack raw,net.minecraft.server.level.ServerLevel level,String label){
        int count=raw.getCount(),maximum=raw.getMaxStackSize();
        var strict=ItemStack.validateStrict(raw);boolean oversized=count>maximum;
        if(!raw.isEmpty()){
            var componentWitness=raw.copyWithCount(1);
            require(ItemStack.isSameItemSameComponents(raw,componentWitness),"component witness preserves exact native item/components: "+label);
            require(ItemStack.validateStrict(componentWitness).error().isEmpty(),"native raw COMPONENT invariants: "+label+" error="+ItemStack.validateStrict(componentWitness).error());
        }
        require(strict.error().isPresent()==oversized,"raw strict failure iff authored outer quantity exceeds native maximum: "+label+" count="+count+" max="+maximum+" error="+strict.error());
        if(oversized)require(strict.error().orElseThrow().message().equals("Item stack with stack size of "+count+" was larger than maximum: "+maximum),"precise native raw quantity failure, no unrelated component exception: "+label);
        var materialized=new ArrayList<ItemStack>();
        LootTable.createStackSplitter(level,materialized::add).accept(raw.copy());
        long sum=0;
        for(var stack:materialized){
            require(ItemStack.validateStrict(stack.copyWithCount(1)).error().isEmpty(),"native public output preserves valid components: "+label);
            if(!oversized||count>99)require(ItemStack.validateStrict(stack).error().isEmpty(),"ordinary public split output remains strictly valid: "+label);
            require(ItemStack.isSameItemSameComponents(raw,stack),"native splitter preserves exact source item and every component: "+label);
            if(count>0)require(!stack.isEmpty()&&stack.getCount()>0,"positive source quantity cannot produce empty public stacks: "+label);
            else require(stack.isEmpty()&&stack.getCount()==0,"zero source callback retains native empty-output semantics: "+label);
            sum+=stack.getCount();
        }
        require(sum==count,"native splitter preserves complete authored quantity: "+label+" raw="+count+" final="+sum);
        if(oversized&&count<=99)require(materialized.size()==1&&materialized.getFirst().getCount()==count,"persistable oversized loot remains one stack without component overrides: "+label);
        require(raw.getCount()==count&&raw.getMaxStackSize()==maximum,"validation never mutates source raw quantity/components: "+label);
    }
    private static void shockQuantityBoundary(GameController game,JsonObject manifest,LootParams params){
        JsonObject selected=null;
        for(var value:manifest.getAsJsonArray("custom"))if(value.getAsJsonObject().get("id").getAsString().equals("custom/e9c3ec574855f44e9a2b"))selected=value.getAsJsonObject();
        require(selected!=null,"shock potion source identity witness exists");
        var nodes=manifest.getAsJsonObject("entryNodes");JsonObject wrapper=null;
        for(var value:selected.getAsJsonArray("profiles")){
            var node=nodes.getAsJsonObject(value.getAsJsonObject().get("entry").getAsString());
            while(node.has("children")){
                var children=node.getAsJsonArray("children");
                require(children.size()==1,"source shock profile follows singleton boundaries");
                var modifier=node.get("modifier");
                if(modifier instanceof JsonObject function&&function.get("count") instanceof JsonObject count
                        &&count.has("min")&&count.get("min").getAsInt()==3&&count.get("max").getAsInt()==6){
                    require(wrapper==null,"one exact source shock3..6 outer profile");wrapper=node;
                }
                node=nodes.getAsJsonObject(children.get(0).getAsString());
            }
        }
        require(wrapper!=null&&wrapper.getAsJsonArray("children").size()==1,"source shock profile retains outer3..6 native count modifier");
        var leaf=nodes.getAsJsonObject(wrapper.getAsJsonArray("children").get(0).getAsString());
        require(leaf.get("name").getAsString().equals("minecraft:lingering_potion"),"source shock leaf is actual vanilla lingering potion");
        // A real native table modifier has exactly the source boundary ordering:
        // leaf functions first, enclosing caller modifier afterward.
        var source=new JsonObject();var pools=new JsonArray();var pool=new JsonObject();var entries=new JsonArray();
        entries.add(leaf.deepCopy());pool.addProperty("rolls",1);pool.add("entries",entries);pools.add(pool);source.add("pools",pools);
        var ops=game.server().reloadableRegistries().lookup().createSerializationContext(JsonOps.INSTANCE);
        var unwrapped=LootTable.DIRECT_CODEC.parse(ops,source).getOrThrow();
        source.add("modifier",wrapper.get("modifier").deepCopy());
        var table=LootTable.DIRECT_CODEC.parse(ops,source).getOrThrow();
        for(int seed=0;seed<8;seed++){
            var context=new LootContext.Builder(params).withOptionalRandomSource(net.minecraft.util.RandomSource.create(seed)).create(Optional.empty());
            var output=new ArrayList<ItemStack>();table.getRandomItemsRaw(context,output::add);
            require(output.size()==1&&output.getFirst().is(Items.LINGERING_POTION)&&output.getFirst().getCount()>=3&&output.getFirst().getCount()<=6&&output.getFirst().getMaxStackSize()==64,"native source outer3..6 uses the configured potion maximum64");
            var raw=output.getFirst();var original=new ArrayList<ItemStack>();
            unwrapped.getRandomItemsRaw(new LootContext.Builder(params).withOptionalRandomSource(net.minecraft.util.RandomSource.create(seed)).create(Optional.empty()),original::add);
            require(original.size()==1&&original.getFirst().getCount()==1&&ItemStack.isSameItemSameComponents(raw,original.getFirst()),
                    "native source outer3..6 changes only the authored potion quantity");
            if(seed==0)SkyWars2.LOGGER.info("[check] uniform source shock quantity witness: raw_count={} max_stack={}",raw.getCount(),raw.getMaxStackSize());
            rawBoundary(raw,params.getLevel(),"shock_potion/source3..6/seed"+seed);
        }
    }
    private static void allCustomWrappers(GameController game,LootParams params,List<String> custom){
        var ops=game.server().reloadableRegistries().lookup().createSerializationContext(JsonOps.INSTANCE);
        for(int count:List.of(64,99)){
            var source=JsonParser.parseString("{\"type\":\"skywars2:uniform_item\",\"domain\":\"custom\",\"modifier\":[{\"type\":\"minecraft:set_count\",\"count\":"+count+"},{\"type\":\"minecraft:limit_count\",\"limit\":{\"max\":99}}]}");
            var entry=LootPoolEntries.CODEC.parse(ops,source).getOrThrow();
            for(int index=0;index<custom.size();index++){
                var actual=new LootContext.Builder(params).withOptionalRandomSource(new FirstIndexRandom(custom.size(),index)).create(Optional.empty());
                var expanded=new ArrayList<LootPoolEntry>();require(entry.expand(actual,expanded::add)&&expanded.size()==1,"native full custom wrapper expands once");
                var output=new ArrayList<ItemStack>();expanded.getFirst().createItemStack(output::add,actual);
                require(output.size()==1&&!output.getFirst().isEmpty()&&output.getFirst().getCount()==count
                        &&ItemStack.validateStrict(output.getFirst().copyWithCount(1)).error().isEmpty(),"every custom logical index materializes through count"+count+"/max99: "+custom.get(index));
                require(ItemStack.validateStrict(output.getFirst().copyWithCount(1)).error().isEmpty(),"native wrapped component invariants for "+custom.get(index));
            }
        }
    }
    private static void wrappers(GameController game,LootContext context,LootParams params,int factory,int customSize){
        var ops=game.server().reloadableRegistries().lookup().createSerializationContext(JsonOps.INSTANCE);
        for(int count:List.of(64,99)){
            var source=JsonParser.parseString("{\"type\":\"skywars2:uniform_item\",\"domain\":\"vanilla\",\"modifier\":[{\"type\":\"minecraft:set_count\",\"count\":"+count+"},{\"type\":\"minecraft:limit_count\",\"limit\":{\"max\":99}}]}");
            var entry=LootPoolEntries.CODEC.parse(ops,source).getOrThrow();var expanded=new ArrayList<LootPoolEntry>();require(entry.expand(context,expanded::add)&&expanded.size()==1,"real native registered uniform entry expands once");
            var output=new ArrayList<ItemStack>();expanded.getFirst().createItemStack(output::add,context);
            require(output.size()==1&&output.getFirst().getCount()==count&&ItemStack.validateStrict(output.getFirst().copyWithCount(1)).error().isEmpty(),"native outer count"+count+" count-only wrappers survive selection");
            var roundtrip=LootPoolEntries.CODEC.parse(ops,LootPoolEntries.CODEC.encodeStart(ops,entry).getOrThrow()).getOrThrow();require(roundtrip instanceof LbcAllItemPools.Entry,"custom entry MapCodec native roundtrip");
            var factorySource=source.deepCopy().getAsJsonObject();factorySource.addProperty("domain","custom");
            var factoryContext=new LootContext.Builder(params).withOptionalRandomSource(new FirstIndexRandom(customSize,factory)).create(Optional.empty());
            var nativeFactory=LootPoolEntries.CODEC.parse(ops,factorySource).getOrThrow();var factoryEntries=new ArrayList<LootPoolEntry>();
            require(nativeFactory.expand(factoryContext,factoryEntries::add)&&factoryEntries.size()==1,"real uniform factory entry expands once");
            var generated=new ArrayList<ItemStack>();factoryEntries.getFirst().createItemStack(generated::add,factoryContext);
            require(generated.size()==1&&LbcTmtItems.matches(generated.getFirst())&&generated.getFirst().getCount()==count
                    &&ItemStack.validateStrict(generated.getFirst().copyWithCount(1)).error().isEmpty()&&!LbcTmtAbilities.read(generated.getFirst()).isEmpty()&&LbcTmtAbilities.read(generated.getFirst()).size()<=7,
                    "native count"+count+" count-only wrappers retain full freshly generated TMT private components");
        }
    }
    private static final class FirstIndexRandom extends net.minecraft.world.level.levelgen.LegacyRandomSource {
        final int bound,index;boolean selected;
        FirstIndexRandom(int bound,int index){super(0x554e49464f524dL);this.bound=bound;this.index=index;}
        @Override public int nextInt(int bound){if(!selected){require(bound==this.bound,"one actual uniform outer-domain bound");selected=true;return index;}return super.nextInt(bound);}
    }
    private static void legacyDropRoot(GameController game,LootParams params){
        JsonObject root;
        try(var input=UniformItemPoolChecks.class.getResourceAsStream("/data/lbc/loot_table/random_glack_1.json")){
            root=JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(input),StandardCharsets.UTF_8)).getAsJsonObject();
        }catch(java.io.IOException error){throw new IllegalStateException(error);}
        var expected=new HashMap<String,Integer>();
        expected.put("lbc:luckyblock_without_rec",130);expected.put("lbc:loliluckyblock",10);expected.put("lbc:nekolucky_items",10);expected.put("lbc:random_item",20);expected.put("lbc:imba/lucky_items_imba",5);
        for(String name:List.of("infinity_no_shulker","bob","aimbob","hohlopitek","hedgehog_wall","infinity_tuntija","reactive_shish_item","end_of_technomagic","neko_set_nyauwu","neko_set_technomk2","voidman","divider_by_metal_pipe","greed_greed","feather_greed","cyborgboss","infinite_lucky_block"))expected.put("lbc:"+name,1);
        var entries=root.getAsJsonArray("pools").get(0).getAsJsonObject().getAsJsonArray("entries");
        var actual=new HashMap<String,Integer>();
        for(var value:entries){var entry=value.getAsJsonObject();require(entry.get("type").getAsString().equals("minecraft:loot_table"),"dungeon rewards use original drop branches, never the all-vanilla registry union");actual.put(entry.get("value").getAsString(),entry.has("weight")?entry.get("weight").getAsInt():1);}
        require(actual.equals(expected),"all 21 source dungeon/drop branches retain exact legacy weights, with vanilla only in its authored rare branch");
        int total=expected.values().stream().mapToInt(Integer::intValue).sum(),offset=0;
        var key=ResourceKey.create(Registries.LOOT_TABLE,Identifier.parse("lbc:random_glack_1"));
        var table=game.server().reloadableRegistries().getLootTable(key);
        for(var value:entries){
            var entry=value.getAsJsonObject();var random=new FirstIndexRandom(total,offset);var output=new ArrayList<ItemStack>();
            table.getRandomItemsRaw(new LootContext.Builder(params).withOptionalRandomSource(random).create(Optional.empty()),output::add);
            require(random.selected&&!output.isEmpty()&&output.stream().noneMatch(ItemStack::isEmpty),"real native legacy branch emits usable source loot: "+entry.get("value"));
            offset+=entry.has("weight")?entry.get("weight").getAsInt():1;
        }
        SkyWars2.LOGGER.info("[check] Dungeon legacy loot: all21 actual weighted branches emitted native loot; total weight {}",total);
    }
}
