package ar.joaquin.aij.vsp;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class PluginUpdateChecker {
    private static final String RELEASE_URL =
            "https://api.github.com/repos/jruizluque/astroimagej-vsp-plugin/releases/latest";

    enum Status {
        NO_RELEASE,
        CURRENT,
        UPDATE_AVAILABLE
    }

    static final class Result {
        final Status status;
        final String releaseUrl;

        private Result(Status status, String releaseUrl) {
            this.status = status;
            this.releaseUrl = releaseUrl;
        }
    }

    static final class RateLimitException extends IOException {
        private static final long serialVersionUID = 1L;

        private RateLimitException() {
            super("GitHub API rate limit exceeded.");
        }
    }

    private PluginUpdateChecker() {
    }

    static Result checkForUpdates(String currentVersion) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(RELEASE_URL).openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(15000);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "AstroImageJ-AAVSO-VSP");
        try {
            int status = connection.getResponseCode();
            if (status == HttpURLConnection.HTTP_NOT_FOUND) {
                return new Result(Status.NO_RELEASE, null);
            }
            if (status != HttpURLConnection.HTTP_OK) {
                throw apiError(status, readErrorBody(connection));
            }
            String body;
            try (InputStream stream = connection.getInputStream()) {
                body = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            }
            return parseResponse(status, body, currentVersion);
        } finally {
            connection.disconnect();
        }
    }

    static Result parseResponse(int status, String body, String currentVersion) throws IOException {
        if (status == HttpURLConnection.HTTP_NOT_FOUND) {
            return new Result(Status.NO_RELEASE, null);
        }
        if (status != HttpURLConnection.HTTP_OK) {
            throw apiError(status, body);
        }

        Object parsed = VspApiClient.parseJson(body);
        if (!(parsed instanceof Map)) throw new IOException("GitHub release response is not a JSON object.");
        @SuppressWarnings("unchecked")
        Map<String, Object> release = (Map<String, Object>) parsed;
        String tagName = requiredString(release, "tag_name");
        if (compareVersions(tagName, currentVersion) <= 0) {
            return new Result(Status.CURRENT, null);
        }
        String releaseUrl = releasePageUrl(release);
        validateJarAsset(release.get("assets"));
        return new Result(Status.UPDATE_AVAILABLE, releaseUrl);
    }

    private static String readErrorBody(HttpURLConnection connection) throws IOException {
        InputStream stream = connection.getErrorStream();
        if (stream == null) return "";
        try (InputStream errorStream = stream) {
            return new String(errorStream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static IOException apiError(int status, String body) {
        if (status == HttpURLConnection.HTTP_FORBIDDEN && isRateLimitResponse(body)) {
            return new RateLimitException();
        }
        return new IOException("GitHub API returned HTTP " + status);
    }

    private static boolean isRateLimitResponse(String body) {
        try {
            Object parsed = VspApiClient.parseJson(body);
            if (!(parsed instanceof Map)) return false;
            Object message = ((Map<?, ?>) parsed).get("message");
            if (!(message instanceof String)) return false;
            String normalized = ((String) message).toLowerCase(Locale.ROOT);
            return normalized.contains("api rate limit exceeded")
                    || normalized.contains("secondary rate limit");
        } catch (IOException exception) {
            return false;
        }
    }

    static int compareVersions(String first, String second) throws IOException {
        BigInteger[] firstParts = parseVersion(first);
        BigInteger[] secondParts = parseVersion(second);
        for (int i = 0; i < firstParts.length; i++) {
            int comparison = firstParts[i].compareTo(secondParts[i]);
            if (comparison != 0) return comparison;
        }
        return 0;
    }

    private static BigInteger[] parseVersion(String value) throws IOException {
        String normalized = value == null ? "" : value.trim();
        if (normalized.startsWith("v") || normalized.startsWith("V")) {
            normalized = normalized.substring(1);
        }
        String[] parts = normalized.split("\\.", -1);
        if (parts.length != 3) throw new IOException("Invalid plugin version: " + value);
        BigInteger[] parsed = new BigInteger[3];
        for (int i = 0; i < parts.length; i++) {
            if (!parts[i].matches("0|[1-9][0-9]*")) {
                throw new IOException("Invalid plugin version: " + value);
            }
            parsed[i] = new BigInteger(parts[i]);
        }
        return parsed;
    }

    private static String releasePageUrl(Map<String, Object> release) throws IOException {
        String releaseUrl = requiredString(release, "html_url");
        URI uri;
        try {
            uri = URI.create(releaseUrl);
        } catch (IllegalArgumentException exception) {
            throw new IOException("The GitHub release page URL is invalid.", exception);
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())
                || !"github.com".equalsIgnoreCase(uri.getHost())
                || uri.getUserInfo() != null) {
            throw new IOException("The GitHub release page URL is not a trusted GitHub HTTPS URL.");
        }
        return releaseUrl;
    }

    private static void validateJarAsset(Object assetsValue) throws IOException {
        if (!(assetsValue instanceof List)) {
            throw new IOException("The latest GitHub release does not include assets.");
        }
        for (Object assetValue : (List<?>) assetsValue) {
            if (!(assetValue instanceof Map)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> asset = (Map<String, Object>) assetValue;
            Object name = asset.get("name");
            if (!(name instanceof String) || !((String) name).toLowerCase(Locale.ROOT).endsWith(".jar")) continue;
            String downloadUrl = requiredString(asset, "browser_download_url");
            URI uri;
            try {
                uri = URI.create(downloadUrl);
            } catch (IllegalArgumentException exception) {
                throw new IOException("The release asset URL is invalid.", exception);
            }
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || !"github.com".equalsIgnoreCase(uri.getHost())
                    || uri.getUserInfo() != null) {
                throw new IOException("The release asset URL is not a trusted GitHub HTTPS URL.");
            }
            return;
        }
        throw new IOException("The latest GitHub release does not include a JAR asset.");
    }

    private static String requiredString(Map<String, Object> values, String key) throws IOException {
        Object value = values.get(key);
        if (!(value instanceof String) || ((String) value).trim().isEmpty()) {
            throw new IOException("GitHub release response is missing " + key + ".");
        }
        return ((String) value).trim();
    }
}
