package space.harbour.cloud.loadbalancer;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.net.http.HttpClient;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(RedirectLoadBalancerProperties.class)
public class RedirectLoadBalancerConfig {

	@Bean
	HttpClient redirectLoadBalancerHttpClient(RedirectLoadBalancerProperties properties) {
		return HttpClient.newBuilder()
				.connectTimeout(properties.getHealthCheckTimeout())
				.build();
	}
}
