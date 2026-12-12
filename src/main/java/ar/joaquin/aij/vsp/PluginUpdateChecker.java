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
        final String downloadUrl;

        private Result(Status status, String downloadUrl) {
            this.status = status;
            this.downloadUrl = downloadUrl;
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
                throw new IOException("GitHub API returned HTTP " + status);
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
            throw new IOException("GitHub API returned HTTP " + status);
        }

        Object parsed = VspApiClient.parseJson(body);
        if (!(parsed instanceof Map)) throw new IOException("GitHub release response is not a JSON object.");
        @SuppressWarnings("unchecked")
        Map<String, Object> release = (Map<String, Object>) parsed;
        String tagName = requiredString(release, "tag_name");
        if (compareVersions(tagName, currentVersion) <= 0) {
            return new Result(Status.CURRENT, null);
        }
        return new Result(Status.UPDATE_AVAILABLE, jarDownloadUrl(release.get("assets")));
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

    private static String jarDownloadUrl(Object assetsValue) throws IOException {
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
            return downloadUrl;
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
