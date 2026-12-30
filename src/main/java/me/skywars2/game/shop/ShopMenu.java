package me.skywars2.game.shop;

import eu.pb4.sgui.api.SguiUtils;
import eu.pb4.sgui.api.elements.GuiElementBuilder;
import eu.pb4.sgui.api.gui.SimpleGui;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import me.skywars2.SkyWars2;
import me.skywars2.game.gui.GameMenus;
import me.skywars2.game.gui.NewYearRewardIcons;
import me.skywars2.game.players.NewYearDrops;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.CommonButtonData;
import net.minecraft.server.dialog.CommonDialogData;
import net.minecraft.server.dialog.DialogAction;
import net.minecraft.server.dialog.NoticeDialog;
import net.minecraft.server.dialog.ConfirmationDialog;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.network.chat.ClickEvent;
import java.net.URI;
import net.minecraft.server.dialog.body.DialogBody;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** All actions are server-held callbacks on the current SGUI, never client-supplied prices or IDs. */
final class ShopMenu {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
            .withZone(ZoneId.of("Europe/Moscow"));
    private final CosmeticShop shop;
    private final ServerPlayer player;
    private SimpleGui current;

    ShopMenu(CosmeticShop shop, ServerPlayer player) {
        this.shop = shop;
        this.player = player;
    }

    private Component title() {
        return switch (shop.config.mode()) {
            case PREVIEW -> Component.translatable("skywars2.shop.preview");
            case SANDBOX -> Component.translatable("skywars2.shop.sandbox");
            default -> Component.translatable("skywars2.shop.title");
        };
    }

    private boolean here() {
        return shop.allowed(player) && SguiUtils.getCurrentGui(player) == current;
    }

    void open() {
        current = new SimpleGui(MenuType.GENERIC_9x6,player,false);
        current.setTitle(title());
        current.setLockPlayerInventory(true);
        current.open();
        refresh();
    }
    private void refresh() {
        shop.view(player, view -> { if (here()) catalogue(view); });
    }
    private void reset(Component title) {
        for(int i=0;i<54;i++) current.clearSlot(i);
        current.setTitle(title);
    }
    private void button(int slot, ItemStack icon, Component label, List<Component> lore, Runnable callback) {
        var builder = new GuiElementBuilder(icon).setName(label.copy().withStyle(s->s.withItalic(false)))
                .setLoreRaw(lore.stream().<Component>map(c->c.copy().withStyle(s->s.withItalic(false))).toList());
        if (callback != null) builder.setCallback(() -> { if (here()) callback.run(); });
        current.setSlot(slot, builder.build());
    }
    private void back(Runnable action) {
        button(45, new ItemStack(Items.ARROW), Component.translatable("skywars2.shop.back"), List.of(), action);
    }
    private static ItemStack icon(String kind) {
        return NewYearRewardIcons.entry(kind,NewYearDrops.entry(kind).quality(),1);
    }
    private static Component price(int cost) {
        return Component.translatable("skywars2.shop.price",cost).withStyle(ChatFormatting.GOLD);
    }

    private void catalogue(CosmeticShop.View view) {
        var account = view.account();
        reset(title().copy().append(" • ").append(Long.toString(account.balance())));
        int slot=0;
        for(var product:shop.config.prices().entrySet()) {
            String kind=product.getKey();
            int cost=product.getValue();
            boolean paid=account.owned().contains(kind);
            var lore = new ArrayList<Component>();
            if(paid) lore.add(Component.translatable("skywars2.shop.owned").withStyle(ChatFormatting.GREEN));
            else {
                lore.add(price(cost));
                lore.add(Component.translatable("skywars2.shop.permanent").withStyle(ChatFormatting.GRAY));
            }
            button(slot++,icon(kind),NewYearRewardIcons.name(kind),lore,paid?null:()->confirm(kind,cost,account.balance()));
        }
        back(()->SkyWars2.game(player).menus().open(player,GameMenus.Page.COSMETICS));
        button(46,new ItemStack(Items.BOOK),Component.translatable("skywars2.shop.history"),List.of(),()->history(account,0));
        button(53,new ItemStack(Items.SUNFLOWER),Component.translatable("skywars2.shop.balance",account.balance()),
                List.of(Component.translatable("skywars2.shop.refresh")),this::refresh);
        int packSlot=48;
        if(view.pending()!=null) {
            var order=view.pending();
            topup(49,new ShopConfig.Pack(order.kopecks()/100,order.credits()),order);
        } else for(var pack:shop.config.packs()) topup(packSlot++,pack,null);
    }

    private void confirm(String kind,int cost,long balance) {
        reset(title());
        button(13,icon(kind),NewYearRewardIcons.name(kind),List.of(price(cost),
                Component.translatable("skywars2.shop.balance",balance),
                Component.translatable("skywars2.shop.permanent")),null);
        button(30,new ItemStack(Items.EMERALD),Component.translatable("skywars2.shop.buy",cost),
                List.of(),()->{
                    if(balance<cost) {
                        player.sendSystemMessage(Component.translatable("skywars2.shop.insufficient"));
                        refresh();
                        return;
                    }
                    shop.buy(player,kind,success->{
                        player.sendSystemMessage(success?Component.translatable("skywars2.shop.bought",NewYearRewardIcons.name(kind))
                                :Component.translatable("skywars2.shop.failed"));
                        if(here())refresh();
                    });
                });
        button(32,new ItemStack(Items.BARRIER),Component.translatable("skywars2.shop.cancel"),List.of(),this::refresh);
        back(this::refresh);
    }

    private void topup(int slot, ShopConfig.Pack pack, ShopLedger.Pending pending) {
        var label = Component.translatable("skywars2.shop.pack",pack.credits(),pack.rubles());
        var note = pending != null ? Component.translatable("skywars2.shop.resume")
                : Component.translatable("skywars2.shop.choose");
        button(slot, new ItemStack(Items.MAP), label, List.of(note), () -> {
            if (pending == null) methods(pack,label);
            else checkout(pack,label,pending.route(),pending.orderId());
        });
    }

    private static Component method(PaymentRoute route) {
        return switch (route) {
            case SBP -> Component.translatable("skywars2.shop.sbp");
            case SBER -> Component.translatable("skywars2.shop.sber");
            case T_BANK -> Component.translatable("skywars2.shop.t_bank");
            case ALFA -> Component.translatable("skywars2.shop.alfa");
            case TEST_CARD -> Component.translatable("skywars2.shop.card");
            case WEBSITE -> Component.translatable("skywars2.shop.website");
        };
    }

    private void methods(ShopConfig.Pack pack, Component label) {
        reset(title());
        button(13, new ItemStack(Items.EMERALD), label, List.of(Component.translatable("skywars2.shop.choose")), null);
        int slot = 22 - (shop.config.methods().size() - 1);
        for (var route : shop.config.methods()) {
            var item = switch (route) {
                case SBP -> Items.MAP;
                case SBER -> Items.EMERALD;
                case T_BANK -> Items.GOLD_INGOT;
                case ALFA -> Items.REDSTONE;
                case TEST_CARD -> Items.PAPER;
                case WEBSITE -> Items.COMPASS;
            };
            var note = route == PaymentRoute.WEBSITE ? Component.translatable("skywars2.shop.other_methods")
                    : Component.translatable("skywars2.shop.camera");
            button(route == PaymentRoute.WEBSITE ? 40 : slot, new ItemStack(item), method(route),
                    List.of(label,note), () -> checkout(pack,label,route,null));
            slot += 2;
        }
        back(this::refresh);
    }

    private void checkout(ShopConfig.Pack pack, Component label, PaymentRoute route, String resume) {
        shop.invoice(player,pack,route,resume,code -> {
            if (!here()) return;
            boolean demo = shop.config.mode() == ShopConfig.Mode.PREVIEW;
            var body = new ArrayList<DialogBody>();
            body.add(new PlainMessage(label.copy().append(" • ").append(method(route)),300));
            body.addAll(PaymentQr.render(code.payload()));
            body.add(new PlainMessage(demo ? Component.translatable("skywars2.shop.simulation")
                    : Component.translatable("skywars2.shop.automatic"),290));
            var dialog = new CommonDialogData(title(),Optional.empty(),true,false,DialogAction.CLOSE,body,List.of());
            var close = new ActionButton(new CommonButtonData(Component.translatable("gui.done"),
                    Optional.empty(),100),Optional.empty());
            current.close();
            if (demo) {
                player.openDialog(Holder.direct(new NoticeDialog(dialog,close)));
                return;
            }
            // Opening the same invoice in a browser never creates a second payable order.
            var site = new ActionButton(new CommonButtonData(Component.translatable("skywars2.shop.website"),
                    Optional.empty(),150),Optional.of(new StaticAction(new ClickEvent.OpenUrl(URI.create(code.payload())))));
            player.openDialog(Holder.direct(new ConfirmationDialog(dialog,site,close)));
        });
    }

    private void history(ShopLedger.Account account,int page) {
        reset(Component.translatable("skywars2.shop.history"));
        var entries=account.history();
        for(int index=45*page;index<Math.min(entries.size(),45*(page+1));index++) {
            var row=entries.get(index);
            var time=Component.translatable("skywars2.shop.time",DATE.format(Instant.ofEpochMilli(row.timeMillis())));
            boolean topup=row.kind().isEmpty();
            button(index%45,topup?new ItemStack(Items.EMERALD):icon(row.kind()),
                    topup?Component.translatable("skywars2.shop.pack",row.delta(),row.kopecks()/100)
                            :NewYearRewardIcons.name(row.kind()),
                    List.of(Component.translatable("skywars2.shop.change",row.delta()),time,Component.literal(row.reference())),null);
        }
        back(this::refresh);
        if(page>0)button(48,new ItemStack(Items.ARROW),Component.translatable("skywars2.shop.prev"),
                List.of(),()->history(account,page-1));
        if(entries.size()>45*(page+1))button(50,new ItemStack(Items.ARROW),Component.translatable("skywars2.shop.next"),
                List.of(),()->history(account,page+1));
    }
}
