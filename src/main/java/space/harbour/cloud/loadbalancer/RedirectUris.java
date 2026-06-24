package space.harbour.cloud.loadbalancer;

import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;

final class RedirectUris {

	private RedirectUris() {
	}

	static String pathAfterPrefix(String requestUri, String prefix) {
		if (!requestUri.startsWith(prefix)) {
			return "/";
		}
		String path = requestUri.substring(prefix.length());
		if (path.isBlank()) {
			return "/";
		}
		return path.startsWith("/") ? path : "/" + path;
	}

	static URI appendPathAndQuery(URI baseUrl, String path, String query) {
		return UriComponentsBuilder.fromUri(baseUrl)
				.replacePath(joinPaths(baseUrl.getRawPath(), path))
				.replaceQuery(query)
				.build(true)
				.toUri();
	}

	private static String joinPaths(String basePath, String childPath) {
		String base = stripTrailingSlashes(basePath == null ? "" : basePath);
		String child = childPath == null || childPath.isBlank() ? "/" : childPath;
		if (!child.startsWith("/")) {
			child = "/" + child;
		}
		if (base.isBlank()) {
			return child;
		}
		return child.equals("/") ? base + "/" : base + child;
	}

	private static String stripTrailingSlashes(String path) {
		String result = path;
		while (result.length() > 1 && result.endsWith("/")) {
			result = result.substring(0, result.length() - 1);
		}
		return result;
	}
}
