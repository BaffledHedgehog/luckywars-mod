package me.skywars2.game.shop;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.UUID;
import java.util.Map;
import java.util.HashMap;
import java.util.function.LongSupplier;
import me.skywars2.game.shop.ShopLedger.Pending;

/** Single-writer payment state. The bank is the only authority for a real top-up. */
final class ShopPayments {
    record Code(Pending order, String payload) {}
    private final ShopLedger ledger;
    private final Path directory;
    private final PaymentGateway bank;
    private final LongSupplier now;
    private final Map<UUID,Pending> waiting = new HashMap<>();
    private final ArrayDeque<Pending> queue = new ArrayDeque<>();
    private final Map<String,Long> nextCheck = new HashMap<>();

    ShopPayments(Path directory, ShopLedger ledger, PaymentGateway bank, LongSupplier now) {
        this.directory = directory;
        this.ledger = ledger;
        this.bank = bank;
        this.now = now;
        for (var order : ledger.pending()) track(order);
    }

    private void track(Pending order) {
        queue.addLast(order);
        waiting.put(order.owner(), order);
    }

    Pending pending(UUID owner) { return waiting.get(owner); }

    Code request(UUID owner, ShopConfig.Pack pack, PaymentRoute route, String resume) throws Exception {
        var existing = pending(owner);
        if (existing != null) {
            if (!existing.orderId().equals(resume) || existing.route() != route || existing.kopecks() != pack.rubles() * 100 || existing.credits() != pack.credits())
                throw new IllegalStateException("Another top-up is pending");
            String text = Files.readString(qr(existing));
            return new Code(existing, text);
        }
        // A stale "resume" click must never start another payment after the first settled.
        if (resume != null) throw new IllegalStateException("Order already closed");
        if (queue.size() >= 40) throw new IllegalStateException("Payment queue full");
        String ref = UUID.randomUUID().toString().replace("-", "");
        int amount = Math.multiplyExact(pack.rubles(), 100);
        long created = now.getAsLong();
        var invoice = bank.create(ref, amount, route);
        var order = new Pending(ref, owner, invoice.paymentId(), amount, pack.credits(), created, route);
        // Never expose a payable code until both the payload and the order are durable.
        PaymentQr.matrix(invoice.payload());
        Files.writeString(qr(order), invoice.payload(), StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE, StandardOpenOption.SYNC);
        ledger.add(order);
        track(order);
        return new Code(order, invoice.payload());
    }

    private Path qr(Pending order) {
        if (!order.orderId().matches("[a-f0-9]{32}")) throw new IllegalArgumentException("Invalid reference");
        return directory.resolve("pending-" + order.orderId() + ".txt");
    }

    // One bank call per pass. Rotate slow or unavailable orders behind other players.
    Pending poll() throws Exception {
        long time = now.getAsLong();
        for (int i = queue.size(); i > 0; i--) {
            Pending order = queue.removeFirst();
            String ref = order.orderId();
            if (nextCheck.getOrDefault(ref, 0L) > time) {
                queue.addLast(order);
                continue;
            }
            boolean finished = false;
            try {
                var state = bank.status(ref, order.paymentId(), order.kopecks(), order.route());
                if (state == PaymentGateway.State.PENDING) return null;
                if (state == PaymentGateway.State.CONFIRMED) {
                    if (!ledger.confirm(ref)) throw new IOException("Missing payment record");
                } else if (state == PaymentGateway.State.CANCELLED) ledger.cancel(ref);
                else throw new IOException("Invalid payment state");
                finished = true;
                nextCheck.remove(ref);
                waiting.remove(order.owner());
                try { Files.deleteIfExists(qr(order)); } catch (IOException ignored) { /* Already settled. */ }
                return state == PaymentGateway.State.CONFIRMED ? order : null;
            } finally {
                if (!finished) {
                    nextCheck.put(ref, time + (time - order.createdMillis() < 3_600_000L ? 4000L : 60_000L));
                    queue.addLast(order);
                }
            }
        }
        return null;
    }
}
