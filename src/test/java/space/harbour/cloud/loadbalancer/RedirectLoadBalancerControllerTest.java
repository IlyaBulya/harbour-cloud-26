package space.harbour.cloud.loadbalancer;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
		"redirect-load-balancer.instances[0]=http://backend-a.test:8081",
		"redirect-load-balancer.instances[1]=http://backend-b.test/base",
		"redirect-load-balancer.health-check-enabled=false"
})
class RedirectLoadBalancerControllerTest {

	@Autowired
	private WebApplicationContext context;

	private MockMvc mockMvc() {
		return MockMvcBuilders.webAppContextSetup(context).build();
	}

	@Test
	void redirectUsesRoundRobinAndPreservesPathAndQuery() throws Exception {
		MockMvc mvc = mockMvc();

		mvc.perform(get("/lb/api/v1/payments")
						.queryParam("storeId", "store-london-01"))
				.andExpect(status().isFound())
				.andExpect(header().string(
						"Location",
						"http://backend-a.test:8081/api/v1/payments?storeId=store-london-01"));

		mvc.perform(post("/lb/api/v1/payments")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{}"))
				.andExpect(status().isFound())
				.andExpect(header().string(
						"Location",
						"http://backend-b.test/base/api/v1/payments"));

		mvc.perform(get("/lb"))
				.andExpect(status().isFound())
				.andExpect(header().string("Location", "http://backend-a.test:8081/"));
	}

	@Test
	void instancesEndpointReturnsConfiguredServices() throws Exception {
		mockMvc().perform(get("/api/v1/load-balancer/instances"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].baseUrl").value("http://backend-a.test:8081"))
				.andExpect(jsonPath("$[0].healthy").value(true))
				.andExpect(jsonPath("$[1].baseUrl").value("http://backend-b.test/base"))
				.andExpect(jsonPath("$[1].healthy").value(true));
	}
}
