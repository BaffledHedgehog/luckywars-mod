package me.skywars2.game.shop;

/** Called by the shop worker only. A QR code never constitutes proof of payment. */
public interface PaymentGateway {
    record Invoice(String paymentId, String payload) {}
    enum State { PENDING, CONFIRMED, CANCELLED }
    Invoice create(String orderId, int kopecks, PaymentRoute route) throws Exception;
    State status(String orderId, String paymentId, int kopecks, PaymentRoute route) throws Exception;
}
