package space.harbour.cloud.importer;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.client.RestClient;

import java.util.concurrent.Executor;

@Configuration
@EnableConfigurationProperties({ ImporterProperties.class, PaymentImportDatabaseProperties.class })
public class ImporterConfig {

	@Bean
	RestClient.Builder restClientBuilder() {
		return RestClient.builder();
	}

	@Bean
	@Qualifier("paymentImportExecutor")
	Executor paymentImportExecutor(ImporterProperties properties) {
		ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
		executor.setThreadNamePrefix("payment-import-");
		executor.setCorePoolSize(properties.getAsyncWorkers());
		executor.setMaxPoolSize(properties.getAsyncWorkers());
		executor.initialize();
		return executor;
	}
}
