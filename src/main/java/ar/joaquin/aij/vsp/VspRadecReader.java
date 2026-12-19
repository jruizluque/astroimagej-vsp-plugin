package ar.joaquin.aij.vsp;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class VspRadecReader {
    private static final String GENERATED_MARKER = "# AAVSO VSP - generated for AstroImageJ";

    private VspRadecReader() {
    }

    static VspChart read(Path path) throws IOException {
        return read(path, PluginLanguage.DEFAULT);
    }

    static VspChart read(Path path, PluginLanguage language) throws IOException {
        if (path == null || !Files.isRegularFile(path)) {
            throw new IOException(language.get("error.radec.file.not.found"));
        }
        String contents = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
        return parse(contents, fileBaseName(path), language);
    }

    static void validatePluginGenerated(Path path, PluginLanguage language) throws IOException {
        if (path == null || !Files.isRegularFile(path)) {
            throw new IOException(language.get("error.radec.file.not.found"));
        }
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            if (isPluginMarker(reader.readLine()) || isPluginMarker(reader.readLine())) return;
        }
        throw new IOException(language.get("error.radec.not.plugin.generated"));
    }

    static VspChart parse(String contents) throws IOException {
        return parse(contents, "", PluginLanguage.DEFAULT);
    }

    static VspChart parse(String contents, String fallbackStarName) throws IOException {
        return parse(contents, fallbackStarName, PluginLanguage.DEFAULT);
    }

    private static VspChart parse(String contents, String fallbackStarName,
                                  PluginLanguage language) throws IOException {
        if (contents == null) {
            throw new IOException(language.get("error.radec.empty"));
        }
        if (contents.trim().isEmpty()) {
            throw new IOException(language.get("error.radec.empty"));
        }
        String[] headerLines = contents.split("\\r?\\n", 3);
        if (!isPluginMarker(headerLines[0])
                && (headerLines.length < 2 || !isPluginMarker(headerLines[1]))) {
            throw new IOException(language.get("error.radec.not.plugin.generated"));
        }
        List<VspStar> stars = new ArrayList<>();
        String chartId = "";
        String imageUri = "";
        String targetName = "";
        String auid = "";
        String label = "";
        String comment = "";
        double bvIndex = Double.NaN;
        Map<String, Double> bandMagnitudes = new LinkedHashMap<>();
        Map<String, Double> bandErrors = new LinkedHashMap<>();
        boolean excluded = false;
        boolean control = false;
        String[] lines = contents.split("\\r?\\n");

        for (int lineNumber = 0; lineNumber < lines.length; lineNumber++) {
            String line = lines[lineNumber].trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("# Chart ID:")) {
                chartId = line.substring("# Chart ID:".length()).trim();
                continue;
            }
            if (line.startsWith("# Plot URL:")) {
                imageUri = line.substring("# Plot URL:".length()).trim();
                continue;
            }
            if (line.startsWith("# Target name:")) {
                targetName = line.substring("# Target name:".length()).trim();
                continue;
            }
            if (line.startsWith("# AUID:")) {
                String metadata = line.substring("# AUID:".length()).trim();
                int labelSeparator = metadata.indexOf("| Label:");
                if (labelSeparator >= 0) {
                    auid = metadata.substring(0, labelSeparator).trim();
                    label = metadata.substring(labelSeparator + "| Label:".length()).trim();
                } else {
                    auid = metadata;
                    label = "";
                }
                comment = "";
                excluded = false;
                control = false;
                bvIndex = Double.NaN;
                bandMagnitudes.clear();
                bandErrors.clear();
                continue;
            }
            if (line.startsWith("# Band:")) {
                readBand(line.substring("# Band:".length()).trim(), bandMagnitudes, bandErrors);
                continue;
            }
            if (line.startsWith("# B-V:")) {
                bvIndex = readIndex(line.substring("# B-V:".length()).trim());
                continue;
            }
            if (line.startsWith("# CONTROL ")) {
                control = true;
                continue;
            }
            if (line.startsWith("# EXCLUDED ") || line.startsWith("# EXCLUIDA ")) {
                excluded = true;
                int commentStart = line.indexOf(": ");
                if (commentStart >= 0) comment = line.substring(commentStart + 2).trim();
                continue;
            }
            if (line.startsWith("# Comment:")) {
                comment = line.substring("# Comment:".length()).trim();
                continue;
            }
            if (line.startsWith("# Comentario:")) {
                comment = line.substring("# Comentario:".length()).trim();
                continue;
            }
            if (line.startsWith("# T1 ") || line.startsWith("# Comparison ")
                    || line.startsWith("# Comparacion ")) {
                int commentStart = line.indexOf(": ");
                if (commentStart >= 0) {
                    if (auid.isEmpty()) {
                        String identity = line.substring(2, commentStart).trim();
                        int separator = identity.indexOf(' ');
                        auid = separator < 0 ? "" : identity.substring(separator + 1).trim();
                    }
                    comment = line.substring(commentStart + 2).trim();
                }
                continue;
            }

            boolean commented = line.startsWith("#");
            String record = commented ? line.substring(1).trim() : line;
            String[] fields = record.split(",", -1);
            if (fields.length < 2) continue;
            double ra = VspApiClient.readCoordinate(fields[0].trim(), true);
            double dec = VspApiClient.readCoordinate(fields[1].trim(), false);
            if (!Double.isFinite(ra) || !Double.isFinite(dec)) continue;
            if (ra < 0 || ra >= 360 || dec < -90 || dec > 90) {
                throw new IOException(language.get("error.radec.coordinates.range", lineNumber + 1));
            }

            boolean target = fields.length > 2
                    ? "0".equals(fields[2].trim()) : stars.isEmpty();
            if ("T1".equalsIgnoreCase(label)) target = true;
            if (control) target = false;
            if (!commented && excluded && auid.isEmpty()) comment = "";
            double magnitude = readMagnitude(fields);
            String displayLabel = label.isEmpty() ? (target ? "T1" : "") : label;
            String name = !auid.isEmpty() ? auid : displayLabel;
            if (target) {
                if (!targetName.isEmpty()) {
                    name = targetName;
                } else if (fallbackStarName != null && !fallbackStarName.trim().isEmpty()) {
                    name = stripChartId(fallbackStarName.trim(), chartId);
                }
            }
            VspStar star = new VspStar(name, auid, displayLabel, ra, dec, magnitude, target, comment);
            star.selected = target || !commented;
            star.control = control && !target;
            if (Double.isFinite(magnitude)) star.bandMagnitudes.put("V", magnitude);
            star.bandMagnitudes.putAll(bandMagnitudes);
            star.bandErrors.putAll(bandErrors);
            if (Double.isFinite(bvIndex)) star.bandMagnitudes.put("B-V", bvIndex);
            stars.add(star);

            auid = "";
            label = "";
            comment = "";
            excluded = false;
            control = false;
            bvIndex = Double.NaN;
            bandMagnitudes = new LinkedHashMap<>();
            bandErrors = new LinkedHashMap<>();
        }

        if (stars.isEmpty()) {
            throw new IOException(language.get("error.radec.no.coordinates"));
        }
        return new VspChart(chartId, imageUri, stars);
    }

    private static boolean isPluginMarker(String line) {
        if (line == null) return false;
        String normalized = line.trim();
        if (normalized.startsWith("\uFEFF")) normalized = normalized.substring(1).trim();
        return GENERATED_MARKER.equals(normalized);
    }

    private static String fileBaseName(Path path) {
        String fileName = path.getFileName().toString();
        int extension = fileName.lastIndexOf('.');
        return extension > 0 ? fileName.substring(0, extension) : fileName;
    }

    private static String stripChartId(String fileBaseName, String chartId) {
        String suffix = chartId.isEmpty() ? "_sin-chart-id" : "_" + chartId;
        if (fileBaseName.endsWith(suffix)) {
            return fileBaseName.substring(0, fileBaseName.length() - suffix.length());
        }
        return fileBaseName;
    }

    private static double readMagnitude(String[] fields) {
        if (fields.length <= 4) return Double.NaN;
        try {
            double value = Double.parseDouble(fields[4].trim());
            return Double.isFinite(value) && value != 99.999 ? value : Double.NaN;
        } catch (NumberFormatException exception) {
            return Double.NaN;
        }
    }

    private static double readIndex(String value) {
        try {
            double index = Double.parseDouble(value);
            return Double.isFinite(index) ? index : Double.NaN;
        } catch (NumberFormatException exception) {
            return Double.NaN;
        }
    }

    private static void readBand(String value, Map<String, Double> magnitudes,
                                 Map<String, Double> errors) {
        String[] parts = value.split("\\|", -1);
        String band = parts[0].trim();
        if (band.isEmpty()) return;
        if (parts.length > 1) {
            double magnitude = readIndex(removePrefix(parts[1].trim(), "Mag:"));
            if (Double.isFinite(magnitude)) magnitudes.put(band, magnitude);
        }
        if (parts.length > 2) {
            double error = readIndex(removePrefix(parts[2].trim(), "Error:"));
            if (Double.isFinite(error)) errors.put(band, error);
        }
    }

    private static String removePrefix(String value, String prefix) {
        return value.startsWith(prefix) ? value.substring(prefix.length()).trim() : value;
    }
}
