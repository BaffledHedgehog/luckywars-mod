package me.skywars2.game.shop;

/** Stored on the invoice so retries and restarts keep the same checkout method. */
public enum PaymentRoute {
    SBP("sbp"), SBER("sberbank"), T_BANK("tinkoff_bank"), ALFA("alfa_pay"),
    TEST_CARD("bank_card"), WEBSITE(null);

    final String method;
    PaymentRoute(String method) { this.method = method; }
}
