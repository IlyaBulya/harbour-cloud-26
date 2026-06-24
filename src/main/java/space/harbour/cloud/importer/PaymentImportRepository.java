package space.harbour.cloud.importer;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

interface PaymentImportRepository {

	void createRequest(String requestId, int totalRows, Instant now);

	void addRows(String requestId, List<ParsedPaymentRow> rows, Instant now);

	Optional<PaymentImportStatusResponse> findStatus(String requestId);

	List<StoredPaymentImportRow> findRows(String requestId);

	void markProcessing(String requestId, Instant now);

	void updateRowStatus(StoredPaymentImportRow row, PaymentImportRowStatus status, String errorMessage, Instant now);

	void completeRequest(String requestId, Instant now);

	void markFailed(String requestId, String errorMessage, Instant now);
}
