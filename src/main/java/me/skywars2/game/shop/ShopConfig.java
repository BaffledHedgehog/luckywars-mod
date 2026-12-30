package me.skywars2.game.shop;

import com.google.gson.Gson;
import me.skywars2.game.players.NewYearDrops;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Collections;

/** Static, server-priced catalogue. New kinds require explicit review before sale. */
public record ShopConfig(boolean enabled, Mode mode, String returnUrl, List<PaymentRoute> methods, List<Pack> packs, Map<String,Integer> prices) {
    public enum Mode { OFF, PREVIEW, SANDBOX, LIVE }
    public record Pack(int rubles, int credits) {
        public Pack {
            if (rubles < 10 || rubles > 100_000 || credits <= 0 || credits > 1_000_000)
                throw new IllegalArgumentException("Invalid shop pack");
        }
    }

    public ShopConfig {
        if (mode == null || packs == null || packs.isEmpty() || packs.size() > 5
                || prices == null || prices.isEmpty() || prices.size() > 45)
            throw new IllegalArgumentException("Invalid cosmetic shop config");
        // The general checkout is always available. Only offer bank shortcuts enabled by the merchant.
        var routes = new java.util.LinkedHashSet<PaymentRoute>();
        if (mode == Mode.SANDBOX) routes.add(PaymentRoute.TEST_CARD);
        else if (methods != null) {
            for (var route : methods) {
                if (route == null || route == PaymentRoute.TEST_CARD) throw new IllegalArgumentException("Invalid route");
                routes.add(route);
            }
        }
        routes.add(PaymentRoute.WEBSITE);
        methods = List.copyOf(routes);
        packs = List.copyOf(packs);
        prices = Collections.unmodifiableMap(new LinkedHashMap<>(prices));
        prices.forEach((kind,cost) -> {
            if (!cosmetic(kind) || cost == null || cost <= 0 || cost > 1_000_000)
                throw new IllegalArgumentException("Invalid cosmetic shop product");
        });
    }

    static boolean cosmetic(String kind) {
        return NewYearDrops.frameId(kind) > 0 || NewYearDrops.isSuffix(kind)
                || switch (kind) {
                    case NewYearDrops.GIFT_CAGE, NewYearDrops.LEDALITY, NewYearDrops.DEATH_ANVIL,
                         NewYearDrops.DEATH_DISCONNECT, NewYearDrops.SPIRAL, NewYearDrops.GOLEM,
                         NewYearDrops.DEATH_BAFLED, NewYearDrops.GINGERBREAD -> true;
                    default -> false;
                };
    }

    static ShopConfig load(Path file) throws IOException {
        return new Gson().fromJson(Files.readString(file), ShopConfig.class);
    }
}
