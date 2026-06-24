package space.harbour.cloud.loadbalancer;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

@RestController
public class RedirectLoadBalancerController {

	static final String REDIRECT_PREFIX = "/lb";

	private final RedirectTargetSelector selector;
	private final ServiceInstanceRegistry registry;

	RedirectLoadBalancerController(RedirectTargetSelector selector, ServiceInstanceRegistry registry) {
		this.selector = selector;
		this.registry = registry;
	}

	@RequestMapping({ REDIRECT_PREFIX, REDIRECT_PREFIX + "/**" })
	public ResponseEntity<?> redirect(HttpServletRequest request) {
		return selector.select()
				.<ResponseEntity<?>>map(baseUrl -> ResponseEntity
						.status(HttpStatus.FOUND)
						.location(redirectLocation(baseUrl, request))
						.build())
				.orElseGet(this::serviceUnavailable);
	}

	@GetMapping("/api/v1/load-balancer/instances")
	public List<ServiceInstanceStatus> listInstances() {
		return registry.statuses();
	}

	private URI redirectLocation(URI baseUrl, HttpServletRequest request) {
		String prefix = request.getContextPath() + REDIRECT_PREFIX;
		String path = RedirectUris.pathAfterPrefix(request.getRequestURI(), prefix);
		return RedirectUris.appendPathAndQuery(baseUrl, path, request.getQueryString());
	}

	private ResponseEntity<ProblemDetail> serviceUnavailable() {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(
				HttpStatus.SERVICE_UNAVAILABLE,
				"No healthy service instances are available");
		problem.setTitle("Redirect load balancer has no target");
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(problem);
	}
}
