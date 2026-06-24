package space.harbour.cloud.loadbalancer;

import java.net.URI;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;

final class LoadBalancedInstance {

	private final URI baseUrl;
	private final AtomicBoolean healthy = new AtomicBoolean(true);
	private volatile Instant lastCheckedAt;
	private volatile String lastError;

	LoadBalancedInstance(URI baseUrl) {
		this.baseUrl = baseUrl;
	}

	URI baseUrl() {
		return baseUrl;
	}

	boolean healthy() {
		return healthy.get();
	}

	void markHealthy(Instant checkedAt) {
		healthy.set(true);
		lastCheckedAt = checkedAt;
		lastError = null;
	}

	void markUnhealthy(Instant checkedAt, String error) {
		healthy.set(false);
		lastCheckedAt = checkedAt;
		lastError = error;
	}

	ServiceInstanceStatus snapshot() {
		return new ServiceInstanceStatus(baseUrl.toString(), healthy(), lastCheckedAt, lastError);
	}
}
