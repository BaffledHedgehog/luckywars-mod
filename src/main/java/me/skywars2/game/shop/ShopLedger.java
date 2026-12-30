package me.skywars2.game.shop;

import com.google.gson.Gson;

import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.zip.CRC32C;

/** One server-wide ledger, independent of room checkpoints and player saves.
 * The shop worker serializes all access. Only immutable snapshots leave it. */
public final class ShopLedger implements AutoCloseable {
    public record Pending(String orderId, UUID owner, String paymentId, int kopecks, int credits, long createdMillis, PaymentRoute route) {}
    public record Entry(long timeMillis, String reference, String kind, int delta, int kopecks) {}
    public record Account(long balance, Set<String> owned, List<Entry> history) {}

    private enum Op { OPEN, CONFIRM, CANCEL, BUY }
    private record Event(Op op, long time, String reference, Pending invoice, UUID owner, String kind, int cost) {}
    private static final Gson JSON = new Gson();
    private static final Pattern ID = Pattern.compile("[a-zA-Z0-9:._/-]{1,128}");
    private static final int MAGIC = 0x4c575331; // LWS1
    private static final int FRAME = 1024, HEADER = 16, CHECKSUM = FRAME - 4;
    private static final Account EMPTY = new Account(0, Set.of(), List.of());

    private static final class Wallet {
        long balance;
        final Set<String> owned = new HashSet<>();
        final ArrayDeque<Entry> history = new ArrayDeque<>();
    }

    private final Map<UUID, Wallet> accounts = new HashMap<>();
    private final Map<String, Pending> pending = new LinkedHashMap<>();
    private final Set<UUID> waiting = new HashSet<>();
    // Both identifiers stay reserved even after a cancellation.
    private final Set<String> orders = new HashSet<>();
    private final Set<String> payments = new HashSet<>();
    private final FileChannel channel;
    private final FileLock lock;
    private long offset;
    private boolean failed;

    public ShopLedger(Path directory) throws IOException {
        Files.createDirectories(directory);
        channel = FileChannel.open(directory.resolve("shop-v1.journal"), StandardOpenOption.CREATE,
                StandardOpenOption.READ, StandardOpenOption.WRITE);
        try {
            try {
                lock = channel.tryLock();
            } catch (OverlappingFileLockException busy) {
                throw new IOException("Shop ledger already open", busy);
            }
            if (lock == null) throw new IOException("Shop ledger already open");
            replay();
        } catch (IOException | RuntimeException error) {
            try { channel.close(); } catch (IOException close) { error.addSuppressed(close); }
            throw error;
        }
    }

    public Account account(UUID owner) {
        checkOpen();
        Wallet wallet = accounts.get(owner);
        return wallet == null ? EMPTY : new Account(wallet.balance, Set.copyOf(wallet.owned), List.copyOf(wallet.history));
    }

    Map<UUID, Set<String>> holdings() {
        checkOpen();
        var result = new HashMap<UUID, Set<String>>();
        accounts.forEach((id, wallet) -> {
            if (!wallet.owned.isEmpty()) result.put(id, Set.copyOf(wallet.owned));
        });
        return result;
    }

    public List<Pending> pending() {
        checkOpen();
        return List.copyOf(pending.values());
    }

    public void add(Pending invoice) throws IOException {
        checkOpen();
        if (invoice == null) throw new IOException("Missing shop invoice");
        apply(new Event(Op.OPEN, invoice.createdMillis(), invoice.orderId(), invoice, null, null, 0), true);
    }

    public boolean confirm(String orderId) throws IOException {
        checkOpen();
        if (!pending.containsKey(orderId)) return false;
        apply(new Event(Op.CONFIRM, System.currentTimeMillis(), orderId, null, null, null, 0), true);
        return true;
    }

    public void cancel(String orderId) throws IOException {
        checkOpen();
        if (pending.containsKey(orderId))
            apply(new Event(Op.CANCEL, System.currentTimeMillis(), orderId, null, null, null, 0), true);
    }

    public boolean buy(UUID owner, String kind, int cost) throws IOException {
        checkOpen();
        if (!canBuy(owner, kind, cost)) return false;
        apply(new Event(Op.BUY, System.currentTimeMillis(), UUID.randomUUID().toString(), null, owner, kind, cost), true);
        return true;
    }

    private boolean canBuy(UUID owner, String kind, int cost) {
        Wallet wallet = accounts.get(owner);
        return wallet != null && cost > 0 && wallet.balance >= cost && valid(kind) && !wallet.owned.contains(kind);
    }

    private static boolean valid(String value) {
        return value != null && ID.matcher(value).matches();
    }

    private void checkOpen() {
        if (failed || !lock.isValid()) throw new IllegalStateException("Shop ledger unavailable");
    }

    // Validate before writing. Each transaction has one durable record, including
    // the debit and the entitlement together. Replay follows the same transitions.
    private void apply(Event e, boolean persist) throws IOException {
        if (e == null || e.op == null || !valid(e.reference) || e.time < 0)
            throw new IOException("Invalid shop transaction");
        switch (e.op) {
            case OPEN -> {
                Pending p = e.invoice;
                if (p == null || !e.reference.equals(p.orderId) || !valid(p.paymentId) || p.owner == null
                        || p.route == null || p.kopecks <= 0 || p.credits <= 0 || p.createdMillis != e.time
                        || waiting.contains(p.owner) || orders.contains(p.orderId) || payments.contains(p.paymentId))
                    throw new IOException("Invalid or duplicate shop invoice");
                if (persist) append(e);
                pending.put(p.orderId, p);
                waiting.add(p.owner);
                orders.add(p.orderId);
                payments.add(p.paymentId);
            }
            case CONFIRM, CANCEL -> {
                Pending p = pending.get(e.reference);
                if (p == null) throw new IOException("Shop invoice already closed or missing");
                if (e.op == Op.CONFIRM) {
                    Wallet wallet = accounts.computeIfAbsent(p.owner, ignored -> new Wallet());
                    long updated = Math.addExact(wallet.balance, p.credits);
                    if (persist) append(e);
                    wallet.balance = updated;
                    wallet.history.addFirst(new Entry(e.time, p.orderId, "", p.credits, p.kopecks));
                } else if (persist) append(e);
                pending.remove(p.orderId);
                waiting.remove(p.owner);
            }
            case BUY -> {
                if (!canBuy(e.owner, e.kind, e.cost)) throw new IOException("Invalid shop purchase");
                if (persist) append(e);
                Wallet wallet = accounts.get(e.owner);
                wallet.balance -= e.cost;
                wallet.owned.add(e.kind);
                wallet.history.addFirst(new Entry(e.time, e.reference, e.kind, -e.cost, 0));
            }
        }
    }

    private static int checksum(ByteBuffer frame) {
        CRC32C crc = new CRC32C();
        crc.update(frame.array(), 0, CHECKSUM);
        return (int) crc.getValue();
    }

    private void append(Event event) throws IOException {
        byte[] bytes = JSON.toJson(event).getBytes(StandardCharsets.UTF_8);
        if (bytes.length > CHECKSUM - HEADER) throw new IOException("Oversized shop record");
        ByteBuffer frame = ByteBuffer.allocate(FRAME);
        frame.putInt(MAGIC).putLong(offset).putInt(bytes.length).put(bytes);
        frame.putInt(CHECKSUM, checksum(frame)).rewind();
        // A failed force() leaves the commit outcome unknown. Never reuse the
        // channel or expose a stale balance until recovery has read it back.
        failed = true;
        if (channel.size() != offset) throw new IOException("Shop journal changed externally");
        while (frame.hasRemaining()) channel.write(frame);
        channel.force(true);
        offset += FRAME;
        failed = false;
    }

    private void replay() throws IOException {
        long length = channel.size();
        ByteBuffer frame = ByteBuffer.allocate(FRAME);
        while (offset < length) {
            frame.clear().limit((int) Math.min(FRAME, length - offset));
            while (frame.hasRemaining()) if (channel.read(frame) < 0) throw new EOFException();
            frame.flip();
            if (frame.remaining() < FRAME) {
                // A short final write cannot contain a complete transaction. Reject
                // unrelated data rather than truncating an unrecognized file.
                ByteBuffer prefix = ByteBuffer.allocate(12).putInt(MAGIC).putLong(offset);
                for (int i = 0; i < Math.min(12, frame.remaining()); i++)
                    if (frame.get(i) != prefix.get(i)) throw new IOException("Invalid shop journal tail");
                channel.truncate(offset);
                channel.force(true);
                break;
            }
            if (frame.getInt() != MAGIC || frame.getLong() != offset || frame.getInt(CHECKSUM) != checksum(frame))
                throw new IOException("Damaged shop journal at " + offset);
            int size = frame.getInt();
            if (size <= 0 || size > CHECKSUM - HEADER) throw new IOException("Invalid shop record length");
            try {
                String json = new String(frame.array(), HEADER, size, StandardCharsets.UTF_8);
                apply(JSON.fromJson(json, Event.class), false);
            } catch (RuntimeException error) {
                throw new IOException("Invalid shop event at " + offset, error);
            }
            offset += FRAME;
        }
    }

    @Override public void close() throws IOException {
        channel.close();
    }
}
