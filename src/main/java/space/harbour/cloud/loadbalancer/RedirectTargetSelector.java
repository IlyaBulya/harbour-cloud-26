package space.harbour.cloud.loadbalancer;

import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

@Component
class RedirectTargetSelector {

	private final ServiceInstanceRegistry registry;
	private final AtomicInteger position = new AtomicInteger();

	RedirectTargetSelector(ServiceInstanceRegistry registry) {
		this.registry = registry;
	}

	Optional<URI> select() {
		List<LoadBalancedInstance> healthyInstances = registry.healthyInstances();
		if (healthyInstances.isEmpty()) {
			return Optional.empty();
		}
		int index = Math.floorMod(position.getAndIncrement(), healthyInstances.size());
		return Optional.of(healthyInstances.get(index).baseUrl());
	}
}
