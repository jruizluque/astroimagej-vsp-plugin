package ar.joaquin.aij.vsp;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class VspApiClient {
    private static final String ENDPOINT = "https://apps.aavso.org/vsp/api/chart/";

    static final class ChartOptions {
        final int resolution;
        final String title;
        final String comment;
        final String north;
        final String east;
        final String other;
        final boolean dss;
        final boolean lines;
        final String special;

        ChartOptions(int resolution, String title, String comment, String north, String east, String other,
                     boolean dss, boolean lines, String special) {
            this.resolution = resolution;
            this.title = title;
            this.comment = comment;
            this.north = north;
            this.east = east;
            this.other = other;
            this.dss = dss;
            this.lines = lines;
            this.special = special;
        }

        static ChartOptions defaults() {
            return new ChartOptions(150, "", "", "up", "right", "", false, false, "");
        }
    }

    VspChart queryByName(String starName, double fov, double magnitudeLimit) throws IOException {
        return queryByName(starName, fov, magnitudeLimit, PluginLanguage.DEFAULT);
    }

    VspChart queryByName(String starName, double fov, double magnitudeLimit,
                         PluginLanguage language) throws IOException {
        return queryByName(starName, fov, magnitudeLimit, ChartOptions.defaults(), language);
    }

    VspChart queryByName(String starName, double fov, double magnitudeLimit,
                         ChartOptions options, PluginLanguage language) throws IOException {
        Map<String, Object> response = getChart(
                buildChartParameters("star=" + encode(starName) + "&fov=" + fov
                        + "&maglimit=" + magnitudeLimit, options), language);
        VspStar target = targetFromChart(response, targetNameFromChart(response, starName), language);
        return chartFromResponse(response, mergeTargetAndComparisons(target, parseComparisons(response)));
    }

    static Object parseJson(String json) throws IOException {
        return new JsonParser(json).parse();
    }

    VspChart queryByCoordinates(double raDegrees, double decDegrees, String targetName,
                                double fov, double magnitudeLimit) throws IOException {
        return queryByCoordinates(raDegrees, decDegrees, targetName, fov, magnitudeLimit,
                PluginLanguage.DEFAULT);
    }

    VspChart queryByCoordinates(double raDegrees, double decDegrees, String targetName,
                                double fov, double magnitudeLimit,
                                PluginLanguage language) throws IOException {
        return queryByCoordinates(raDegrees, decDegrees, targetName, fov, magnitudeLimit,
                ChartOptions.defaults(), language);
    }

    VspChart queryByCoordinates(double raDegrees, double decDegrees, String targetName,
                                double fov, double magnitudeLimit,
                                ChartOptions options, PluginLanguage language) throws IOException {
        Map<String, Object> field = getChart(
                buildChartParameters("ra=" + raDegrees + "&dec=" + decDegrees + "&fov=" + fov
                        + "&maglimit=" + magnitudeLimit, options),
                language);
        Map<String, Object> targetChart = getChart(
                buildChartParameters("star=" + encode(targetName) + "&fov=" + fov
                        + "&maglimit=" + magnitudeLimit, options),
                language);
        VspStar target = targetFromChart(targetChart, targetNameFromChart(targetChart, targetName), language);
        return chartFromResponse(field, mergeTargetAndComparisons(target, parseComparisons(field)));
    }

    VspChart queryByChartId(String chartId) throws IOException {
        return queryByChartId(chartId, PluginLanguage.DEFAULT);
    }

    VspChart queryByChartId(String chartId, PluginLanguage language) throws IOException {
        if (chartId == null || !chartId.matches("[A-Za-z0-9_-]+")) {
            throw new IOException(language.get("error.api.chart.id"));
        }
        Map<String, Object> response = getChartById(chartId, language);
        return chartFromChartIdResponse(response, chartId);
    }

    VspChart resolveChartIdTarget(VspChart chart, String targetName,
                                  PluginLanguage language) throws IOException {
        VspChart targetChart = queryByName(targetName, 30.0, 16.5, ChartOptions.defaults(), language);
        VspStar target = targetChart.stars.get(0);
        List<VspStar> comparisons = new ArrayList<>();
        for (VspStar star : chart.stars) {
            if (!star.target) comparisons.add(star);
        }
        return new VspChart(chart.chartId, chart.imageUri, mergeTargetAndComparisons(target, comparisons));
    }

    static VspChart chartFromChartIdResponse(Map<String, Object> response, String chartId)
            throws IOException {
        VspStar target = targetFromChartIfPresent(response,
                targetNameFromChart(response, "Chart " + chartId));
        List<VspStar> stars = parseComparisons(response);
        if (target != null) stars = mergeTargetAndComparisons(target, stars);
        return chartFromResponse(response, stars);
    }

    byte[] downloadImage(String imageUri) throws IOException {
        return downloadImage(imageUri, PluginLanguage.DEFAULT);
    }

    byte[] downloadImage(String imageUri, PluginLanguage language) throws IOException {
        URL url = new URL(imageUri);
        if (!"https".equalsIgnoreCase(url.getProtocol()) || url.getHost().isEmpty()) {
            throw new IOException(language.get("error.api.image.url"));
        }
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(20000);
        connection.setRequestProperty("Accept", "image/png");
        connection.setRequestProperty("User-Agent", "AstroImageJ-AAVSO-VSP/1.0");
        try {
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) {
                String body = readFully(connection.getErrorStream());
                throw new IOException(language.get("error.api.image.download", status, body));
            }
            byte[] image = readFullyBytes(connection.getInputStream());
            byte[] pngSignature = {(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a};
            if (image.length < pngSignature.length) {
                throw new IOException(language.get("error.api.image.empty"));
            }
            for (int i = 0; i < pngSignature.length; i++) {
                if (image[i] != pngSignature[i]) {
                    throw new IOException(language.get("error.api.image.png"));
                }
            }
            return image;
        } finally {
            connection.disconnect();
        }
    }

    static String buildChartParameters(String requiredParameters, ChartOptions options) {
        StringBuilder parameters = new StringBuilder(requiredParameters);
        if (options.resolution > 0) {
            parameters.append("&resolution=").append(options.resolution);
        }
        appendOptionalParameter(parameters, "title", options.title);
        appendOptionalParameter(parameters, "comment", options.comment);
        parameters.append("&north=").append(options.north == null ? "up" : encodeUnchecked(options.north));
        parameters.append("&east=").append(options.east == null ? "right" : encodeUnchecked(options.east));
        String other = options.other == null || "none".equalsIgnoreCase(options.other.trim())
                ? "" : options.other.trim();
        parameters.append("&other=").append(encodeUnchecked(other));
        if (options.dss) parameters.append("&dss=on");
        if (options.lines) parameters.append("&lines=True");
        if (options.special != null && !options.special.trim().isEmpty()
                && !"normal".equalsIgnoreCase(options.special.trim())) {
            parameters.append("&special=").append(encodeUnchecked(options.special.trim()));
        }
        return parameters.toString();
    }

    private static void appendOptionalParameter(StringBuilder parameters, String name, String value) {
        if (value != null && !value.trim().isEmpty()) {
            parameters.append('&').append(name).append('=').append(encodeUnchecked(value.trim()));
        }
    }

    private static String encodeUnchecked(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (IOException exception) {
            return value;
        }
    }

    private Map<String, Object> getChart(String parameters, PluginLanguage language) throws IOException {
        return getChart(new URL(ENDPOINT + "?" + parameters + "&format=json"), language);
    }

    private Map<String, Object> getChartById(String chartId, PluginLanguage language) throws IOException {
        return getChart(new URL(ENDPOINT + encode(chartId).replace("+", "%20") + "/?format=json"), language);
    }

    private Map<String, Object> getChart(URL url, PluginLanguage language) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(20000);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", "AstroImageJ-AAVSO-VSP/1.0");
        try {
            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 300
                    ? connection.getInputStream() : connection.getErrorStream();
            String body = readFully(stream);
            if (status < 200 || status >= 300) {
                throw new IOException(language.get("error.api.http", status, body));
            }
            Object parsed;
            try {
                parsed = parseJson(body);
            } catch (IOException exception) {
                throw new IOException(language.get("error.api.json"), exception);
            }
            if (!(parsed instanceof Map)) {
                throw new IOException(language.get("error.api.json.object"));
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> result = (Map<String, Object>) parsed;
            Object error = result.get("error");
            if (error == null) error = result.get("detail");
            if (error != null) {
                throw new IOException(language.get("error.api.response", error));
            }
            return result;
        } finally {
            connection.disconnect();
        }
    }

    private static String readFully(InputStream stream) throws IOException {
        if (stream == null) return "";
        return new String(readFullyBytes(stream), StandardCharsets.UTF_8);
    }

    private static byte[] readFullyBytes(InputStream stream) throws IOException {
        if (stream == null) return new byte[0];
        try (InputStream input = stream; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            return output.toByteArray();
        }
    }

    private static String encode(String value) throws IOException {
        return URLEncoder.encode(value, "UTF-8");
    }

    private static VspStar targetFromChart(Map<String, Object> chart, String targetName,
                                           PluginLanguage language) throws IOException {
        VspStar target = targetFromChartIfPresent(chart, targetName);
        if (target == null) {
            throw new IOException(language.get("error.api.target", targetName));
        }
        return target;
    }

    private static VspStar targetFromChartIfPresent(Map<String, Object> chart, String targetName) {
        double ra = readCoordinate(chart.get("ra"), true);
        double dec = readCoordinate(chart.get("dec"), false);
        String auid = stringValue(chart.get("auid"));
        if (!Double.isFinite(ra) || ra < 0.0 || ra >= 360.0 || !Double.isFinite(dec)
                || dec < -90.0 || dec > 90.0 || auid.isEmpty()) return null;
        return new VspStar(targetName, auid, "T1", ra, dec, Double.NaN, true, "");
    }

    private static String targetNameFromChart(Map<String, Object> chart, String fallback) {
        String targetName = stringValue(chart.get("star"));
        return targetName.isEmpty() ? fallback : targetName;
    }

    static VspChart chartFromResponse(Map<?, ?> response, List<VspStar> stars) {
        return new VspChart(stringValue(response.get("chartid")),
                stringValue(response.get("image_uri")), stars);
    }

    private static List<VspStar> parseComparisons(Map<String, Object> chart) throws IOException {
        List<VspStar> stars = new ArrayList<>();
        Object rawPhotometry = chart.get("photometry");
        if (!(rawPhotometry instanceof List)) return stars;
        for (Object item : (List<?>) rawPhotometry) {
            if (!(item instanceof Map)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> entry = (Map<String, Object>) item;
            double ra = readCoordinate(entry.get("ra"), true);
            double dec = readCoordinate(entry.get("dec"), false);
            if (!Double.isFinite(ra) || ra < 0.0 || ra >= 360.0
                    || !Double.isFinite(dec) || dec < -90.0 || dec > 90.0) continue;
            String auid = stringValue(entry.get("auid"));
            String label = stringValue(entry.get("label"));
            String comment = stringValue(entry.get("comments"));
            Map<String, Double> bandMagnitudes = parseBandMagnitudes(entry.get("bands"));
            double magnitude = magnitudeFromBands(bandMagnitudes);
            VspStar star = new VspStar(auid, auid, label, ra, dec, magnitude, false, comment);
            star.bandMagnitudes.putAll(bandMagnitudes);
            star.bandErrors.putAll(parseBandErrors(entry.get("bands")));
            stars.add(star);
        }
        return stars;
    }

    static Map<String, Double> parseBandMagnitudes(Object rawBands) {
        return parseBandValues(rawBands, "mag");
    }

    static Map<String, Double> parseBandErrors(Object rawBands) {
        return parseBandValues(rawBands, "error");
    }

    private static Map<String, Double> parseBandValues(Object rawBands, String valueKey) {
        Map<String, Double> magnitudes = new LinkedHashMap<>();
        if (!(rawBands instanceof List)) return magnitudes;
        for (Object item : (List<?>) rawBands) {
            if (!(item instanceof Map)) continue;
            Map<?, ?> band = (Map<?, ?>) item;
            String name = stringValue(band.get("band"));
            double value = numberValue(band.get(valueKey));
            if (!name.isEmpty() && Double.isFinite(value)) magnitudes.put(name, value);
        }
        return magnitudes;
    }

    private static double magnitudeFromBands(Map<String, Double> magnitudes) {
        for (Map.Entry<String, Double> entry : magnitudes.entrySet()) {
            if ("V".equalsIgnoreCase(entry.getKey())) return entry.getValue();
        }
        if (magnitudes.isEmpty()) return Double.NaN;
        return magnitudes.values().iterator().next();
    }

    static List<VspStar> mergeTargetAndComparisons(VspStar target, List<VspStar> comparisons) {
        List<VspStar> result = new ArrayList<>();
        result.add(target);
        for (VspStar comparison : comparisons) {
            if (sameStar(target, comparison)) {
                target.bandMagnitudes.putAll(comparison.bandMagnitudes);
                target.bandErrors.putAll(comparison.bandErrors);
                continue;
            }
            result.add(comparison);
        }
        return result;
    }

    private static boolean sameStar(VspStar first, VspStar second) {
        if (!first.auid.isEmpty() && first.auid.equalsIgnoreCase(second.auid)) return true;
        double raDifference = Math.abs(first.raDegrees - second.raDegrees);
        raDifference = Math.min(raDifference, 360.0 - raDifference)
                * Math.cos(Math.toRadians((first.decDegrees + second.decDegrees) / 2.0));
        double decDifference = first.decDegrees - second.decDegrees;
        return Math.hypot(raDifference, decDifference) < 2.0 / 3600.0;
    }

    static double readCoordinate(Object value, boolean rightAscension) {
        if (value instanceof Number) return ((Number) value).doubleValue();
        if (value == null) return Double.NaN;
        String text = value.toString().trim();
        if (text.isEmpty()) return Double.NaN;
        if (text.indexOf(':') < 0 && text.indexOf(' ') < 0) {
            try {
                return Double.parseDouble(text);
            } catch (NumberFormatException ignored) {
                return Double.NaN;
            }
        }
        try {
            String normalized = text.replace(':', ' ').trim();
            String[] parts = normalized.split("\\s+");
            if (parts.length > 3) return Double.NaN;
            double first = Double.parseDouble(parts[0]);
            double minutes = parts.length > 1 ? Double.parseDouble(parts[1]) : 0.0;
            double seconds = parts.length > 2 ? Double.parseDouble(parts[2]) : 0.0;
            if (minutes < 0.0 || minutes >= 60.0 || seconds < 0.0 || seconds >= 60.0) return Double.NaN;
            double absoluteFirst = Math.abs(first);
            if (rightAscension && (absoluteFirst > 24.0 || (absoluteFirst == 24.0
                    && (minutes != 0.0 || seconds != 0.0)))) return Double.NaN;
            if (!rightAscension && (absoluteFirst > 90.0 || (absoluteFirst == 90.0
                    && (minutes != 0.0 || seconds != 0.0)))) return Double.NaN;
            double sign = first < 0.0 || text.startsWith("-") ? -1.0 : 1.0;
            double result = sign * (Math.abs(first) + minutes / 60.0 + seconds / 3600.0);
            return rightAscension ? result * 15.0 : result;
        } catch (NumberFormatException | IndexOutOfBoundsException ignored) {
            return Double.NaN;
        }
    }

    private static double numberValue(Object value) {
        if (value instanceof Number) return ((Number) value).doubleValue();
        if (value == null) return Double.NaN;
        try {
            return Double.parseDouble(value.toString());
        } catch (NumberFormatException ignored) {
            return Double.NaN;
        }
    }

    private static String stringValue(Object value) {
        if (value == null) return "";
        if (value instanceof Number) {
            double number = ((Number) value).doubleValue();
            if (Double.isFinite(number) && number == Math.rint(number)
                    && Math.abs(number) < Long.MAX_VALUE) return Long.toString((long) number);
        }
        return value.toString().trim();
    }

    private static final class JsonParser {
        private final String input;
        private int position;

        JsonParser(String input) {
            this.input = input;
        }

        Object parse() throws IOException {
            Object value = readValue();
            skipWhitespace();
            if (position != input.length()) throw error("Contenido extra después del JSON");
            return value;
        }

        private Object readValue() throws IOException {
            skipWhitespace();
            if (position >= input.length()) throw error("JSON incompleto");
            char current = input.charAt(position);
            if (current == '{') return readObject();
            if (current == '[') return readArray();
            if (current == '"') return readString();
            if (current == 't') return readLiteral("true", Boolean.TRUE);
            if (current == 'f') return readLiteral("false", Boolean.FALSE);
            if (current == 'n') return readLiteral("null", null);
            return readNumber();
        }

        private Map<String, Object> readObject() throws IOException {
            Map<String, Object> result = new LinkedHashMap<>();
            position++;
            skipWhitespace();
            if (take('}')) return result;
            while (true) {
                skipWhitespace();
                if (position >= input.length() || input.charAt(position) != '"') throw error("Se esperaba una clave");
                String key = readString();
                skipWhitespace();
                if (!take(':')) throw error("Se esperaba ':'");
                result.put(key, readValue());
                skipWhitespace();
                if (take('}')) return result;
                if (!take(',')) throw error("Se esperaba ',' o '}'");
            }
        }

        private List<Object> readArray() throws IOException {
            List<Object> result = new ArrayList<>();
            position++;
            skipWhitespace();
            if (take(']')) return result;
            while (true) {
                result.add(readValue());
                skipWhitespace();
                if (take(']')) return result;
                if (!take(',')) throw error("Se esperaba ',' o ']'");
            }
        }

        private String readString() throws IOException {
            position++;
            StringBuilder result = new StringBuilder();
            while (position < input.length()) {
                char current = input.charAt(position++);
                if (current == '"') return result.toString();
                if (current != '\\') {
                    if (current < 0x20) throw error("Carácter de control no escapado");
                    result.append(current);
                    continue;
                }
                if (position >= input.length()) throw error("Escape incompleto");
                char escaped = input.charAt(position++);
                switch (escaped) {
                    case '"': case '\\': case '/': result.append(escaped); break;
                    case 'b': result.append('\b'); break;
                    case 'f': result.append('\f'); break;
                    case 'n': result.append('\n'); break;
                    case 'r': result.append('\r'); break;
                    case 't': result.append('\t'); break;
                    case 'u':
                        if (position + 4 > input.length()) throw error("Escape Unicode incompleto");
                        try {
                            result.append((char) Integer.parseInt(input.substring(position, position + 4), 16));
                        } catch (NumberFormatException exception) {
                            throw error("Escape Unicode inválido");
                        }
                        position += 4;
                        break;
                    default: throw error("Escape inválido");
                }
            }
            throw error("Cadena sin cerrar");
        }

        private Object readNumber() throws IOException {
            int start = position;
            if (take('-')) { }
            while (position < input.length() && Character.isDigit(input.charAt(position))) position++;
            if (take('.')) while (position < input.length() && Character.isDigit(input.charAt(position))) position++;
            if (position < input.length() && (input.charAt(position) == 'e' || input.charAt(position) == 'E')) {
                position++;
                if (position < input.length() && (input.charAt(position) == '+' || input.charAt(position) == '-')) position++;
                while (position < input.length() && Character.isDigit(input.charAt(position))) position++;
            }
            if (start == position) throw error("Valor JSON inválido");
            try {
                return Double.valueOf(input.substring(start, position));
            } catch (NumberFormatException exception) {
                throw error("Número JSON inválido");
            }
        }

        private Object readLiteral(String literal, Object value) throws IOException {
            if (!input.startsWith(literal, position)) throw error("Valor JSON inválido");
            position += literal.length();
            return value;
        }

        private boolean take(char expected) {
            if (position < input.length() && input.charAt(position) == expected) {
                position++;
                return true;
            }
            return false;
        }

        private void skipWhitespace() {
            while (position < input.length() && Character.isWhitespace(input.charAt(position))) position++;
        }

        private IOException error(String message) {
            return new IOException(message + " (posición " + position + ")");
        }
    }
}
