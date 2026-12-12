package ar.joaquin.aavso.vsp;

import java.util.LinkedHashMap;
import java.util.Map;

final class VspStar {
    final String name;
    final String auid;
    final String label;
    final double raDegrees;
    final double decDegrees;
    final double magnitude;
    final boolean target;
    final Map<String, Double> bandMagnitudes = new LinkedHashMap<>();
    final Map<String, Double> bandErrors = new LinkedHashMap<>();
    boolean selected = true;
    boolean control;
    String comment;

    VspStar(String name, String auid, String label, double raDegrees, double decDegrees,
            double magnitude, boolean target, String comment) {
        this.name = name;
        this.auid = auid;
        this.label = label;
        this.raDegrees = raDegrees;
        this.decDegrees = decDegrees;
        this.magnitude = magnitude;
        this.target = target;
        this.comment = comment == null ? "" : comment;
    }

    double magnitudeForBand(String band) {
        Double value = findBandMagnitude(band);
        if (value != null) return value;
        if ("B-V".equalsIgnoreCase(band)) {
            Double b = findBandMagnitude("B");
            Double v = findBandMagnitude("V");
            if (b != null && v != null) return b - v;
        }
        return Double.NaN;
    }

    double errorForBand(String band) {
        for (Map.Entry<String, Double> entry : bandErrors.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(band)) return entry.getValue();
        }
        return Double.NaN;
    }

    private Double findBandMagnitude(String band) {
        for (Map.Entry<String, Double> entry : bandMagnitudes.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(band)) return entry.getValue();
        }
        return null;
    }

    String displayLabel(int index) {
        if (target) return "T1";
        return label.isEmpty() ? Integer.toString(index) : label;
    }
}
