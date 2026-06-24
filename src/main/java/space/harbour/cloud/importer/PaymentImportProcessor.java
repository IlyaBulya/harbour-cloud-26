package space.harbour.cloud.importer;

import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;

@Service
class PaymentImportProcessor {

	private final PaymentImportRepository repository;
	private final CentralPaymentClient centralPaymentClient;
	private final Clock clock;

	PaymentImportProcessor(
			PaymentImportRepository repository,
			CentralPaymentClient centralPaymentClient,
			Clock clock) {
		this.repository = repository;
		this.centralPaymentClient = centralPaymentClient;
		this.clock = clock;
	}

	void process(String requestId) {
		try {
			repository.markProcessing(requestId, Instant.now(clock));
			for (StoredPaymentImportRow row : repository.findRows(requestId)) {
				if (row.status() != PaymentImportRowStatus.PENDING) {
					continue;
				}
				processRow(row);
			}
			repository.completeRequest(requestId, Instant.now(clock));
		}
		catch (RuntimeException ex) {
			repository.markFailed(requestId, "Payment import worker failed: " + message(ex), Instant.now(clock));
		}
	}

	private void processRow(StoredPaymentImportRow row) {
		try {
			ImportedPaymentStatus status = centralPaymentClient.register(row.toParsedPaymentRow());
			repository.updateRowStatus(row, toRowStatus(status), null, Instant.now(clock));
		}
		catch (CentralPaymentException ex) {
			repository.updateRowStatus(row, PaymentImportRowStatus.FAILED, ex.getMessage(), Instant.now(clock));
		}
	}

	private PaymentImportRowStatus toRowStatus(ImportedPaymentStatus status) {
		return switch (status) {
			case CREATED -> PaymentImportRowStatus.CREATED;
			case REPLAYED -> PaymentImportRowStatus.REPLAYED;
		};
	}

	private String message(RuntimeException ex) {
		return ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
	}
}
