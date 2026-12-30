package me.skywars2.game;

import com.google.gson.Gson;
import eu.pb4.sgui.api.ClickType;
import eu.pb4.sgui.api.SguiUtils;
import eu.pb4.sgui.api.gui.SimpleGui;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import me.skywars2.SkyWars2;
import me.skywars2.game.gui.GameMenus;
import me.skywars2.game.gui.LbcCases;
import me.skywars2.game.gui.NewYearRewardIcons;
import me.skywars2.game.gui.hud.NameFrames;
import me.skywars2.game.items.wands.LbcIceWand;
import me.skywars2.game.players.NewYearDrops;
import me.skywars2.game.players.PlayerStore;
import me.skywars2.game.players.SeasonalLoot;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.FilterMask;
import net.minecraft.network.chat.LastSeenMessages;
import net.minecraft.network.chat.SignedMessageBody;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Real catalog/menu/nameplate packets and scheduled native cosmetic-only ice physics. */
public final class NewYearFrameChecks {
    private static final Gson JSON=new Gson();
    private static Scene running;
    private static void require(boolean value,String why){if(!value)throw new IllegalStateException("Seasonal frames: "+why);}
    private static SimpleGui gui(WoolBucketChecks.Fixture f){return (SimpleGui)SguiUtils.getCurrentGui(f.owner);}
    private static Dialog dialog(WoolBucketChecks.Fixture f){
        return f.client.packets().stream().filter(ClientboundShowDialogPacket.class::isInstance)
                .map(ClientboundShowDialogPacket.class::cast).toList().getLast().dialog().value();
    }
    private static void click(WoolBucketChecks.Fixture f,String verb,int index){
        var id=NewDropGuiChecks.actions(dialog(f)).filter(a->a.getPath().endsWith("/"+verb+"/"+index)).findFirst().orElseThrow();
        f.client.listener.handleCustomClickAction(new ServerboundCustomClickActionPacket(id,Optional.empty()));
    }
    private static int advance(Component text){
        int value=0;
        for(var c:NewDropGuiChecks.components(text).toList()){
            if(!(c.getContents() instanceof net.minecraft.network.chat.contents.PlainTextContents literal))continue;
            for(int code:literal.text().codePoints().toArray()){
                if(code>=0xe000&&code<0xe023||code>=0xe200&&code<0xe223)value+=17;
                else if(code>=0xe100&&code<0xe123)value+=2;
                else if(code>=0xe300&&code<0xe323||code>=0xe500&&code<0xe523)value-=17;
                else if(code>=0xe400&&code<0xe423)value-=2;
                else if(code==0xe622)value+=14;
                else if(code==0xec22)value-=14;
                else if(code>=0xe61f&&code<=0xe621)value+=code==0xe61f?16:8;
                else if(code>=0xec1f&&code<=0xec21)value-=code==0xec1f?16:8;
                else if(code>=0xf000&&code<=0xf200)value+=code-0xf000;
                else if(code>=0xf400&&code<=0xf600)value-=code-0xf400;
            }
        }
        return value;
    }
    private static void ledalityLore(WoolBucketChecks.Fixture f,boolean locked){
        var icon=gui(f).getGuiElement(3).getItemStack();
        var lines=icon.get(DataComponents.LORE).lines();
        require(net.minecraft.resources.Identifier.parse(locked?"lbc:locked_case_new_year":"skywars2:new_year_ledality")
                .equals(icon.get(DataComponents.ITEM_MODEL)),"Ledality model matches ownership");
        if(locked)require(lines.getFirst().getContents() instanceof TranslatableContents source
                &&source.getKey().equals("skywars2.new_year.from_santa"),"ice lock retains Santa source");
        var descriptions=lines.stream().filter(line->line.getContents() instanceof TranslatableContents t
                &&t.getKey().equals("skywars2.new_year.ledality.lore")).toList();
        require(descriptions.size()==1,"single Ledality description");
        var style=descriptions.getFirst().getStyle().applyTo(net.minecraft.network.chat.Style.EMPTY.withItalic(true));
        require(style.getColor()!=null&&style.getColor().getValue()==0xffffff&&!style.isItalic(),"white non-italic Ledality description");
    }
    private static void ledalityPackets(RegenerationBeltChecks.ScheduledClient client,int from,boolean expected,
                                        WoolBucketChecks.Fixture f){
        var packets=client.packets().subList(from,client.packets().size());
        var lines=packets.stream().filter(ClientboundSystemChatPacket.class::isInstance)
                .map(ClientboundSystemChatPacket.class::cast).map(ClientboundSystemChatPacket::content)
                .filter(line->line.getContents() instanceof TranslatableContents t
                        &&t.getKey().equals("skywars2.new_year.ledality.message")).toList();
        long sounds=packets.stream().filter(ClientboundSoundPacket.class::isInstance)
                .map(ClientboundSoundPacket.class::cast)
                .filter(s->s.getSound().value().location().toString().equals("minecraft:block.glass.break")).count();
        require(lines.size()==(expected?1:0)&&sounds==lines.size(),"Ledality message and glass sound only for player victims");
        if(!expected)return;
        var line=lines.getFirst();var args=((TranslatableContents)line.getContents()).getArgs();
        require(args.length==2&&f.owner.getScoreboardName().equals(args[0])&&f.other.getScoreboardName().equals(args[1])
                &&line.getStyle().isBold()&&line.getStyle().getColor().getValue()==0x55ffff,"aqua bold attacker then victim");
    }
    private static void chatLayout(WoolBucketChecks.Fixture f,Component framed,int below){
        var plates=f.game.items().cosmetics().nameplates();
        var body=new SignedMessageBody.Packed("hello",java.time.Instant.now(),17,LastSeenMessages.Packed.EMPTY);
        var type=ChatType.bind(ChatType.CHAT,f.owner.registryAccess(),framed);
        var packet=new ClientboundPlayerChatPacket(12,f.owner.getUUID(),5,Optional.empty(),body,Optional.empty(),FilterMask.PASS_THROUGH,type);
        var result=(ClientboundPlayerChatPacket)plates.project(f.owner,packet);
        require(result.chatType().decorate(Component.literal("hello")).getContents() instanceof TranslatableContents decoration
                &&decoration.getKey().equals("skywars2.chat.framed")&&result.chatType().name()==framed
                &&result.body()==body&&result.globalIndex()==12&&result.index()==5&&result.filterMask()==packet.filterMask()
                &&result.unsignedContent().isEmpty(),"separate sender row preserves chat payload");
        var death=Component.translatable("death.attack.player",framed,framed);
        var inline=(ClientboundSystemChatPacket)plates.project(f.owner,new ClientboundSystemChatPacket(death,false));
        var lines=inline.content().getString().split("\n",-1);
        require(lines.length==2+below&&lines[1].equals(death.getString())
                &&inline.content().getSiblings().stream().anyMatch(c->c==death),
                "one shared top margin, bottom margin only for ink below the ninth pixel, full-size names in the death sentence");
        var plain=new ClientboundSystemChatPacket(Component.literal("unchanged"),false);
        var hud=new ClientboundSystemChatPacket(death,true);
        require(plates.project(f.owner,plain)==plain&&plates.project(f.owner,hud)==hud,"unframed and action bar text untouched");
    }
    private static void catalogAndMenus(WoolBucketChecks.Fixture f)throws Exception{
        var game=f.game;var p=game.players().get(f.owner.getUUID());p.newYearDrops="[]";p.newYearUpgradePending="";p.casePending="";
        var savedUnlocks=new HashSet<>(p.lbcUnlocks);
        try{
            for(String gate:List.of("snowball_cannon","santa_contract","father_frost_staff","snowferz","ice_queen"))
                p.lbcUnlocks.add("lbc:true_advancements/event/new_year/"+gate);
            require(!game.menus().newDrop().hasInputs(f.owner),"achievement-only winter perks never provide deposits");
        }finally{p.lbcUnlocks.clear();p.lbcUnlocks.addAll(savedUnlocks);}
        require(NewYearDrops.fixedOutputs().size()==49&&SeasonalLoot.ARTIFACT_WEIGHT==4*SeasonalLoot.weight(NewYearDrops.entry(NewYearDrops.frameKind(1))),"artifact family has four common tickets");
        require(SeasonalLoot.weight(NewYearDrops.entry(NewYearDrops.LEDALITY))*50==SeasonalLoot.weight(NewYearDrops.entry(NewYearDrops.frameKind(1))),"Q500 legendary weight is inverse quality");
        require(SeasonalLoot.total()==18853&&SeasonalLoot.ARTIFACT_WEIGHT==4000,"original seasonal weights before redistributing frames");
        require(me.skywars2.game.gui.NewYearRewardIcons.model(NewYearDrops.REQUEST).equals("lbc:lucky_block"),
                "seasonal drop requests use the same lucky block model as Halloween");
        var rolls=new java.util.Random(20261227);
        var catalog=NewYearDrops.fixedOutputs();
        var rewards=new HashSet<>(List.of(NewYearDrops.GIFT_CAGE,NewYearDrops.REQUEST,NewYearDrops.LEDALITY,
                NewYearDrops.DEATH_STON,NewYearDrops.DEATH_ANVIL,NewYearDrops.DEATH_DISCONNECT,NewYearDrops.IGOR,NewYearDrops.GINGERBREAD));
        var additions=List.of(NewYearDrops.DEATH_BAFLED,NewYearDrops.SPIRAL,NewYearDrops.GOLEM,
                NewYearDrops.FISH,NewYearDrops.SOB,NewYearDrops.CORRECTION);
        var unseen=new HashSet<>(additions);
        rewards.addAll(additions);
        for(int i=0;i<additions.size();i++){
            var entry=catalog.get(43+i);
            require(entry.kind().equals(additions.get(i))&&entry.depositable()&&entry.quality()==(i==0?500:200)
                    &&SeasonalLoot.weight(entry)==(i==0?20:50)&&NewYearRewardIcons.iconIndex(entry.kind())==43+i,
                    "stable appended reward, quality and icon "+i);
        }
        for(int id=1;id<=35;id++)rewards.add(NewYearDrops.frameKind(id));
        require(catalog.stream().allMatch(entry->rewards.contains(entry.kind())),
                "fixed Santa rewards and New Drop targets exclude all achievement perks");
        rewards.add(NewYearDrops.ARTIFACT);
        require(catalog.get(37).kind().equals(NewYearDrops.DEATH_STON)&&catalog.get(38).kind().equals(NewYearDrops.DEATH_ANVIL)
                &&catalog.get(39).kind().equals("name_frame_35")&&catalog.get(39).depositable()&&SeasonalLoot.weight(catalog.get(39))==20,
                "frame 35 appends a Q500 reward without changing existing glyph or target IDs");
        var disconnect=catalog.get(40);
        require(disconnect.kind().equals(NewYearDrops.DEATH_DISCONNECT)&&disconnect.quality()==100
                &&disconnect.depositable()&&NewYearRewardIcons.iconIndex(disconnect.kind())==40,
                "rare disconnect sound appends a counted reward after frame 35");
        var igor=catalog.get(41);
        require(igor.kind().equals(NewYearDrops.IGOR)&&igor.quality()==500&&igor.depositable()
                &&SeasonalLoot.weight(igor)==20&&NewYearRewardIcons.iconIndex(igor.kind())==41,"legendary postfix at stable index 41");
        var gingerbread=catalog.get(42);
        require(gingerbread.kind().equals(NewYearDrops.GINGERBREAD)&&gingerbread.quality()==500&&gingerbread.depositable()
                &&SeasonalLoot.weight(gingerbread)==20&&NewYearRewardIcons.iconIndex(gingerbread.kind())==42
                &&NewYearRewardIcons.upgraderName(gingerbread.kind()).getContents() instanceof TranslatableContents winTitle
                &&winTitle.getKey().equals("skywars2.upgrader.type.win_effect"),"counted legendary victory effect at stable index 42");
        int frameCount=0,artifactCount=0,gamblerCount=0,disconnectCount=0,igorCount=0,gingerbreadCount=0;
        for(int i=0;i<20000;i++){
            String kind=SeasonalLoot.drawKind(rolls);
            unseen.remove(kind);
            if(NewYearDrops.frameId(kind)>0)frameCount++;
            if("name_frame_35".equals(kind))gamblerCount++;
            if(NewYearDrops.DEATH_DISCONNECT.equals(kind))disconnectCount++;
            if(NewYearDrops.IGOR.equals(kind))igorCount++;
            if(NewYearDrops.GINGERBREAD.equals(kind))gingerbreadCount++;
            if(NewYearDrops.ARTIFACT.equals(kind))artifactCount++;
        }
        require(unseen.isEmpty(),"Santa rolls reach all six appended rewards");
        require(gamblerCount>0,"seeded Santa rolls reach the final legendary frame");
        require(disconnectCount>0,"seeded Santa rolls reach the new rare sound");
        require(igorCount>0,"seeded Santa rolls reach the new legendary postfix");
        require(gingerbreadCount>0,"seeded Santa rolls reach the legendary victory effect");
        double oldFrames=(1-4000.0/18853)*17330/17853;
        require(Math.abs(frameCount/20000.0-oldFrames/2)<.01,"Santa halves the combined chance of all frames");
        require(Math.abs(artifactCount/(20000.0-frameCount)-(4000.0/18853)/(1-oldFrames))<.005,
                "artifacts retain their share of non-frame seasonal rewards");
        require(SeasonalLoot.weight(NewYearDrops.entry(NewYearDrops.DEATH_STON))==20
                &&SeasonalLoot.weight(NewYearDrops.entry(NewYearDrops.DEATH_ANVIL))==50
                &&SeasonalLoot.weight(disconnect)==100,"legendary, epic and rare sound tickets");
        for(int id=1;id<=35;id++){
            String kind=NewYearDrops.frameKind(id);var entry=NewYearDrops.entry(kind);
            require(entry.quality()==(id<=16?10:id<=26?100:id<=31?200:500),"16common/10rare/5epic/4legendary qualities");
            NewYearDrops.grant(p,NewYearDrops.Drop.fixed(kind));
        }
        game.menus().open(f.owner,GameMenus.Page.COSMETICS);
        var category=gui(f).getGuiElement(20).getItemStack().get(DataComponents.CUSTOM_NAME);
        require(!category.getStyle().applyTo(net.minecraft.network.chat.Style.EMPTY.withItalic(true)).isItalic()&&category.getSiblings().stream()
                .map(c->c.getStyle().getColor()).distinct().count()==13,"rainbow frame category explicitly opts out of item italics");
        gui(f).click(20,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
        require(gui(f).getGuiElement(17)!=null&&gui(f).getGuiElement(26)!=null,"first18 frames and next arrow");
        gui(f).click(26,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
        require(gui(f).getGuiElement(16)!=null&&gui(f).getGuiElement(17)==null&&gui(f).getGuiElement(26)==null,"last17 frames, no empty cells or next arrow");
        var title33=gui(f).getGuiElement(14).getItemStack().get(DataComponents.CUSTOM_NAME);
        require(title33.getSiblings().stream().map(c->c.getStyle().getColor().getValue()).toList()
                .equals(List.of(0xff5555,0xffff55,0x55ff55,0xff69b4)),"frame 33 preserves four letter colors under legendary styling");
        var icon35=gui(f).getGuiElement(16).getItemStack();
        var title35=icon35.get(DataComponents.CUSTOM_NAME);
        require(net.minecraft.resources.Identifier.parse("skywars2:name_frame_35").equals(icon35.get(DataComponents.ITEM_MODEL))
                &&title35.getContents() instanceof TranslatableContents label&&label.getKey().equals("skywars2.name_frame.35.name")
                &&title35.getStyle().getColor().getValue()==0xff5555&&!title35.getStyle().isItalic(),"frame 35 model and red legendary title");
        require(NewYearRewardIcons.entry(NewYearDrops.DEATH_STON,500,1).get(DataComponents.CUSTOM_NAME)
                .getStyle().getColor().getValue()==0xff5555,"legendary death sound uses the original red tier");
        var disconnectIcon=NewYearRewardIcons.entry(disconnect.kind(),disconnect.quality(),1);
        var disconnectName=disconnectIcon.get(DataComponents.CUSTOM_NAME);
        require(disconnectIcon.is(Items.PAPER)
                &&net.minecraft.resources.Identifier.parse("skywars2:new_year_disconnect").equals(disconnectIcon.get(DataComponents.ITEM_MODEL))
                &&disconnectName.getContents() instanceof TranslatableContents soundTitle
                &&soundTitle.getKey().equals("skywars2.new_year.death_disconnect.name")
                &&disconnectName.getStyle().getColor().getValue()==0xffaa00&&!disconnectName.getStyle().isItalic()
                &&NewYearRewardIcons.upgraderName(disconnect.kind()).getContents() instanceof TranslatableContents type
                &&type.getKey().equals("skywars2.upgrader.type.death_sound"),"rare gold sound, item model and typed tooltip");
        require(gui(f).getGuiElement(24)==null&&gui(f).getGuiElement(25).getItemStack().is(Items.BARRIER),"single reset on the second page");
        gui(f).click(16,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
        gui(f).click(25,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
        require(p.nameFrame==0,"reset clears the frame");
        gui(f).click(18,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
        require(gui(f).getGuiElement(17)!=null&&gui(f).getGuiElement(26)!=null,"bottom left returns to first frame page");
        gui(f).click(26,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
        gui(f).click(16,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);require(p.nameFrame==35,"actual selection of final legendary frame");
        var capture=me.skywars2.game.gui.builds.GameBuilds.class.getDeclaredMethod("capture",net.minecraft.server.level.ServerPlayer.class,String.class);
        capture.setAccessible(true);var build=(me.skywars2.game.gui.builds.GameBuilds.Build)capture.invoke(game.menus().builds(),f.owner,"frame");
        require(build.nameFrame()==35,"build capture includes selected frame");p.savedBuilds=JSON.toJson(new Object[]{build});
        game.players().saveAtomic();require(PlayerStore.load().get(f.owner.getUUID()).nameFrame==35,"frame selection survives canonical profile reload");
        var upgrade=game.menus().newDrop();f.owner.closeContainer();upgrade.open(f.owner);click(f,"page",1);
        click(f,"pick",34-me.skywars2.game.gui.NewDropCanvas.PAGE_SIZE);click(f,"target",0);
        String inventory=p.newYearDrops,savedBuild=p.savedBuilds;
        var temporary=java.nio.file.Path.of("config/luckywars/players.json.tmp");java.nio.file.Files.createDirectory(temporary);
        try{click(f,"roll",0);require(p.nameFrame==35&&p.newYearDrops.equals(inventory)&&p.savedBuilds.equals(savedBuild)&&p.newYearUpgradePending.isEmpty(),"failed frame debit restores selection/inventory/build atomically");}
        finally{java.nio.file.Files.deleteIfExists(temporary);upgrade.left(f.owner);}
        var original=Component.literal("[prefix] ").append(Component.literal(f.owner.getScoreboardName()).withStyle(ChatFormatting.BOLD)).append(" postfix");
        var decorated=NameFrames.decorate(original,f.owner.getScoreboardName(),35);
        chatLayout(f,decorated,1);
        var postfix=me.skywars2.game.gui.LbcCosmetics.suffix(30);
        var glyphStyle=postfix.getSiblings().getFirst().getStyle();
        require(postfix.getString().equals(" \uE000")&&glyphStyle.getColor().getValue()==0xFEBA01
                &&!glyphStyle.isBold()&&!glyphStyle.isItalic()&&glyphStyle.getFont().equals(
                new net.minecraft.network.chat.FontDescription.Resource(net.minecraft.resources.Identifier.parse("skywars2:suffix_30"))),
                "Igor glyph uses a dedicated animation font outside the nickname");
        chatLayout(f,Component.literal(f.owner.getScoreboardName()).append(postfix),1);
        require(decorated.getString().startsWith("[prefix] ")&&decorated.getString().endsWith(" postfix"),"original prefix/postfix remain outside frame");
        for(int id=1;id<=35;id++)for(var name:List.of("i","WWWW","TestAlpha","a_b0123456789xyz"))for(boolean bold:List.of(false,true))
        {
            var prefix=NameFrames.prefix(id,name,bold);
            if(id>=27&&id<=31){
                int base=0xe800+(id-27)*768+NameFrames.width(name,bold)+4;
                var suffix=NameFrames.suffix(id,name,bold);
                var offsetFont=new net.minecraft.network.chat.FontDescription.Resource(
                        net.minecraft.resources.Identifier.parse("skywars2:epic_spacing"));
                var offsets=java.util.stream.Stream.concat(NewDropGuiChecks.components(prefix),NewDropGuiChecks.components(suffix))
                        .filter(c->offsetFont.equals(c.getStyle().getFont())).map(Component::getString).toList();
                require(offsets.equals(List.of(String.valueOf((char)base),String.valueOf((char)(base+256)),
                        String.valueOf((char)(base+512)))),"epic tail, nickname and postfix use the same measured span");
            }else require(advance(prefix)==(id==35?23:id==32?25:id>32?17:9),"stock nickname inset accounts for wider legendary caps");
            if(id>=27){
                var preview=NameFrames.decorate(Component.literal(name).withStyle(style->style.withBold(bold)),name,id);
                var encoded=net.minecraft.network.chat.ComponentSerialization.CODEC.encodeStart(
                        com.mojang.serialization.JsonOps.INSTANCE,preview).getOrThrow();
                java.nio.file.Files.writeString(java.nio.file.Path.of("../frame-"+id+"-"+name+"-"+bold+".json"),encoded.toString());
            }
            for(int side=0;side<2;side++){
                int glyph=(side==0?0xe000:0xe200)+id-1;
                var cap=NewDropGuiChecks.components(prefix).filter(c->c.getSiblings().isEmpty()
                        &&c.getString().equals(String.valueOf((char)glyph))).findFirst().orElseThrow();
                int expected=id<=16?0xfffcc0+16*side+id-1:id>=32?0xfffce0+2*(id-32)+side:0xffffff;
                require(cap.getStyle().getColor().getValue()==expected,"independent common and legendary cap markers");
            }
            var center=NewDropGuiChecks.components(prefix).filter(c->c.getSiblings().isEmpty()
                    &&c.getString().chars().anyMatch(x->x>=0xe100&&x<0xe123)).toList();
            require(center.size()==1&&center.getFirst().getStyle().getColor().getValue()==0xfe9600+((id-1)<<8)+NameFrames.width(name,bold)+4,
                    "one middle glyph encodes the full regular or bold nickname width");
        }
        int before=f.client.packets().size();game.items().cosmetics().refreshSuffixes(List.of(f.owner));
        require(SmokeVolumeChecks.flatten(f.client.packets()).stream()
                .filter(ClientboundSetPlayerTeamPacket.class::isInstance).map(ClientboundSetPlayerTeamPacket.class::cast)
                .flatMap(packet->packet.getParameters().stream()).anyMatch(parameters->parameters.playerPrefix().getString().chars().anyMatch(c->c==0xe022)),"native overhead team packet contains owner's selected frame35");
        var frame=NewYearDrops.read(p).stream().filter(d->d.kind().equals(NewYearDrops.frameKind(35))).findFirst().orElseThrow();
        NewYearDrops.replace(p,frame.id(),null);require(p.nameFrame==0&&!p.savedBuilds.contains("\"nameFrame\":35"),"last frame copy clears current and saved selection");
        game.menus().open(f.owner,GameMenus.Page.COSMETIC_FRAMES);
        require(net.minecraft.resources.Identifier.parse("lbc:locked_case_new_year").equals(gui(f).getGuiElement(16).getItemStack().get(DataComponents.ITEM_MODEL)),"lost frame restores ice lock on same page");
        game.menus().open(f.owner,GameMenus.Page.COSMETIC_KILLS);ledalityLore(f,true);
        NewYearDrops.grant(p,NewYearDrops.Drop.fixed(NewYearDrops.LEDALITY));
        game.menus().open(f.owner,GameMenus.Page.COSMETIC_KILLS);ledalityLore(f,false);
        gui(f).click(3,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);ledalityLore(f,false);
        require(p.killEffect==4,"Ledality occupies next free kill-effect slot3");
        game.players().saveAtomic();require(PlayerStore.load().get(f.owner.getUUID()).killEffect==4,"new kill selection is not clamped away on save/reload");
        f.owner.closeContainer();var service=game.menus().newDrop();service.open(f.owner);click(f,"pick",0);
        var modes=new HashSet<Integer>();
        for(int page=0;page<6;page++){
            if(page==0)NewDropGuiChecks.export(f,"grid");
            if(page==4)NewDropGuiChecks.export(f,"sounds");
            int priorModes=modes.size();
            NewDropGuiChecks.actions(dialog(f)).filter(a->a.getPath().contains("/target/")).forEach(a->modes.add(Integer.parseInt(a.getPath().substring(a.getPath().lastIndexOf('/')+1))));
            require(modes.size()-priorModes==(page==5?8:9),"five full pages then seven legendary entries and the request choice");
            if(page<5)click(f,"offers",page+1);
            else require(NewDropGuiChecks.actions(dialog(f)).noneMatch(a->a.getPath().endsWith("/offers/6")),"no empty result page");
        }
        require(modes.equals(new HashSet<>(java.util.stream.IntStream.range(0,53).boxed().toList())),"all seasonal targets reachable");
        click(f,"target",46);
        require(NewDropGuiChecks.contents(dialog(f)).anyMatch(c->c.getString().equals("\uE02A")),
                "victory target uses the appended seasonal glyph");
        click(f,"target",47);click(f,"target",45);
        require(NewDropGuiChecks.contents(dialog(f)).anyMatch(c->c.getString().equals("\uE029")
                &&c.getStyle().getColor().getValue()==0xFEBA01),"postfix target uses the animated catalog icon");
        click(f,"target",41);click(f,"target",43);click(f,"offers",4);click(f,"target",42);
        for(int newTarget=48;newTarget<=52;newTarget++)click(f,"target",newTarget);
        click(f,"offers",3);click(f,"target",44);
        service.left(f.owner);
        for(int id=14;id<=17;id++){
            var kind=NewYearDrops.deathSound(id).kind();
            var sound=NewYearDrops.Drop.fixed(kind);NewYearDrops.grant(p,sound);
            var copy=NewYearDrops.Drop.fixed(kind);NewYearDrops.grant(p,copy);
            p.killSound=id;
            var saved=(me.skywars2.game.gui.builds.GameBuilds.Build)capture.invoke(game.menus().builds(),f.owner,"sound");
            require(saved.sound()==p.killSound,"saved seasonal sound ID");
            p.savedBuilds=JSON.toJson(new Object[]{saved});
            if(id==16){
                game.players().saveAtomic();
                var reloaded=PlayerStore.load().get(f.owner.getUUID());
                require(reloaded.killSound==16&&NewYearDrops.count(reloaded,kind)==2,"sound and copies survive profile reload");
                service.open(f.owner);click(f,"page",1);
                require(NewDropGuiChecks.contents(dialog(f)).filter(c->c.getSiblings().isEmpty()
                        &&c.getString().equals("\uE028")).count()==1,"two disconnect copies share one inventory slot");
                service.left(f.owner);
            }
            NewYearDrops.replace(p,copy.id(),null);
            require(NewYearDrops.count(p,kind)==1&&p.killSound==id
                    &&JSON.fromJson(p.savedBuilds,me.skywars2.game.gui.builds.GameBuilds.Build[].class)[0].sound()==id,
                    "spending one copy preserves active and saved sound");
            NewYearDrops.replace(p,sound.id(),null);
            require(p.killSound==0&&JSON.fromJson(p.savedBuilds,me.skywars2.game.gui.builds.GameBuilds.Build[].class)[0].sound()==0,
                    "last sound copy clears saved selection");
        }
        int seasonal=0,total=0,artifacts=0;game.config().eventNewYear=true;
        for(int i=0;i<20;i++){
            p.keys[4]=1;p.casePending="";require(game.cases().open(f.owner,4),"Santa native weighted opening");
            var pending=JSON.fromJson(p.casePending,LbcCases.Pending.class);
            for(var token:pending.strip()){
                total++;
                if(token.seasonal()==null){
                    require(token.family().equals("suffix")||token.family().equals("rewardcoin"),
                            "ordinary Santa slots contain suffixes or compensation only");
                }else{
                    require(rewards.contains(token.seasonal().kind()),"Santa strip excludes achievement perks");
                    seasonal++;
                    if(token.seasonal().kind().equals(NewYearDrops.ARTIFACT))artifacts++;
                }
            }
            p.casePending="";game.cases().onLeave(f.owner);
        }
        require(seasonal>total*.68&&seasonal<total*.9&&artifacts>total*.36&&artifacts<total*.60,"native strip uses 80 percent seasonal rewards and about 48 percent artifacts");
        game.config().eventNewYear=false;p.keys[4]=1;require(game.cases().open(f.owner,4),"off-event Pandora opens");
        require(JSON.fromJson(p.casePending,LbcCases.Pending.class).strip().stream().noneMatch(t->t.seasonal()!=null),"no new frame/effect/artifact in off-event Pandora");
        p.casePending="";game.cases().onLeave(f.owner);
    }
    private static final class Scene implements AutoCloseable{
        final GameController game;final WoolBucketChecks.Fixture f;final Object profiles;final GameController.Stage stage;
        final java.lang.reflect.Field stageField,readyField;final boolean ready,event;final long cowKills;
        LbcIceWand.IceShot witness;Snowball vanilla;int started;boolean compared,hit;
        Scene(GameController game)throws Exception{
            this.game=game;profiles=game.players().checkpointProfiles();stage=game.stage();event=game.config().eventNewYear;
            f=new WoolBucketChecks.Fixture(game,false);stageField=GameController.class.getDeclaredField("stage");stageField.setAccessible(true);
            readyField=GameController.class.getDeclaredField("lobbyReady");readyField.setAccessible(true);ready=readyField.getBoolean(game);
            cowKills=f.owner.getStats().getValue(net.minecraft.stats.Stats.ENTITY_KILLED.get(EntityTypes.COW));
        }
        void begin()throws Exception{
            f.prepareParticipants();stageField.set(game,GameController.Stage.LOBBY);readyField.setBoolean(game,true);
            game.config().eventNewYear=true;catalogAndMenus(f);stageField.set(game,GameController.Stage.PLAYING);
            var at=BlockPos.containing(f.home.add(0,12,0));
            for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++)for(int y=-1;y<=4;y++)f.set(at.offset(x,y,z),(y==-1?Blocks.STONE:Blocks.AIR).defaultBlockState());
            f.move(f.owner,Vec3.atBottomCenterOf(at.offset(0,0,-3)));f.move(f.other,Vec3.atBottomCenterOf(at.offset(3,0,3)));
            var cow=new Cow(EntityTypes.COW,f.level);cow.setNoAi(true);cow.setPos(Vec3.atBottomCenterOf(at));cow.setHealth(1);f.own(cow);
            require(f.level.addFreshEntity(cow),"native victim admitted");
            var old=new HashSet<UUID>();for(var entity:f.level.getAllEntities())old.add(entity.getUUID());
            int from=f.client.packets().size(),otherFrom=f.audience.packets().size();
            require(cow.hurtServer(f.level,cow.damageSources().playerAttack(f.owner),20)&&cow.isDeadOrDying(),"actual native credited mob kill");
            for(var entity:f.level.getAllEntities())if(!old.contains(entity.getUUID()))f.own(entity);
            require(game.items().iceWand().shotSnapshot().stream().noneMatch(s->s.visualOnly),"no Ledality shards on mob death");
            ledalityPackets(f.client,from,false,f);ledalityPackets(f.audience,otherFrom,false,f);
            // Exercise the player kill callback without replacing the participant used by the physics checks.
            f.move(f.other,Vec3.atBottomCenterOf(at));var bounds=f.other.getBoundingBox();
            from=f.client.packets().size();otherFrom=f.audience.packets().size();
            game.items().cosmetics().killed(f.owner,f.other,List.of());
            ledalityPackets(f.client,from,true,f);ledalityPackets(f.audience,otherFrom,true,f);
            f.move(f.other,Vec3.atBottomCenterOf(at.offset(3,0,3)));
            var shots=game.items().iceWand().shotSnapshot().stream().filter(s->s.visualOnly).toList();
            require(shots.size()==15,"exactly 15 cosmetic crystals from the player kill callback");
            for(var shot:shots){
                var v=shot.getDeltaMovement();require(bounds.contains(shot.position())&&Math.abs(v.x)<=1&&Math.abs(v.y)<=1&&Math.abs(v.z)<=1,"spawn jitter inside victim hitbox and independentXYZ[-1,1]");
                require(!f.level.getBlockCollisions(shot,shot.getBoundingBox()).iterator().hasNext(),"no shard starts intersecting a block");
            }
            // Same initial motion as an ordinary native Snowball; subsequent steps are world ticks.
            witness=shots.getFirst();witness.setPos(witness.position().add(0,2,0));witness.setDeltaMovement(new Vec3(.1,-.2,.1));
            vanilla=new Snowball(EntityTypes.SNOWBALL,f.level);vanilla.setPos(witness.position().add(1,0,0));vanilla.setDeltaMovement(witness.getDeltaMovement());f.own(vanilla);
            require(f.level.addFreshEntity(vanilla),"native physics control admitted");started=game.server().getTickCount();
        }
        boolean step(){
            f.client.acknowledge();f.audience.acknowledge();int elapsed=game.server().getTickCount()-started;
            if(!compared&&elapsed>=1&&!witness.isRemoved()&&!vanilla.isRemoved()
                    &&witness.getDeltaMovement().distanceTo(new Vec3(.1,-.2,.1))>1e-8){
                require(witness.getDeltaMovement().distanceTo(vanilla.getDeltaMovement())<1e-8,"identical nativeSnowball drag/gravity physics");compared=true;
            }
            if(witness.isRemoved())hit=true;
            require(f.other.getHealth()==1000,"visual shards never damage nearby participant");
            var remaining=game.items().iceWand().shotSnapshot().stream().filter(s->s.visualOnly).toList();
            require(elapsed<180,"bounded actual entity ticks: compared="+compared+" hit="+hit+" remaining="+remaining.stream().map(s->"age="+WoolBucketChecks.read(s,"activeTicks")+" pos="+s.position()).toList());
            if(!remaining.isEmpty())return false;
            require(compared&&hit,"actual nativeSnowball physics witness and floor impact: compared="+compared+" hit="+hit);
            require(game.items().iceWand().snapshot().isEmpty(),"no stationary gameplay ice crystals installed");
            return true;
        }
        @SuppressWarnings("unchecked") public void close()throws Exception{
            game.items().iceWand().stopCosmetics();game.menus().newDrop().left(f.owner);game.cases().onLeave(f.owner);f.owner.closeContainer();
            stageField.set(game,stage);readyField.setBoolean(game,ready);f.close();
            f.owner.getStats().setValue(f.owner,net.minecraft.stats.Stats.ENTITY_KILLED.get(EntityTypes.COW),(int)cowKills);
            game.config().eventNewYear=event;game.players().restoreProfiles((java.util.Map<UUID,me.skywars2.game.match.checkpoints.MatchValueSnapshot>)profiles);game.players().saveAtomic();
        }
    }
    public static void run(GameController game){
        require(running==null,"exclusive frame fixture");Scene scene=null;
        try{scene=new Scene(game);scene.begin();running=scene;}catch(Throwable failure){if(scene!=null)try{scene.close();}catch(Throwable cleanup){failure.addSuppressed(cleanup);}throw new IllegalStateException("Seasonal frame fixture",failure);}
    }
    public static void tick(GameController game){
        if(running==null)return;var scene=running;
        try{if(!scene.step())return;running=null;scene.close();SkyWars2.LOGGER.info("[check] PASS new-year-frames (35rarity/count/lock/menu/build/reload; native nickname-width three-part packet overlays;53 same-screen result modes including the six new Santa rewards;80percentseasonal gate and quadrupled artifact probability; Ledality lore/mob death ignored/player callback with two listeners/15unblockedXYZ shards/nativeSnowball physics/no damage/no terrain/bounded cleanup)");}
        catch(Throwable failure){running=null;try{scene.close();}catch(Throwable cleanup){failure.addSuppressed(cleanup);}SkyWars2.LOGGER.error("[check] FAIL new-year-frames",failure);}
    }
}
