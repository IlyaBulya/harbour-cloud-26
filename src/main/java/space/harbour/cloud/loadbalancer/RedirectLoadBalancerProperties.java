package space.harbour.cloud.loadbalancer;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties(prefix = "redirect-load-balancer")
public class RedirectLoadBalancerProperties {

	private List<URI> instances = new ArrayList<>();
	private String healthCheckPath = "/api/v1/health";
	private Duration healthCheckTimeout = Duration.ofSeconds(1);
	private Duration healthCheckInterval = Duration.ofSeconds(5);
	private boolean healthCheckEnabled = true;

	public List<URI> getInstances() {
		return List.copyOf(instances);
	}

	public void setInstances(List<URI> instances) {
		this.instances = instances == null ? new ArrayList<>() : new ArrayList<>(instances);
	}

	public String getHealthCheckPath() {
		return healthCheckPath;
	}

	public void setHealthCheckPath(String healthCheckPath) {
		if (healthCheckPath == null || healthCheckPath.isBlank()) {
			throw new IllegalArgumentException("healthCheckPath must not be blank");
		}
		this.healthCheckPath = healthCheckPath.startsWith("/") ? healthCheckPath : "/" + healthCheckPath;
	}

	public Duration getHealthCheckTimeout() {
		return healthCheckTimeout;
	}

	public void setHealthCheckTimeout(Duration healthCheckTimeout) {
		if (healthCheckTimeout == null || healthCheckTimeout.isZero() || healthCheckTimeout.isNegative()) {
			throw new IllegalArgumentException("healthCheckTimeout must be positive");
		}
		this.healthCheckTimeout = healthCheckTimeout;
	}

	public Duration getHealthCheckInterval() {
		return healthCheckInterval;
	}

	public void setHealthCheckInterval(Duration healthCheckInterval) {
		if (healthCheckInterval == null || healthCheckInterval.isZero() || healthCheckInterval.isNegative()) {
			throw new IllegalArgumentException("healthCheckInterval must be positive");
		}
		this.healthCheckInterval = healthCheckInterval;
	}

	public boolean isHealthCheckEnabled() {
		return healthCheckEnabled;
	}

	public void setHealthCheckEnabled(boolean healthCheckEnabled) {
		this.healthCheckEnabled = healthCheckEnabled;
	}
}
