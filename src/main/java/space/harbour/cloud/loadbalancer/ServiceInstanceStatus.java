package space.harbour.cloud.loadbalancer;

import java.time.Instant;

public record ServiceInstanceStatus(
		String baseUrl,
		boolean healthy,
		Instant lastCheckedAt,
		String lastError) {
}
