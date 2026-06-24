package space.harbour.cloud.loadbalancer;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RedirectLoadBalancerHealthCheckerTest {

	private static final Instant CHECKED_AT = Instant.parse("2026-06-23T00:00:00Z");
	private static final Clock CLOCK = Clock.fixed(CHECKED_AT, ZoneOffset.UTC);

	@Test
	void checkAllUpdatesInstanceHealthFromHealthEndpoint() throws Exception {
		HttpServer healthy = server(200);
		HttpServer unhealthy = server(503);
		healthy.start();
		unhealthy.start();

		try {
			RedirectLoadBalancerProperties properties = new RedirectLoadBalancerProperties();
			properties.setInstances(List.of(baseUrl(healthy), baseUrl(unhealthy)));
			properties.setHealthCheckTimeout(Duration.ofSeconds(1));

			ServiceInstanceRegistry registry = new ServiceInstanceRegistry(properties);
			RedirectLoadBalancerHealthChecker checker = new RedirectLoadBalancerHealthChecker(
					registry,
					properties,
					HttpClient.newHttpClient(),
					CLOCK);

			checker.checkAll();

			List<ServiceInstanceStatus> statuses = registry.statuses();
			assertTrue(statuses.getFirst().healthy());
			assertEquals(CHECKED_AT, statuses.getFirst().lastCheckedAt());
			assertNull(statuses.getFirst().lastError());
			assertFalse(statuses.get(1).healthy());
			assertEquals(CHECKED_AT, statuses.get(1).lastCheckedAt());
			assertEquals("HTTP 503", statuses.get(1).lastError());
		}
		finally {
			healthy.stop(0);
			unhealthy.stop(0);
		}
	}

	private static HttpServer server(int status) throws IOException {
		HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/api/v1/health", exchange -> {
			exchange.sendResponseHeaders(status, -1);
			exchange.close();
		});
		return server;
	}

	private static URI baseUrl(HttpServer server) {
		return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
	}
}
