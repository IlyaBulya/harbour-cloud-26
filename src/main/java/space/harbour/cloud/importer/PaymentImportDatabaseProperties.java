package space.harbour.cloud.importer;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties(prefix = "payment-importer.database")
public class PaymentImportDatabaseProperties {

	private List<Shard> shards = new ArrayList<>();

	public List<Shard> getShards() {
		return List.copyOf(shards);
	}

	public void setShards(List<Shard> shards) {
		this.shards = shards == null ? new ArrayList<>() : new ArrayList<>(shards);
	}

	public static class Shard {

		private String url;
		private String username;
		private String password;

		public String getUrl() {
			return url;
		}

		public void setUrl(String url) {
			this.url = url;
		}

		public String getUsername() {
			return username;
		}

		public void setUsername(String username) {
			this.username = username;
		}

		public String getPassword() {
			return password;
		}

		public void setPassword(String password) {
			this.password = password;
		}
	}
}
