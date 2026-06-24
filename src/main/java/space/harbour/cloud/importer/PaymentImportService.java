package space.harbour.cloud.importer;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;

@Service
class PaymentImportService {

	private final CsvPaymentParser parser;
	private final PaymentImportRepository repository;
	private final PaymentImportProcessor processor;
	private final Executor executor;
	private final Clock clock;

	@Autowired
	PaymentImportService(
			PaymentImportRepository repository,
			PaymentImportProcessor processor,
			@Qualifier("paymentImportExecutor") Executor executor,
			Clock clock) {
		this(new CsvPaymentParser(), repository, processor, executor, clock);
	}

	PaymentImportService(
			CsvPaymentParser parser,
			PaymentImportRepository repository,
			PaymentImportProcessor processor,
			Executor executor,
			Clock clock) {
		this.parser = parser;
		this.repository = repository;
		this.processor = processor;
		this.executor = executor;
		this.clock = clock;
	}

	PaymentImportAcceptedResponse importCsv(MultipartFile file) {
		if (file == null || file.isEmpty()) {
			throw new PaymentImportException("CSV file is required");
		}

		List<ParsedPaymentRow> rows = parse(file);
		String requestId = UUID.randomUUID().toString();
		Instant now = Instant.now(clock);
		repository.createRequest(requestId, rows.size(), now);
		repository.addRows(requestId, rows, now);

		if (rows.isEmpty()) {
			repository.completeRequest(requestId, Instant.now(clock));
			return new PaymentImportAcceptedResponse(requestId, PaymentImportRequestStatus.DONE, 0);
		}

		startProcessing(requestId);
		return new PaymentImportAcceptedResponse(requestId, PaymentImportRequestStatus.ACCEPTED, rows.size());
	}

	PaymentImportStatusResponse status(String requestId) {
		return repository.findStatus(requestId)
				.orElseThrow(() -> new PaymentImportNotFoundException(requestId));
	}

	private void startProcessing(String requestId) {
		try {
			executor.execute(() -> processor.process(requestId));
		}
		catch (RuntimeException ex) {
			repository.markFailed(requestId, "Failed to schedule payment import worker", Instant.now(clock));
			throw ex;
		}
	}

	private List<ParsedPaymentRow> parse(MultipartFile file) {
		try {
			return parser.parse(file.getInputStream());
		}
		catch (IOException ex) {
			throw new PaymentImportException("Failed to read CSV file", ex);
		}
	}
}
