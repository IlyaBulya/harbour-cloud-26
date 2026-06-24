package space.harbour.cloud.importer;

class PaymentImportNotFoundException extends RuntimeException {

	PaymentImportNotFoundException(String requestId) {
		super("No payment import request with id " + requestId);
	}
}
