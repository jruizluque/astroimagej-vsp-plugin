package ar.joaquin.aij.vsp;

import java.util.List;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

final class RadecFileWriter {
    private RadecFileWriter() {
    }

    static String create(List<VspStar> stars) {
        return create(stars, "", "", "V");
    }

    static String create(List<VspStar> stars, String chartId) {
        return create(stars, chartId, "", "V");
    }

    static String create(List<VspStar> stars, String chartId, String imageUri) {
        return create(stars, chartId, imageUri, "V");
    }

    static String create(List<VspStar> stars, String chartId, String imageUri, String magnitudeBand) {
        String selectedBand = magnitudeBand == null ? "" : magnitudeBand.trim();
        StringBuilder output = new StringBuilder();
        output.append("# AAVSO VSP - generated for AstroImageJ\n");
        if (chartId != null && !chartId.trim().isEmpty()) {
            output.append("# Chart ID: ").append(singleLine(chartId)).append('\n');
        }
        if (imageUri != null && !imageUri.trim().isEmpty()) {
            output.append("# Plot URL: ").append(singleLine(imageUri)).append('\n');
        }
        for (VspStar star : stars) {
            if (star.target && !star.name.trim().isEmpty()) {
                output.append("# Target name: ").append(singleLine(star.name)).append('\n');
                break;
            }
        }
        output.append("# T1 is the target; active comparisons are imported as apertures.\n");
        output.append("# Magnitude filter: ")
                .append(selectedBand.isEmpty() ? "none" : singleLine(selectedBand)).append('\n');
        output.append("# Format: RA(h:m:s),Dec(d:m:s),comparison(0/1),centroid(0/1)[,magnitude]\n");
        for (int i = 0; i < stars.size(); i++) {
            VspStar star = stars.get(i);
            String label = star.displayLabel(i + 1);
            String identity = star.auid.isEmpty() ? label : star.auid;
            String comment = singleLine(star.comment);
            output.append("# AUID: ").append(singleLine(star.auid))
                    .append(" | Label: ").append(singleLine(label)).append('\n');
            Set<String> bands = new LinkedHashSet<>(star.bandMagnitudes.keySet());
            bands.addAll(star.bandErrors.keySet());
            if (Double.isFinite(star.magnitude) && !containsBand(bands, "V")) bands.add("V");
            for (String band : bands) {
                if ("B-V".equalsIgnoreCase(band)) continue;
                double magnitude = star.magnitudeForBand(band);
                if ("V".equalsIgnoreCase(band) && !Double.isFinite(magnitude)) {
                    magnitude = star.magnitude;
                }
                double error = star.errorForBand(band);
                output.append("# Band: ").append(singleLine(band))
                        .append(" | Mag: ").append(formatOptionalValue(magnitude))
                        .append(" | Error: ").append(formatOptionalValue(error)).append('\n');
            }
            double bv = star.magnitudeForBand("B-V");
            if (Double.isFinite(bv)) {
                output.append("# B-V: ").append(formatIndex(bv)).append('\n');
            }
            if (star.control) {
                output.append("# CONTROL ").append(identity).append(" (").append(label).append(")\n");
            }
            if (!star.target && !star.selected) {
                output.append("# EXCLUDED ").append(identity).append(" (").append(label).append(")\n");
                if (!comment.isEmpty()) output.append("# Comment: ").append(comment).append('\n');
                output.append("# ").append(coordinateLine(star, selectedBand)).append('\n');
                continue;
            }
            if (!comment.isEmpty()) {
                output.append("# ").append(star.target ? "T1 " : "Comparison ")
                        .append(identity).append(": ").append(comment).append('\n');
            }
            output.append(coordinateLine(star, selectedBand)).append('\n');
        }
        return output.toString();
    }

    private static String coordinateLine(VspStar star, String magnitudeBand) {
        String coordinates = formatRa(star.raDegrees) + ','
                + formatDec(star.decDegrees) + ','
                + (star.target || star.control ? "0" : "1")
                + ",1";
        if (magnitudeBand.isEmpty()) return coordinates;
        double magnitude = star.magnitudeForBand(magnitudeBand);
        if ("V".equalsIgnoreCase(magnitudeBand) && !Double.isFinite(magnitude)) {
            magnitude = star.magnitude;
        }
        return coordinates + ',' + formatMagnitude(magnitude);
    }

    static String formatRa(double degrees) {
        long totalMilliseconds = Math.round((degrees / 15.0) * 3600000.0);
        totalMilliseconds = (totalMilliseconds % 86400000L + 86400000L) % 86400000L;
        int hours = (int) (totalMilliseconds / 3600000L);
        int minutes = (int) ((totalMilliseconds / 60000L) % 60L);
        double seconds = (totalMilliseconds % 60000L) / 1000.0;
        return String.format(Locale.US, "%02d:%02d:%06.3f", hours, minutes, seconds);
    }

    static String formatDec(double degrees) {
        boolean negative = Double.doubleToRawLongBits(degrees) < 0;
        String sign = negative ? "-" : "+";
        long totalMilliseconds = Math.round(Math.abs(degrees) * 3600000.0);
        int wholeDegrees = (int) (totalMilliseconds / 3600000L);
        int minutes = (int) ((totalMilliseconds / 60000L) % 60L);
        double seconds = (totalMilliseconds % 60000L) / 1000.0;
        return String.format(Locale.US, "%s%02d:%02d:%06.3f", sign, wholeDegrees, minutes, seconds);
    }

    private static String formatMagnitude(double magnitude) {
        if (!Double.isFinite(magnitude)) return "99.999";
        return String.format(Locale.US, "%.3f", magnitude);
    }

    private static String formatIndex(double value) {
        return String.format(Locale.US, "%.3f", value);
    }

    private static String formatOptionalValue(double value) {
        return Double.isFinite(value) ? String.format(Locale.US, "%.3f", value) : "";
    }

    private static boolean containsBand(Set<String> bands, String band) {
        for (String existing : bands) {
            if (existing.equalsIgnoreCase(band)) return true;
        }
        return false;
    }

    private static String singleLine(String value) {
        return value == null ? "" : value.replace('\n', ' ').replace('\r', ' ').trim();
    }

}
