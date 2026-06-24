package space.harbour.cloud.loadbalancer;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;

@Component
class RedirectLoadBalancerHealthChecker {

	private final ServiceInstanceRegistry registry;
	private final RedirectLoadBalancerProperties properties;
	private final HttpClient httpClient;
	private final Clock clock;

	RedirectLoadBalancerHealthChecker(
			ServiceInstanceRegistry registry,
			RedirectLoadBalancerProperties properties,
			HttpClient httpClient,
			Clock clock) {
		this.registry = registry;
		this.properties = properties;
		this.httpClient = httpClient;
		this.clock = clock;
	}

	@Scheduled(fixedDelayString = "${redirect-load-balancer.health-check-interval:PT5S}")
	void scheduledHealthCheck() {
		if (properties.isHealthCheckEnabled()) {
			checkAll();
		}
	}

	void checkAll() {
		for (LoadBalancedInstance instance : registry.allInstances()) {
			check(instance);
		}
	}

	private void check(LoadBalancedInstance instance) {
		Instant checkedAt = Instant.now(clock);
		try {
			HttpRequest request = HttpRequest.newBuilder(healthCheckUri(instance.baseUrl()))
					.timeout(properties.getHealthCheckTimeout())
					.GET()
					.build();
			HttpResponse<Void> response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
			if (response.statusCode() >= 200 && response.statusCode() < 300) {
				instance.markHealthy(checkedAt);
				return;
			}
			instance.markUnhealthy(checkedAt, "HTTP " + response.statusCode());
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			instance.markUnhealthy(checkedAt, "Health check interrupted");
		}
		catch (IOException | IllegalArgumentException ex) {
			instance.markUnhealthy(checkedAt, ex.getClass().getSimpleName() + ": " + ex.getMessage());
		}
	}

	private URI healthCheckUri(URI baseUrl) {
		return RedirectUris.appendPathAndQuery(baseUrl, properties.getHealthCheckPath(), null);
	}
}
