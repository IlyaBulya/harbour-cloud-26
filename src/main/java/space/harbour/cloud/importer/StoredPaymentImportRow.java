package space.harbour.cloud.importer;

import space.harbour.cloud.payments.CoffeeType;

import java.math.BigDecimal;

record StoredPaymentImportRow(
		int shardIndex,
		int lineNumber,
		String requestId,
		String storeId,
		String idempotencyKey,
		CoffeeType coffeeType,
		BigDecimal price,
		String currency,
		String loyaltyCardId,
		PaymentImportRowStatus status
) {

	ParsedPaymentRow toParsedPaymentRow() {
		return new ParsedPaymentRow(
				lineNumber,
				storeId,
				idempotencyKey,
				coffeeType,
				price,
				currency,
				loyaltyCardId);
	}
}
