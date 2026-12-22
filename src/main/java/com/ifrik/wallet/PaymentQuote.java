package com.ifrik.wallet;

/** Écran de confirmation : à qui va l'argent et combien sera débité. */
public record PaymentQuote(String recipientName, long amountXaf, long feeXaf, long taxXaf, long totalXaf) {
}
