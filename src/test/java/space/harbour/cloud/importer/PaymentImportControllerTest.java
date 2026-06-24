package space.harbour.cloud.importer;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PaymentImportControllerTest {

	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-24T00:00:00Z"), ZoneOffset.UTC);

	private MockMvc mockMvc(PaymentImportService service) {
		return MockMvcBuilders.standaloneSetup(new PaymentImportController(service)).build();
	}

	@Test
	void importCsvFileReturnsRequestIdWith202AndStatusIsQueryable() throws Exception {
		InMemoryPaymentImportRepository repository = new InMemoryPaymentImportRepository();
		PaymentImportProcessor processor = new PaymentImportProcessor(
				repository,
				new StubCentralPaymentClient(ImportedPaymentStatus.CREATED, ImportedPaymentStatus.REPLAYED),
				CLOCK);
		PaymentImportService service = new PaymentImportService(
				new CsvPaymentParser(),
				repository,
				processor,
				Runnable::run,
				CLOCK);

		MockMultipartFile file = new MockMultipartFile(
				"file",
				"payments.csv",
				"text/csv",
				"""
						storeId,coffeeType,price,currency,loyaltyCardId
						store-1,LATTE,3.50,EUR,card-1
						store-1,AMERICANO,2.90,EUR,card-2
						""".getBytes(StandardCharsets.UTF_8));

		MvcResult result = mockMvc(service).perform(multipart("/api/v1/payment-imports").file(file))
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.requestId", notNullValue()))
				.andExpect(jsonPath("$.status").value("ACCEPTED"))
				.andExpect(jsonPath("$.totalRows").value(2))
				.andReturn();

		String requestId = com.jayway.jsonpath.JsonPath.read(
				result.getResponse().getContentAsString(),
				"$.requestId");

		mockMvc(service).perform(get("/api/v1/payment-imports/{requestId}", requestId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.requestId").value(requestId))
				.andExpect(jsonPath("$.status").value("DONE"))
				.andExpect(jsonPath("$.totalRows").value(2))
				.andExpect(jsonPath("$.processedRows").value(2))
				.andExpect(jsonPath("$.created").value(1))
				.andExpect(jsonPath("$.replayed").value(1))
				.andExpect(jsonPath("$.failed").value(0));
	}

	@Test
	void invalidCsvFileIsRejected() throws Exception {
		InMemoryPaymentImportRepository repository = new InMemoryPaymentImportRepository();
		PaymentImportProcessor processor = new PaymentImportProcessor(
				repository,
				new StubCentralPaymentClient(),
				CLOCK);
		PaymentImportService service = new PaymentImportService(
				new CsvPaymentParser(),
				repository,
				processor,
				Runnable::run,
				CLOCK);

		MockMultipartFile file = new MockMultipartFile(
				"file",
				"payments.csv",
				"text/csv",
				"coffeeType,price,currency,loyaltyCardId\nLATTE,3.50,EUR,card-1\n"
						.getBytes(StandardCharsets.UTF_8));

		mockMvc(service).perform(multipart("/api/v1/payment-imports")
						.file(file)
						.contentType(MediaType.MULTIPART_FORM_DATA))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.title").value("Payment import failed"))
				.andExpect(jsonPath("$.detail", containsString("storeId")));
	}

	@Test
	void unknownRequestStatusReturns404() throws Exception {
		InMemoryPaymentImportRepository repository = new InMemoryPaymentImportRepository();
		PaymentImportProcessor processor = new PaymentImportProcessor(
				repository,
				new StubCentralPaymentClient(),
				CLOCK);
		PaymentImportService service = new PaymentImportService(
				new CsvPaymentParser(),
				repository,
				processor,
				Runnable::run,
				CLOCK);

		mockMvc(service).perform(get("/api/v1/payment-imports/missing-request"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.title").value("Payment import request not found"));
	}

	private static final class StubCentralPaymentClient extends CentralPaymentClient {

		private final Queue<ImportedPaymentStatus> statuses;

		StubCentralPaymentClient(ImportedPaymentStatus... statuses) {
			super(RestClient.builder(), new ImporterProperties());
			this.statuses = new ArrayDeque<>(Arrays.asList(statuses));
		}

		@Override
		ImportedPaymentStatus register(ParsedPaymentRow row) {
			return statuses.remove();
		}
	}

	private static final class InMemoryPaymentImportRepository implements PaymentImportRepository {

		private final Map<String, RequestState> requests = new ConcurrentHashMap<>();

		@Override
		public void createRequest(String requestId, int totalRows, Instant now) {
			requests.put(requestId, new RequestState(requestId, totalRows, now));
		}

		@Override
		public void addRows(String requestId, List<ParsedPaymentRow> rows, Instant now) {
			RequestState request = requests.get(requestId);
			for (ParsedPaymentRow row : rows) {
				request.rows.add(new StoredPaymentImportRow(
						0,
						row.lineNumber(),
						requestId,
						row.storeId(),
						row.idempotencyKey(),
						row.coffeeType(),
						row.price(),
						row.currency(),
						row.loyaltyCardId(),
						PaymentImportRowStatus.PENDING));
			}
		}

		@Override
		public Optional<PaymentImportStatusResponse> findStatus(String requestId) {
			RequestState request = requests.get(requestId);
			if (request == null) {
				return Optional.empty();
			}
			int created = count(request, PaymentImportRowStatus.CREATED);
			int replayed = count(request, PaymentImportRowStatus.REPLAYED);
			int failed = count(request, PaymentImportRowStatus.FAILED);
			List<PaymentImportFailure> failures = request.rows.stream()
					.filter(row -> row.status() == PaymentImportRowStatus.FAILED)
					.map(row -> new PaymentImportFailure(row.lineNumber(), "failed"))
					.toList();
			return Optional.of(new PaymentImportStatusResponse(
					request.requestId,
					request.status,
					request.totalRows,
					created + replayed + failed,
					created,
					replayed,
					failed,
					failures,
					request.createdAt,
					request.updatedAt,
					request.lastError));
		}

		@Override
		public List<StoredPaymentImportRow> findRows(String requestId) {
			return List.copyOf(requests.get(requestId).rows);
		}

		@Override
		public void markProcessing(String requestId, Instant now) {
			updateRequest(requestId, PaymentImportRequestStatus.PROCESSING, now, null);
		}

		@Override
		public void updateRowStatus(
				StoredPaymentImportRow row,
				PaymentImportRowStatus status,
				String errorMessage,
				Instant now) {
			RequestState request = requests.get(row.requestId());
			request.rows.replaceAll(stored -> stored.lineNumber() == row.lineNumber()
					? new StoredPaymentImportRow(
							stored.shardIndex(),
							stored.lineNumber(),
							stored.requestId(),
							stored.storeId(),
							stored.idempotencyKey(),
							stored.coffeeType(),
							stored.price(),
							stored.currency(),
							stored.loyaltyCardId(),
							status)
					: stored);
			request.updatedAt = now;
		}

		@Override
		public void completeRequest(String requestId, Instant now) {
			updateRequest(requestId, PaymentImportRequestStatus.DONE, now, null);
		}

		@Override
		public void markFailed(String requestId, String errorMessage, Instant now) {
			updateRequest(requestId, PaymentImportRequestStatus.FAILED, now, errorMessage);
		}

		private void updateRequest(
				String requestId,
				PaymentImportRequestStatus status,
				Instant now,
				String lastError) {
			RequestState request = requests.get(requestId);
			request.status = status;
			request.updatedAt = now;
			request.lastError = lastError;
		}

		private int count(RequestState request, PaymentImportRowStatus status) {
			return (int) request.rows.stream()
					.filter(row -> row.status() == status)
					.count();
		}
	}

	private static final class RequestState {

		private final String requestId;
		private final int totalRows;
		private final Instant createdAt;
		private final List<StoredPaymentImportRow> rows = new ArrayList<>();
		private PaymentImportRequestStatus status = PaymentImportRequestStatus.ACCEPTED;
		private Instant updatedAt;
		private String lastError;

		private RequestState(String requestId, int totalRows, Instant createdAt) {
			this.requestId = requestId;
			this.totalRows = totalRows;
			this.createdAt = createdAt;
			this.updatedAt = createdAt;
		}
	}
}
