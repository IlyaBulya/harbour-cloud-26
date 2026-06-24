package space.harbour.cloud.loadbalancer;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "redirect-load-balancer.health-check-enabled=false")
class RedirectLoadBalancerNoTargetTest {

	@Autowired
	private WebApplicationContext context;

	@Test
	void redirectWithoutHealthyInstancesReturns503() throws Exception {
		MockMvcBuilders.webAppContextSetup(context).build()
				.perform(get("/lb/api/v1/payments"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.title").value("Redirect load balancer has no target"))
				.andExpect(jsonPath("$.detail").value("No healthy service instances are available"));
	}
}
