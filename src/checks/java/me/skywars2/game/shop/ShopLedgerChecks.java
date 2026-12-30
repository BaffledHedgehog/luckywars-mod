package me.skywars2.game.shop;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Exercises the production journal only in an isolated temporary directory. */
public final class ShopLedgerChecks {
    private ShopLedgerChecks() {}

    @FunctionalInterface
    private interface Attempt { void run() throws IOException; }

    private static void rejected(Attempt attempt) throws IOException {
        try {
            attempt.run();
        } catch (IOException expected) {
            return;
        }
        throw new AssertionError("Invalid ledger operation accepted");
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }

    public static void run() throws Exception {
        Path directory = Files.createTempDirectory("skywars2-shop-test-");
        Path journal = directory.resolve("shop-v1.journal");
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        var first = new ShopLedger.Pending("order-1", a, "payment-1", 10_000, 95, 10, PaymentRoute.SBP);
        var second = new ShopLedger.Pending("order-2", b, "payment-2", 15_000, 150, 15, PaymentRoute.SBP);
        try {
            try (var ledger = new ShopLedger(directory)) {
                rejected(() -> new ShopLedger(directory).close());
                require(!ledger.confirm("unknown") && !ledger.buy(a, "suffix_31", 1), "Empty shop");
                rejected(() -> ledger.add(new ShopLedger.Pending("x", a, "y", -1, 100, 1, PaymentRoute.SBP)));
                rejected(() -> ledger.add(new ShopLedger.Pending("x", a, "y", 1, 0, 1, PaymentRoute.SBP)));
                ledger.add(first);
                rejected(() -> ledger.add(first));
                rejected(() -> ledger.add(new ShopLedger.Pending("other", a, "other", 100, 1, 2, PaymentRoute.SBP)));
                ledger.add(second);
                require(ledger.pending().equals(List.of(first, second)), "One outstanding invoice per owner");
                require(ledger.account(a).balance() == 0 && ledger.account(b).history().isEmpty(), "Not paid yet");
            }
            try (var ledger = new ShopLedger(directory)) {
                require(ledger.pending().equals(List.of(first, second)), "Unpaid invoices survive startup");
                ledger.cancel(second.orderId());
                ledger.cancel(second.orderId());
                require(!ledger.confirm(second.orderId()) && ledger.account(b).balance() == 0, "Cancelled");
                require(ledger.confirm(first.orderId()) && !ledger.confirm(first.orderId()), "Credit once");
                var paid = ledger.account(a);
                require(paid.balance() == 95 && paid.history().size() == 1, "Credited stored amount");
                require(!ledger.buy(a, "suffix_31", 96) && !ledger.buy(a, "suffix_31", -1)
                        && !ledger.buy(a, "suffix_31", 0) && !ledger.buy(b, "suffix_31", 1), "No overdraft");
                require(ledger.buy(a, "suffix_31", 45) && !ledger.buy(a, "suffix_31", 45), "Charge once");
                require(paid.owned().isEmpty() && paid.history().size() == 1, "Detached wallet view");
            }
            ShopLedger.Pending retry = new ShopLedger.Pending("order-3", a, "payment-3", 500, 5, 33, PaymentRoute.SBP);
            try (var ledger = new ShopLedger(directory)) {
                require(ledger.pending().isEmpty() && !ledger.confirm(first.orderId()), "Idempotent after reload");
                rejected(() -> ledger.add(new ShopLedger.Pending(first.orderId(), b, "p", 1, 1, 1, PaymentRoute.SBP)));
                rejected(() -> ledger.add(new ShopLedger.Pending("o", b, first.paymentId(), 1, 1, 1, PaymentRoute.SBP)));
                rejected(() -> ledger.add(second));
                var account = ledger.account(a);
                require(account.balance() == 50 && account.owned().equals(Set.of("suffix_31"))
                        && !ledger.buy(a, "suffix_31", 1), "Durable entitlement and debit");
                var history = account.history();
                require(history.size() == 2 && history.getFirst().delta() == -45
                        && history.getFirst().kind().equals("suffix_31") && history.getLast().kind().isEmpty()
                        && history.getLast().kopecks() == 10_000 && history.getLast().reference().equals("order-1")
                        && ledger.account(b).history().isEmpty(), "Owner-specific successful history, latest first");
                ledger.add(retry);
                require(ledger.confirm(retry.orderId()), "Fixture for interrupted write");
            }
            // Simulate process loss in the middle of an append. The prior OPEN
            // is intact, so the bank can be queried again after restart.
            try (var file = FileChannel.open(journal, StandardOpenOption.WRITE)) {
                file.truncate(file.size() - 13);
            }
            try (var ledger = new ShopLedger(directory)) {
                require(ledger.pending().equals(List.of(retry)) && ledger.account(a).balance() == 50, "Torn tail");
                require(ledger.confirm(retry.orderId()) && ledger.buy(a, "suffix_32", 55), "Resume after recovery");
            }
            try (var ledger = new ShopLedger(directory)) {
                require(ledger.account(a).balance() == 0 && ledger.account(a).owned().size() == 2,
                        "Recovered ledger remains appendable");
            }
            byte[] data = Files.readAllBytes(journal);
            data[32] ^= 1;
            Files.write(journal, data);
            rejected(() -> new ShopLedger(directory).close());
            require(java.util.Arrays.equals(data, Files.readAllBytes(journal)), "Damaged records preserved");
        } finally {
            Files.deleteIfExists(journal);
            Files.delete(directory);
        }
    }
}
