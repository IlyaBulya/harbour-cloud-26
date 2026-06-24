package space.harbour.cloud.importer;

import java.time.Instant;
import java.util.List;

public record PaymentImportStatusResponse(
		String requestId,
		PaymentImportRequestStatus status,
		int totalRows,
		int processedRows,
		int created,
		int replayed,
		int failed,
		List<PaymentImportFailure> failures,
		Instant createdAt,
		Instant updatedAt,
		String lastError
) {
}
