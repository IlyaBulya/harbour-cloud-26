package space.harbour.cloud.importer;

public record PaymentImportAcceptedResponse(
		String requestId,
		PaymentImportRequestStatus status,
		int totalRows
) {
}
