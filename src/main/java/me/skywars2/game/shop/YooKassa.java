package me.skywars2.game.shop;

import com.google.gson.JsonObject;
import me.skywars2.game.genie.script.ScriptJson;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** One-stage payments. The QR encodes the hosted confirmation page, never a proof of payment. */
public final class YooKassa implements PaymentGateway {
    private static final URI PAYMENTS = URI.create("https://api.yookassa.ru/v3/payments");
    private static final Set<String> HOSTS = Set.of("yoomoney.ru", "yookassa.ru");
    private static final Pattern ORDER = Pattern.compile("[A-Za-z0-9_-]{1,64}");
    private static final Pattern PAYMENT = Pattern.compile("[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}");
    private static final int MAX_RESPONSE = 64 * 1024;
    private final String shopId, authorization, returnUrl;
    private final boolean sandbox;
    private final Transport transport;

    @FunctionalInterface
    interface Transport {
        String send(HttpRequest request, JsonObject body) throws Exception;
    }

    public YooKassa(String shopId, String secret, boolean sandbox, String returnUrl) {
        this(shopId, secret, sandbox, returnUrl, YooKassa::send);
    }

    YooKassa(String shopId, String secret, boolean sandbox, String returnUrl, Transport transport) {
        if (shopId == null || !shopId.matches("[0-9]{1,32}") || secret == null
                || !secret.matches("[!-~]{6,512}") || !secret.startsWith(sandbox ? "test_" : "live_"))
            throw new IllegalArgumentException("Invalid YooKassa credentials for this shop mode");
        URI target = parse(returnUrl);
        if (target == null || !"https".equals(target.getScheme()) || target.getHost() == null
                || target.getRawUserInfo() != null || returnUrl.length() > 2048)
            throw new IllegalArgumentException("Expected an HTTPS merchant return URL");
        this.shopId = shopId;
        this.authorization = "Basic " + Base64.getEncoder().encodeToString(
                (shopId + ":" + secret).getBytes(StandardCharsets.UTF_8));
        this.returnUrl = returnUrl;
        this.sandbox = sandbox;
        this.transport = transport;
    }

    @Override public Invoice create(String orderId, int kopecks, PaymentRoute route) throws Exception {
        if (route != PaymentRoute.WEBSITE && sandbox != (route == PaymentRoute.TEST_CARD)) throw invalid();
        validate(orderId, kopecks);
        var amount = new JsonObject();
        amount.addProperty("value", BigDecimal.valueOf(kopecks, 2).toPlainString());
        amount.addProperty("currency", "RUB");
        var redirect = new JsonObject();
        redirect.addProperty("type", "redirect");
        redirect.addProperty("return_url", returnUrl);
        var metadata = new JsonObject();
        metadata.addProperty("order", orderId);
        var body = new JsonObject();
        body.add("amount", amount);
        // Without payment_method_data YooKassa offers all methods connected to this merchant.
        if (route != PaymentRoute.WEBSITE) {
            var payment = new JsonObject();
            payment.addProperty("type", route.method);
            body.add("payment_method_data", payment);
        }
        body.add("confirmation", redirect);
        body.add("metadata", metadata);
        body.addProperty("capture", true);
        body.addProperty("description", "Пополнение баланса косметики LuckyWars, заказ " + orderId);
        var request = request(PAYMENTS).header("Idempotence-Key", orderId)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8)).build();
        var result = call(request, body);
        String paymentId = verify(result, orderId, kopecks, route);
        JsonObject confirmation = object(result, "confirmation");
        if (!"pending".equals(text(result, "status")) || flag(result, "paid")
                || !"redirect".equals(text(confirmation, "type")) || refunded(result)) throw invalid();
        String link = text(confirmation, "confirmation_url");
        URI qr = parse(link);
        if (qr == null || !link.matches("[!-~]{1,280}") || !"https".equals(qr.getScheme())
                || qr.getRawAuthority() == null || !HOSTS.contains(qr.getRawAuthority())
                || !qr.normalize().equals(qr) || qr.getRawFragment() != null
                || !(qr.getRawPath().startsWith("/checkout/")
                    || qr.getRawPath().startsWith("/api-pages/v2/payment-confirm/")
                    || qr.getRawPath().equals("/payments/external/confirmation"))) throw invalid();
        // The confirmation page's own orderId can differ from the API payment id.
        return new Invoice(paymentId, link);
    }

    @Override public State status(String orderId, String paymentId, int kopecks, PaymentRoute route) throws Exception {
        validate(orderId, kopecks);
        if (paymentId == null || !PAYMENT.matcher(paymentId).matches()) throw invalid();
        var result = call(request(URI.create(PAYMENTS + "/" + paymentId)).GET().build(), null);
        if (!paymentId.equals(verify(result, orderId, kopecks, route))) throw invalid();
        boolean paid = flag(result, "paid");
        return switch (text(result, "status")) {
            case "pending", "waiting_for_capture" -> State.PENDING;
            case "canceled" -> State.CANCELLED;
            case "succeeded" -> {
                if (!paid) throw invalid();
                yield refunded(result) ? State.CANCELLED : State.CONFIRMED;
            }
            default -> throw invalid();
        };
    }

    private String verify(JsonObject result, String orderId, int kopecks, PaymentRoute route) throws IOException {
        // Hosted checkout may have no selected method until the customer actually pays.
        if (result.has("payment_method") || "succeeded".equals(text(result, "status"))) {
            String actual = text(object(result, "payment_method"), "type");
            if (actual.isBlank() || (route.method != null && !route.method.equals(actual))) throw invalid();
        }
        String id = text(result, "id");
        if (!PAYMENT.matcher(id).matches() || flag(result, "test") != sandbox
                || !orderId.equals(text(object(result, "metadata"), "order"))
                || !shopId.equals(text(object(result, "recipient"), "account_id"))
                || !rubles(object(result, "amount")).equals(BigDecimal.valueOf(kopecks, 2))) throw invalid();
        return id;
    }

    private static void validate(String orderId, int kopecks) {
        if (orderId == null || !ORDER.matcher(orderId).matches() || kopecks < 100 || kopecks > 70_000_000)
            throw new IllegalArgumentException("Invalid shop order");
    }

    private static BigDecimal rubles(JsonObject amount) throws IOException {
        String value = text(amount, "value");
        if (!"RUB".equals(text(amount, "currency")) || !value.matches("[0-9]{1,10}\\.[0-9]{2}")) throw invalid();
        return new BigDecimal(value);
    }

    private static boolean refunded(JsonObject result) throws IOException {
        return result.has("refunded_amount") && rubles(object(result, "refunded_amount")).signum() != 0;
    }

    private HttpRequest.Builder request(URI url) {
        return HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(10))
                .header("Accept", "application/json").header("Authorization", authorization);
    }

    private JsonObject call(HttpRequest request, JsonObject body) throws Exception {
        try {
            String response = transport.send(request, body);
            if (response == null || response.length() > MAX_RESPONSE) throw invalid();
            return ScriptJson.parse(response);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw stopped;
        } catch (Exception ignored) {
            // Neither payer information, QR links nor credential-bearing requests belong in logs.
            throw invalid();
        }
    }

    private static IOException invalid() { return new IOException("YooKassa request failed or payment mismatch"); }

    private static URI parse(String value) {
        try {
            return value == null ? null : URI.create(value);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static JsonObject object(JsonObject parent, String key) throws IOException {
        if (!parent.has(key) || !parent.get(key).isJsonObject()) throw invalid();
        return parent.getAsJsonObject(key);
    }

    private static String text(JsonObject parent, String key) throws IOException {
        var value = parent.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) throw invalid();
        return value.getAsString();
    }

    private static boolean flag(JsonObject parent, String key) throws IOException {
        var value = parent.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) throw invalid();
        return value.getAsBoolean();
    }

    private static class Network {
        static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4))
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    private static String send(HttpRequest request, JsonObject ignored) throws Exception {
        var future = Network.CLIENT.sendAsync(request, HttpResponse.BodyHandlers.limiting(
                HttpResponse.BodyHandlers.ofByteArray(), MAX_RESPONSE));
        try {
            var response = future.get(12, TimeUnit.SECONDS);
            if (response.statusCode() != 200) throw invalid();
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(response.body())).toString();
        } finally {
            if (!future.isDone()) future.cancel(true);
        }
    }
}
