package space.harbour.cloud.importer;

import org.springframework.stereotype.Repository;
import space.harbour.cloud.payments.CoffeeType;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.stream.Collectors;

@Repository
class JdbcShardedPaymentImportRepository implements PaymentImportRepository {

	private static final String CREATE_REQUESTS_TABLE = """
			create table if not exists payment_import_requests (
			  request_id varchar(64) primary key,
			  status varchar(32) not null,
			  total_rows integer not null,
			  processed_rows integer not null,
			  created_count integer not null,
			  replayed_count integer not null,
			  failed_count integer not null,
			  created_at varchar(40) not null,
			  updated_at varchar(40) not null,
			  last_error varchar(1024)
			)
			""";

	private static final String CREATE_ROWS_TABLE = """
			create table if not exists payment_import_rows (
			  request_id varchar(64) not null,
			  line_number integer not null,
			  store_id varchar(255) not null,
			  idempotency_key varchar(255) not null,
			  coffee_type varchar(64) not null,
			  price numeric(19, 2) not null,
			  currency varchar(3) not null,
			  loyalty_card_id varchar(255),
			  status varchar(32) not null,
			  error_message varchar(1024),
			  updated_at varchar(40) not null,
			  primary key (request_id, line_number)
			)
			""";

	private static final String CREATE_ROWS_REQUEST_INDEX = """
			create index if not exists idx_payment_import_rows_request
			  on payment_import_rows (request_id)
			""";
	private static final int INITIALIZATION_ATTEMPTS = 20;
	private static final long INITIALIZATION_RETRY_DELAY_MILLIS = 500;

	private final List<PaymentImportDatabaseProperties.Shard> shards;

	JdbcShardedPaymentImportRepository(PaymentImportDatabaseProperties properties) {
		this.shards = properties.getShards();
		if (shards.size() < 2) {
			throw new IllegalArgumentException("payment-importer.database.shards must contain at least two shards");
		}
		for (PaymentImportDatabaseProperties.Shard shard : shards) {
			if (!hasText(shard.getUrl())) {
				throw new IllegalArgumentException("Each payment import database shard must define a JDBC url");
			}
		}
		initialize();
	}

	@Override
	public void createRequest(String requestId, int totalRows, Instant now) {
		String sql = """
				insert into payment_import_requests (
				  request_id, status, total_rows, processed_rows, created_count,
				  replayed_count, failed_count, created_at, updated_at, last_error
				) values (?, ?, ?, 0, 0, 0, 0, ?, ?, null)
				""";
		try (Connection connection = connection(shardIndexForRequest(requestId));
				PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setString(1, requestId);
			statement.setString(2, PaymentImportRequestStatus.ACCEPTED.name());
			statement.setInt(3, totalRows);
			statement.setString(4, now.toString());
			statement.setString(5, now.toString());
			statement.executeUpdate();
		}
		catch (SQLException ex) {
			throw new PaymentImportStorageException("Failed to store payment import request", ex);
		}
	}

	@Override
	public void addRows(String requestId, List<ParsedPaymentRow> rows, Instant now) {
		String sql = """
				insert into payment_import_rows (
				  request_id, line_number, store_id, idempotency_key, coffee_type,
				  price, currency, loyalty_card_id, status, error_message, updated_at
				) values (?, ?, ?, ?, ?, ?, ?, ?, ?, null, ?)
				""";
		Map<Integer, List<ParsedPaymentRow>> rowsByShard = rows.stream()
				.collect(Collectors.groupingBy(row -> shardIndexForPayment(row.storeId())));

		for (Map.Entry<Integer, List<ParsedPaymentRow>> entry : rowsByShard.entrySet()) {
			try (Connection connection = connection(entry.getKey());
					PreparedStatement statement = connection.prepareStatement(sql)) {
				for (ParsedPaymentRow row : entry.getValue()) {
					statement.setString(1, requestId);
					statement.setInt(2, row.lineNumber());
					statement.setString(3, row.storeId());
					statement.setString(4, row.idempotencyKey());
					statement.setString(5, row.coffeeType().name());
					statement.setBigDecimal(6, row.price());
					statement.setString(7, row.currency());
					statement.setString(8, row.loyaltyCardId());
					statement.setString(9, PaymentImportRowStatus.PENDING.name());
					statement.setString(10, now.toString());
					statement.addBatch();
				}
				statement.executeBatch();
			}
			catch (SQLException ex) {
				throw new PaymentImportStorageException("Failed to store payment import rows", ex);
			}
		}
	}

	@Override
	public Optional<PaymentImportStatusResponse> findStatus(String requestId) {
		String sql = """
				select request_id, status, total_rows, processed_rows, created_count,
				  replayed_count, failed_count, created_at, updated_at, last_error
				from payment_import_requests
				where request_id = ?
				""";
		try (Connection connection = connection(shardIndexForRequest(requestId));
				PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setString(1, requestId);
			try (ResultSet resultSet = statement.executeQuery()) {
				if (!resultSet.next()) {
					return Optional.empty();
				}
				return Optional.of(new PaymentImportStatusResponse(
						resultSet.getString("request_id"),
						PaymentImportRequestStatus.valueOf(resultSet.getString("status")),
						resultSet.getInt("total_rows"),
						resultSet.getInt("processed_rows"),
						resultSet.getInt("created_count"),
						resultSet.getInt("replayed_count"),
						resultSet.getInt("failed_count"),
						findFailures(requestId),
						Instant.parse(resultSet.getString("created_at")),
						Instant.parse(resultSet.getString("updated_at")),
						resultSet.getString("last_error")));
			}
		}
		catch (SQLException ex) {
			throw new PaymentImportStorageException("Failed to read payment import request", ex);
		}
	}

	@Override
	public List<StoredPaymentImportRow> findRows(String requestId) {
		String sql = """
				select line_number, store_id, idempotency_key, coffee_type, price,
				  currency, loyalty_card_id, status
				from payment_import_rows
				where request_id = ?
				""";
		List<StoredPaymentImportRow> rows = new ArrayList<>();
		for (int shardIndex = 0; shardIndex < shards.size(); shardIndex++) {
			try (Connection connection = connection(shardIndex);
					PreparedStatement statement = connection.prepareStatement(sql)) {
				statement.setString(1, requestId);
				try (ResultSet resultSet = statement.executeQuery()) {
					while (resultSet.next()) {
						rows.add(toStoredRow(shardIndex, requestId, resultSet));
					}
				}
			}
			catch (SQLException ex) {
				throw new PaymentImportStorageException("Failed to read payment import rows", ex);
			}
		}
		return rows.stream()
				.sorted(Comparator.comparingInt(StoredPaymentImportRow::lineNumber))
				.toList();
	}

	@Override
	public void markProcessing(String requestId, Instant now) {
		refreshRequestCounts(requestId, PaymentImportRequestStatus.PROCESSING, now, null);
	}

	@Override
	public void updateRowStatus(
			StoredPaymentImportRow row,
			PaymentImportRowStatus status,
			String errorMessage,
			Instant now) {
		String sql = """
				update payment_import_rows
				set status = ?, error_message = ?, updated_at = ?
				where request_id = ? and line_number = ?
				""";
		try (Connection connection = connection(row.shardIndex());
				PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setString(1, status.name());
			statement.setString(2, errorMessage);
			statement.setString(3, now.toString());
			statement.setString(4, row.requestId());
			statement.setInt(5, row.lineNumber());
			statement.executeUpdate();
			refreshRequestCounts(row.requestId(), PaymentImportRequestStatus.PROCESSING, now, null);
		}
		catch (SQLException ex) {
			throw new PaymentImportStorageException("Failed to update payment import row", ex);
		}
	}

	@Override
	public void completeRequest(String requestId, Instant now) {
		refreshRequestCounts(requestId, PaymentImportRequestStatus.DONE, now, null);
	}

	@Override
	public void markFailed(String requestId, String errorMessage, Instant now) {
		refreshRequestCounts(requestId, PaymentImportRequestStatus.FAILED, now, errorMessage);
	}

	int shardCount() {
		return shards.size();
	}

	int shardIndexForRequest(String requestId) {
		return shardIndex(requestId);
	}

	int shardIndexForPayment(String storeId) {
		return shardIndex(storeId);
	}

	private void initialize() {
		for (int i = 0; i < shards.size(); i++) {
			initializeShard(i);
		}
	}

	private void initializeShard(int shardIndex) {
		SQLException lastFailure = null;
		for (int attempt = 1; attempt <= INITIALIZATION_ATTEMPTS; attempt++) {
			try (Connection connection = connection(shardIndex);
					Statement statement = connection.createStatement()) {
				statement.execute(CREATE_REQUESTS_TABLE);
				statement.execute(CREATE_ROWS_TABLE);
				statement.execute(CREATE_ROWS_REQUEST_INDEX);
				return;
			}
			catch (SQLException ex) {
				lastFailure = ex;
				sleepBeforeRetry(attempt);
			}
		}
		throw new PaymentImportStorageException("Failed to initialize payment import shard " + shardIndex, lastFailure);
	}

	private void sleepBeforeRetry(int attempt) {
		if (attempt == INITIALIZATION_ATTEMPTS) {
			return;
		}
		try {
			Thread.sleep(INITIALIZATION_RETRY_DELAY_MILLIS);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new PaymentImportStorageException("Interrupted while initializing payment import shards", ex);
		}
	}

	private void refreshRequestCounts(
			String requestId,
			PaymentImportRequestStatus status,
			Instant now,
			String lastError) {
		Counts counts = counts(requestId);
		String sql = """
				update payment_import_requests
				set status = ?, processed_rows = ?, created_count = ?, replayed_count = ?,
				  failed_count = ?, updated_at = ?, last_error = ?
				where request_id = ?
				""";
		try (Connection connection = connection(shardIndexForRequest(requestId));
				PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setString(1, status.name());
			statement.setInt(2, counts.processedRows());
			statement.setInt(3, counts.created());
			statement.setInt(4, counts.replayed());
			statement.setInt(5, counts.failed());
			statement.setString(6, now.toString());
			statement.setString(7, lastError);
			statement.setString(8, requestId);
			statement.executeUpdate();
		}
		catch (SQLException ex) {
			throw new PaymentImportStorageException("Failed to update payment import request", ex);
		}
	}

	private Counts counts(String requestId) {
		String sql = """
				select status, count(*) as row_count
				from payment_import_rows
				where request_id = ?
				group by status
				""";
		EnumMap<PaymentImportRowStatus, Integer> counts = new EnumMap<>(PaymentImportRowStatus.class);
		for (int shardIndex = 0; shardIndex < shards.size(); shardIndex++) {
			try (Connection connection = connection(shardIndex);
					PreparedStatement statement = connection.prepareStatement(sql)) {
				statement.setString(1, requestId);
				try (ResultSet resultSet = statement.executeQuery()) {
					while (resultSet.next()) {
						PaymentImportRowStatus status = PaymentImportRowStatus.valueOf(resultSet.getString("status"));
						counts.merge(status, resultSet.getInt("row_count"), Integer::sum);
					}
				}
			}
			catch (SQLException ex) {
				throw new PaymentImportStorageException("Failed to count payment import rows", ex);
			}
		}
		return new Counts(
				counts.getOrDefault(PaymentImportRowStatus.CREATED, 0),
				counts.getOrDefault(PaymentImportRowStatus.REPLAYED, 0),
				counts.getOrDefault(PaymentImportRowStatus.FAILED, 0));
	}

	private List<PaymentImportFailure> findFailures(String requestId) {
		String sql = """
				select line_number, error_message
				from payment_import_rows
				where request_id = ? and status = ?
				order by line_number
				""";
		List<PaymentImportFailure> failures = new ArrayList<>();
		for (int shardIndex = 0; shardIndex < shards.size(); shardIndex++) {
			try (Connection connection = connection(shardIndex);
					PreparedStatement statement = connection.prepareStatement(sql)) {
				statement.setString(1, requestId);
				statement.setString(2, PaymentImportRowStatus.FAILED.name());
				try (ResultSet resultSet = statement.executeQuery()) {
					while (resultSet.next()) {
						failures.add(new PaymentImportFailure(
								resultSet.getInt("line_number"),
								resultSet.getString("error_message")));
					}
				}
			}
			catch (SQLException ex) {
				throw new PaymentImportStorageException("Failed to read payment import failures", ex);
			}
		}
		return failures.stream()
				.sorted(Comparator.comparingInt(PaymentImportFailure::lineNumber))
				.toList();
	}

	private StoredPaymentImportRow toStoredRow(int shardIndex, String requestId, ResultSet resultSet)
			throws SQLException {
		BigDecimal price = resultSet.getBigDecimal("price");
		return new StoredPaymentImportRow(
				shardIndex,
				resultSet.getInt("line_number"),
				requestId,
				resultSet.getString("store_id"),
				resultSet.getString("idempotency_key"),
				CoffeeType.valueOf(resultSet.getString("coffee_type")),
				price,
				resultSet.getString("currency"),
				resultSet.getString("loyalty_card_id"),
				PaymentImportRowStatus.valueOf(resultSet.getString("status")));
	}

	private Connection connection(int shardIndex) throws SQLException {
		PaymentImportDatabaseProperties.Shard shard = shards.get(shardIndex);
		Properties properties = new Properties();
		if (hasText(shard.getUsername())) {
			properties.setProperty("user", shard.getUsername());
		}
		if (hasText(shard.getPassword())) {
			properties.setProperty("password", shard.getPassword());
		}
		return DriverManager.getConnection(shard.getUrl(), properties);
	}

	private int shardIndex(String key) {
		return Math.floorMod(key.hashCode(), shards.size());
	}

	private static boolean hasText(String value) {
		return value != null && !value.isBlank();
	}

	private record Counts(int created, int replayed, int failed) {

		int processedRows() {
			return created + replayed + failed;
		}
	}
}
