package me.skywars2.game.shop;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;

/** In-memory checkout and polling. No real shop, payment links or network connections. */
public final class YooKassaChecks {
    private YooKassaChecks() {}
    private static final String REF = "0123456789abcdef0123456789abcdef";
    private static final String ID = "01234567-89ab-cdef-0123-456789abcdef";
    private static final String LIVE_QR = "https://yoomoney.ru/checkout/payments/sbp?orderId=fixture";
    private static final String TEST_QR = "https://yoomoney.ru/api-pages/v2/payment-confirm/epl?orderId=fixture";
    private static final String RETURN = "https://shop.invalid/return";
    private static final String BASE = """
            {"id":"%s","test":false,"recipient":{"account_id":"123"},
             "amount":{"value":"14.05","currency":"RUB"},"metadata":{"order":"%s"},
             "payment_method":{"type":"sbp"},
            """.formatted(ID, REF);
    private static final String START = BASE + """
             "status":"pending","paid":false,"confirmation":{"type":"redirect","confirmation_url":"%s"}}
            """.formatted(LIVE_QR);
    private static final String PAID = BASE + """
             "status":"succeeded","paid":true,"refunded_amount":{"value":"0.00","currency":"RUB"}}
            """;

    private static void require(boolean value) {
        if (!value) throw new AssertionError("YooKassa checkout contract");
    }

    private static String mode(String json, boolean sandbox) {
        return sandbox ? json.replace("\"test\":false", "\"test\":true")
                .replace("\"sbp\"", "\"bank_card\"").replace(LIVE_QR, TEST_QR) : json;
    }

    private static YooKassa fake(String response) {
        return new YooKassa("123", "live_example", false, RETURN, (request, body) -> response);
    }

    private static void reject(String response, boolean create) throws Exception {
        try {
            if (create) fake(response).create(REF, 1405, PaymentRoute.SBP);
            else fake(response).status(REF, ID, 1405, PaymentRoute.SBP);
            throw new AssertionError("Invalid payment data accepted");
        } catch (IOException expected) {
            require(!expected.getMessage().contains(REF) && !expected.getMessage().contains("example"));
        }
    }

    public static void run() throws Exception {
        for (boolean sandbox : new boolean[]{true, false}) {
            var requests = new AtomicInteger();
            var route = sandbox ? PaymentRoute.TEST_CARD : PaymentRoute.SBP;
            String secret = sandbox ? "test_example" : "live_example";
            var bank = new YooKassa("123", secret, sandbox, RETURN, (request, body) -> {
                var url = request.uri();
                require(url.getScheme().equals("https") && url.getRawAuthority().equals("api.yookassa.ru")
                        && url.getQuery() == null && request.timeout().isPresent());
                String auth = "Basic " + Base64.getEncoder().encodeToString(("123:" + secret).getBytes(StandardCharsets.UTF_8));
                require(request.headers().firstValue("Authorization").orElseThrow().equals(auth));
                if (requests.getAndIncrement() < 2) {
                    require(request.method().equals("POST") && url.getPath().equals("/v3/payments")
                            && request.headers().firstValue("Idempotence-Key").orElseThrow().equals(REF)
                            && body.getAsJsonObject("amount").get("value").getAsString().equals("14.05")
                            && body.getAsJsonObject("amount").get("currency").getAsString().equals("RUB")
                            && body.getAsJsonObject("metadata").get("order").getAsString().equals(REF)
                            && body.getAsJsonObject("payment_method_data").get("type").getAsString()
                                .equals(sandbox ? "bank_card" : "sbp")
                            && body.getAsJsonObject("confirmation").get("type").getAsString().equals("redirect")
                            && body.getAsJsonObject("confirmation").get("return_url").getAsString().equals(RETURN)
                            && body.get("capture").getAsBoolean() && !body.toString().contains(secret));
                    return mode(START, sandbox);
                }
                require(request.method().equals("GET") && url.getPath().equals("/v3/payments/" + ID)
                        && body == null && request.headers().firstValue("Idempotence-Key").isEmpty());
                return mode(PAID, sandbox);
            });
            var invoice = bank.create(REF, 1405, route);
            require(invoice.paymentId().equals(ID) && invoice.payload().equals(sandbox ? TEST_QR : LIVE_QR));
            require(bank.create(REF, 1405, route).equals(invoice));
            require(bank.status(REF, ID, 1405, route) == PaymentGateway.State.CONFIRMED && requests.get() == 3);
        }

        for (var route : new PaymentRoute[]{PaymentRoute.SBER, PaymentRoute.T_BANK, PaymentRoute.ALFA, PaymentRoute.WEBSITE}) {
            var bank = new YooKassa("123", "live_example", false, RETURN, (request,body) -> {
                if (body == null) return PAID.replace("sbp",route == PaymentRoute.WEBSITE ? "bank_card" : route.method);
                if (route == PaymentRoute.WEBSITE) {
                    require(!body.has("payment_method_data"));
                    return START.replace("\"payment_method\":{\"type\":\"sbp\"},","");
                }
                require(body.getAsJsonObject("payment_method_data").get("type").getAsString().equals(route.method));
                return START.replace("\"sbp\"","\"" + route.method + "\"");
            });
            var invoice = bank.create(REF,1405,route);
            require(bank.status(REF,invoice.paymentId(),1405,route) == PaymentGateway.State.CONFIRMED);
        }
        require(fake(START).status(REF, ID, 1405, PaymentRoute.SBP) == PaymentGateway.State.PENDING);
        require(fake(START.replace("pending", "canceled")).status(REF, ID, 1405, PaymentRoute.SBP) == PaymentGateway.State.CANCELLED);
        require(fake(PAID.replace("succeeded", "waiting_for_capture")).status(REF, ID, 1405, PaymentRoute.SBP) == PaymentGateway.State.PENDING);
        require(fake(PAID.replace("0.00", "0.01")).status(REF, ID, 1405, PaymentRoute.SBP) == PaymentGateway.State.CANCELLED);
        require(fake(PAID.replace("0.00", "14.05")).status(REF, ID, 1405, PaymentRoute.SBP) == PaymentGateway.State.CANCELLED);
        for (String invalid : new String[]{START.replace("https:", "http:"),
                START.replace("yoomoney.ru", "yoomoney.ru@shop.invalid"),
                START.replace("yoomoney.ru", "yoomoney.ru.invalid"),
                START.replace("checkout", "profile"), START.replace("fixture", "X".repeat(280)),
                START.replace("redirect", "embedded"), START.replace(REF, "other"),
                START.replace("14.05", "14.00"), START.replace(ID, "bad"),
                START.replace("false", "true"), START.replace("sbp", "bank_card")}) reject(invalid, true);
        for (String invalid : new String[]{PAID.replace(REF, "other"), PAID.replace(ID, "bad"),
                PAID.replace("1234567-", "aaaaaaa-"), PAID.replace("123\"", "456\""),
                PAID.replace("sbp", "bank_card"), PAID.replace("RUB", "EUR"),
                PAID.replace("14.05", "14.0501"), PAID.replace("14.05", "141.05"),
                PAID.replace("true", "false"), PAID.replace("true", "\"true\""),
                PAID.replace("false", "true"), PAID.replace("\"test\":false,", ""),
                PAID.replace("paid\":true", "paid\":false,\"paid\":true"),
                PAID.replace("succeeded", "unknown"), PAID + "{}", " ".repeat(65537) + PAID})
            reject(invalid, false);
        try {
            new YooKassa("123", "live_example", true, RETURN, (request, body) -> START);
            throw new AssertionError("Unexpected live credentials in test mode");
        } catch (IllegalArgumentException expected) {
            require(!expected.getMessage().contains("example"));
        }
    }
}
