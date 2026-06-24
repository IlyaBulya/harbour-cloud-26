package space.harbour.cloud.importer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import space.harbour.cloud.payments.CoffeeType;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class JdbcShardedPaymentImportRepositoryTest {

	@TempDir
	private Path tempDir;

	@Test
	void storesPaymentRowsAcrossConfiguredShardsAndAggregatesStatus() {
		JdbcShardedPaymentImportRepository repository = repository();
		String requestId = "request-1";
		String storeOnShard0 = storeIdForShard(repository, 0);
		String storeOnShard1 = storeIdForShard(repository, 1);
		Instant now = Instant.parse("2026-06-24T00:00:00Z");

		assertNotEquals(
				repository.shardIndexForPayment(storeOnShard0),
				repository.shardIndexForPayment(storeOnShard1));

		repository.createRequest(requestId, 2, now);
		repository.addRows(requestId, List.of(
				row(2, storeOnShard0),
				row(3, storeOnShard1)), now);

		List<StoredPaymentImportRow> rows = repository.findRows(requestId);
		repository.updateRowStatus(rows.getFirst(), PaymentImportRowStatus.CREATED, null, now);
		repository.updateRowStatus(rows.get(1), PaymentImportRowStatus.FAILED, "remote failed", now);
		repository.completeRequest(requestId, now);

		PaymentImportStatusResponse status = repository.findStatus(requestId).orElseThrow();
		assertEquals(PaymentImportRequestStatus.DONE, status.status());
		assertEquals(2, status.totalRows());
		assertEquals(2, status.processedRows());
		assertEquals(1, status.created());
		assertEquals(0, status.replayed());
		assertEquals(1, status.failed());
		assertEquals(1, status.failures().size());
		assertEquals(3, status.failures().getFirst().lineNumber());
	}

	private JdbcShardedPaymentImportRepository repository() {
		PaymentImportDatabaseProperties properties = new PaymentImportDatabaseProperties();
		properties.setShards(List.of(
				shard(tempDir.resolve("shard-0")),
				shard(tempDir.resolve("shard-1"))));
		return new JdbcShardedPaymentImportRepository(properties);
	}

	private PaymentImportDatabaseProperties.Shard shard(Path path) {
		PaymentImportDatabaseProperties.Shard shard = new PaymentImportDatabaseProperties.Shard();
		shard.setUrl("jdbc:h2:file:" + path.toAbsolutePath() + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE");
		return shard;
	}

	private String storeIdForShard(JdbcShardedPaymentImportRepository repository, int shardIndex) {
		for (int i = 0; i < 1_000; i++) {
			String storeId = "store-" + i;
			if (repository.shardIndexForPayment(storeId) == shardIndex) {
				return storeId;
			}
		}
		throw new IllegalStateException("Could not find store id for shard " + shardIndex);
	}

	private ParsedPaymentRow row(int lineNumber, String storeId) {
		return new ParsedPaymentRow(
				lineNumber,
				storeId,
				"key-" + lineNumber,
				CoffeeType.LATTE,
				new BigDecimal("3.50"),
				"EUR",
				"card-" + lineNumber);
	}
}
