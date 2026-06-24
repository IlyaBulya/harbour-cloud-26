package space.harbour.cloud.loadbalancer;

import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.List;

@Component
class ServiceInstanceRegistry {

	private final List<LoadBalancedInstance> instances;

	ServiceInstanceRegistry(RedirectLoadBalancerProperties properties) {
		this.instances = properties.getInstances().stream()
				.map(ServiceInstanceRegistry::validate)
				.distinct()
				.map(LoadBalancedInstance::new)
				.toList();
	}

	List<LoadBalancedInstance> healthyInstances() {
		return instances.stream()
				.filter(LoadBalancedInstance::healthy)
				.toList();
	}

	List<LoadBalancedInstance> allInstances() {
		return instances;
	}

	List<ServiceInstanceStatus> statuses() {
		return instances.stream()
				.map(LoadBalancedInstance::snapshot)
				.toList();
	}

	private static URI validate(URI uri) {
		if (uri.getScheme() == null || uri.getHost() == null) {
			throw new IllegalArgumentException("Load-balanced instance must be an absolute HTTP URL: " + uri);
		}
		if (!uri.getScheme().equals("http") && !uri.getScheme().equals("https")) {
			throw new IllegalArgumentException("Load-balanced instance must use http or https: " + uri);
		}
		if (uri.getQuery() != null || uri.getFragment() != null) {
			throw new IllegalArgumentException("Load-balanced instance must not contain query or fragment: " + uri);
		}
		return uri;
	}
}
