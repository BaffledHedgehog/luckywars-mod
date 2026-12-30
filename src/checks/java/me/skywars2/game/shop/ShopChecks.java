package me.skywars2.game.shop;

import eu.pb4.sgui.api.ClickType;
import eu.pb4.sgui.api.SguiUtils;
import eu.pb4.sgui.api.gui.SimpleGui;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import me.skywars2.game.GameController;
import me.skywars2.game.players.NewYearDrops;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ContainerInput;

public final class ShopChecks {
    private static void click(ServerPlayer p,int slot) {
        var gui = (SimpleGui) SguiUtils.getCurrentGui(p);
        if (gui == null || gui.getGuiElement(slot)==null) throw new AssertionError("Missing shop action " + slot);
        gui.click(slot,ClickType.MOUSE_LEFT,ContainerInput.PICKUP);
    }
    private static void require(boolean value) {
        if (!value) throw new AssertionError("Cosmetic payment invariant");
    }

    public static void run(GameController game,String phase) {
        try {
            require(Boolean.getBoolean("skywars2.testDisposableWorld"));
            var config=ShopConfig.load(Path.of("config/luckywars/cosmetic-shop.json"));
            if (phase.equals("shop-hidden")) {
                require(!config.enabled() && !CosmeticShop.visible());
                var player=game.roster().getFirst();
                game.menus().open(player);
                click(player,7);
                var menu=(SimpleGui) SguiUtils.getCurrentGui(player);
                require(menu != null && menu.getGuiElement(24)==null);
                CosmeticShop.open(player);
                require(SguiUtils.getCurrentGui(player)==menu);
                player.closeContainer();
                return;
            }
            require(config.enabled() && config.mode()==ShopConfig.Mode.PREVIEW && CosmeticShop.visible());
            // Keep TestAlpha untouched for the separate locked-rewards scenario.
            var p=game.roster().stream().filter(user->user.getScoreboardName().equals("TestBeta")).findFirst().orElseThrow();
            switch (phase) {
                case "shop-open" -> {
                    YooKassaChecks.run();
                    PaymentQrChecks.run();
                    ShopLedgerChecks.run();
                    require(!ShopConfig.cosmetic(NewYearDrops.ARTIFACT) && !ShopConfig.cosmetic(NewYearDrops.REQUEST)
                            && !ShopConfig.cosmetic("coins") && !ShopConfig.cosmetic("key"));
                    paymentReplay();
                    game.menus().open(p);
                    click(p,7);
                    click(p,24);
                }
                case "shop-qr" -> {
                    click(p,48);
                    var gui = (SimpleGui) SguiUtils.getCurrentGui(p);
                    for (int slot : new int[]{18,20,22,24,40}) require(gui.getGuiElement(slot)!=null);
                    click(p,20);
                }
                case "shop-return" -> {
                    require(SguiUtils.getCurrentGui(p)==null);
                    CosmeticShop.open(p);
                }
                case "shop-buy" -> {click(p,0);click(p,30);}
                case "shop-check" -> {
                    var profile=game.players().get(p.getUUID());
                    require(profile.purchased(NewYearDrops.FISH));
                    require(!game.players().get(game.roster().stream().filter(user -> user != p).findFirst().orElseThrow().getUUID()).purchased(NewYearDrops.FISH));
                    require(NewYearDrops.read(profile).isEmpty() && NewYearDrops.count(profile,NewYearDrops.FISH)==1);
                    var prize=NewYearDrops.Drop.fixed(NewYearDrops.FISH);
                    NewYearDrops.receive(profile,prize);
                    profile.suffix=NewYearDrops.FISH_ID;
                    NewYearDrops.spendMany(profile,List.of(prize));
                    require(profile.suffix==NewYearDrops.FISH_ID && NewYearDrops.read(profile).isEmpty());
                    click(p,46);
                    require(((SimpleGui)SguiUtils.getCurrentGui(p)).getGuiElement(1)!=null);
                    p.closeContainer();
                }
                default -> throw new AssertionError("Unknown shop scenario");
            }
        } catch (Exception e) { throw new AssertionError("Store check " + phase,e); }
    }

    private static void paymentReplay() throws Exception {
        Path dir=Files.createTempDirectory("lw-invoice-test-");
        UUID owner=UUID.randomUUID();
        var pack=new ShopConfig.Pack(50,50);
        var bank=new PaymentGateway() {
            int created;
            public Invoice create(String id,int kopecks,PaymentRoute route){
                require(++created==1 && kopecks==5000);
                return new Invoice("demo","NOT-A-REAL-PAYMENT");
            }
            public State status(String ref,String id,int kopecks,PaymentRoute route){return State.CONFIRMED;}
        };
        try {
            try(var first=new ShopLedger(dir)){
                var pay=new ShopPayments(dir,first,bank,System::currentTimeMillis);
                pay.request(owner,pack,PaymentRoute.WEBSITE,null);
                require(first.account(owner).balance()==0);
            }
            try(var second=new ShopLedger(dir)){
                var pay=new ShopPayments(dir,second,bank,System::currentTimeMillis);
                String ref = pay.pending(owner).orderId();
                require(pay.request(owner,pack,PaymentRoute.WEBSITE,ref).payload().equals("NOT-A-REAL-PAYMENT"));
                require(pay.poll()!=null && pay.poll()==null && second.account(owner).balance()==50);
                try {
                    pay.request(owner,pack,PaymentRoute.WEBSITE,ref);
                    throw new AssertionError("Reopened a settled invoice");
                } catch (IllegalStateException expected) { require(pay.pending(owner)==null); }
            }
        } finally {
            Files.deleteIfExists(dir.resolve("shop-v1.journal"));
            Files.deleteIfExists(dir);
        }
    }
}
