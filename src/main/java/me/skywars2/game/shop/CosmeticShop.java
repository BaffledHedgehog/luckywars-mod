package me.skywars2.game.shop;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import me.skywars2.SkyWars2;
import me.skywars2.game.GameController;
import me.skywars2.game.entities.bots.LbcCarpetBots;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class CosmeticShop {
    private static volatile CosmeticShop active;
    private static final Path ROOT = Path.of("config", "luckywars");
    private final MinecraftServer server;
    final ShopConfig config;
    private final ScheduledThreadPoolExecutor io = new ScheduledThreadPoolExecutor(1, task -> {
        var worker = new Thread(task, "skywars-shop");
        worker.setDaemon(true);
        worker.setPriority(Thread.MIN_PRIORITY);
        return worker;
    });
    private final Set<UUID> busy = ConcurrentHashMap.newKeySet();
    private final Map<UUID,Set<String>> paid = new ConcurrentHashMap<>();
    private ShopLedger ledger;
    private ShopPayments payments;
    private volatile boolean accepting;
    private long nextWarning;

    private CosmeticShop(MinecraftServer server, ShopConfig config) {
        this.server = server;
        this.config = config;
        io.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
    }

    public static void start(MinecraftServer server) {
        Path file = ROOT.resolve("cosmetic-shop.json");
        try {
            var config = Files.isRegularFile(file) ? ShopConfig.load(file) : null;
            if (config != null && !config.enabled()) config = null;
            // Keep previously bought cosmetics when sales are switched off.
            if (config == null && !Files.exists(ROOT.resolve("shop/live/shop-v1.journal"))) return;
            var shop = new CosmeticShop(server, config);
            active = shop;
            shop.io.execute(shop::initialize);
        } catch (Exception failure) {
            SkyWars2.LOGGER.error("[shop] Invalid cosmetic-shop.json, sales disabled");
        }
    }

    private void initialize() {
        try {
            var mode = config == null ? ShopConfig.Mode.OFF : config.mode();
            Path folder = ROOT.resolve("shop").resolve(switch(mode) {
                case LIVE, OFF -> "live";
                case SANDBOX -> "sandbox";
                case PREVIEW -> "preview";
            });
            ledger = new ShopLedger(folder);
            paid.putAll(ledger.holdings());
            if (mode == ShopConfig.Mode.OFF) return;
            PaymentGateway bank;
            if (mode == ShopConfig.Mode.PREVIEW) bank = new Preview();
            else {
                if (mode == ShopConfig.Mode.LIVE && !server.usesAuthentication()
                        && !"true".equals(System.getenv("LW_TRUST_AUTHENTICATED_PROXY")))
                    throw new IllegalStateException("Unauthenticated server");
                if (config.returnUrl() == null || config.returnUrl().contains(".invalid"))
                    throw new IllegalStateException("Configure merchant URL");
                String prefix = mode == ShopConfig.Mode.LIVE ? "LW_YOOKASSA_" : "LW_YOOKASSA_TEST_";
                bank = new YooKassa(System.getenv(prefix + "SHOP_ID"), System.getenv(prefix + "SECRET"),
                        mode == ShopConfig.Mode.SANDBOX, config.returnUrl());
            }
            payments = new ShopPayments(folder, ledger, bank, System::currentTimeMillis);
            if (active != this) return;
            io.scheduleWithFixedDelay(this::poll, 1, 1, TimeUnit.SECONDS);
            accepting = true;
            SkyWars2.LOGGER.info("[shop] Ready in {} mode with {} cosmetics",mode,config.prices().size());
        } catch (Exception e) {
            SkyWars2.LOGGER.error("[shop] Sales disabled. Check credentials, endpoint settings, authentication and journal ({})",
                    e.getClass().getSimpleName());
        }
    }

    public static void stop() {
        var shop = active;
        active = null;
        if (shop == null) return;
        shop.accepting = false;
        shop.io.execute(() -> {
            try { if (shop.ledger != null) shop.ledger.close(); }
            catch (Exception failure) { SkyWars2.LOGGER.error("[shop] Could not close journal"); }
        });
        shop.io.shutdown();
    }

    public static boolean owns(UUID owner, String kind) {
        var shop = active;
        return shop != null && owner != null && shop.paid.getOrDefault(owner,Set.of()).contains(kind);
    }

    public static boolean visible() {
        var shop = active;
        return shop != null && shop.accepting;
    }

    public static void open(ServerPlayer player) {
        var shop = active;
        if (shop != null && shop.allowed(player)) new ShopMenu(shop, player).open();
    }

    boolean allowed(ServerPlayer player) {
        if (active != this || !accepting || LbcCarpetBots.simulated(player)) return false;
        GameController game = SkyWars2.game(player);
        return game != null && game.member(player.getUUID()) == player && game.canUseMenus(player)
                && !game.items().actionsBlocked(player);
    }

    record View(ShopLedger.Account account, ShopLedger.Pending pending) {}
    private View snapshot(UUID id) { return new View(ledger.account(id), payments.pending(id)); }
    void view(ServerPlayer player, Consumer<View> then) {
        UUID id = player.getUUID();
        submit(player, () -> snapshot(id), then);
    }
    void invoice(ServerPlayer player, ShopConfig.Pack pack, PaymentRoute route, String resume,
                 Consumer<ShopPayments.Code> then) {
        UUID id = player.getUUID();
        submit(player, () -> {
            if (resume == null && (!config.packs().contains(pack) || !config.methods().contains(route)))
                throw new IllegalArgumentException("Unlisted pack");
            return payments.request(id, pack, route, resume);
        }, then);
    }
    void buy(ServerPlayer player, String kind, Consumer<Boolean> then) {
        UUID id = player.getUUID();
        Integer cost = config.prices().get(kind);
        if (cost == null || !ShopConfig.cosmetic(kind)) return;
        submit(player, () -> {
            if (!ledger.buy(id,kind,cost)) return false;
            paid.put(id,ledger.account(id).owned());
            return true;
        },then);
    }

    private <T> void submit(ServerPlayer player, java.util.concurrent.Callable<T> job, Consumer<T> result) {
        if (!allowed(player)) return;
        UUID id = player.getUUID();
        if (busy.size() >= 12 || !busy.add(id)) {
            player.sendSystemMessage(Component.translatable("skywars2.shop.busy"));
            return;
        }
        try {
            io.execute(() -> {
                try {
                    T value = job.call();
                    server.execute(() -> {
                        if (allowed(player)) result.accept(value);
                    });
                } catch (Exception error) {
                    warning(error);
                    server.execute(() -> {
                        if (allowed(player)) player.sendSystemMessage(Component.translatable("skywars2.shop.failed"));
                    });
                } finally {
                    busy.remove(id);
                }
            });
        } catch (RejectedExecutionException stopped) { busy.remove(id); }
    }

    private void warning(Exception error) {
        if (System.currentTimeMillis() > nextWarning) {
            SkyWars2.LOGGER.warn("[shop] Transaction pending or unavailable ({})",error.getClass().getSimpleName());
            nextWarning = System.currentTimeMillis()+30_000;
        }
    }

    private void poll() {
        try {
            var order = payments.poll();
            if (order != null) server.execute(() -> {
                if (active != this) return;
                var player = server.getPlayerList().getPlayer(order.owner());
                if (player != null) player.sendSystemMessage(Component.translatable("skywars2.shop.credited",order.credits()));
            });
        } catch (Exception error) { warning(error); }
    }

    // Contains no payment link. The preview ledger lives in a separate directory.
    private static final class Preview implements PaymentGateway {
        public Invoice create(String id,int amount,PaymentRoute route) {
            return new Invoice(Long.toString(System.currentTimeMillis()) + "-" + id,
                    "LUCKYWARS-DEMO-NOT-A-PAYMENT-" + id);
        }
        public State status(String ref,String id,int amount,PaymentRoute route) {
            return System.currentTimeMillis() - Long.parseLong(id.split("-",2)[0]) >= 12_000L
                    ? State.CONFIRMED : State.PENDING;
        }
    }
}
