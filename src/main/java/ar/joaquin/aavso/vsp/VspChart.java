package ar.joaquin.aavso.vsp;

import java.util.ArrayList;
import java.util.List;

final class VspChart {
    final String chartId;
    final String imageUri;
    final List<VspStar> stars;

    VspChart(String chartId, String imageUri, List<VspStar> stars) {
        this.chartId = chartId == null ? "" : chartId.trim();
        this.imageUri = imageUri == null ? "" : imageUri.trim();
        this.stars = new ArrayList<>(stars);
    }

    boolean hasTarget() {
        for (VspStar star : stars) {
            if (star.target) return true;
        }
        return false;
    }
}
