package ar.joaquin.aij.vsp;

import org.junit.Test;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class VspApiClientTest {
    @Test
    public void buildsChartOptionsForNewCharts() {
        VspApiClient.ChartOptions options = new VspApiClient.ChartOptions(
                300, " My chart & title ", "Test comment: A+B", "down", "left",
                "all", true, true, "binoc");

        String parameters = VspApiClient.buildChartParameters(
                "star=SS+Cyg&fov=60&maglimit=14.5", options);

        assertTrue(parameters.contains("&resolution=300"));
        assertTrue(parameters.contains("&title=My+chart+%26+title"));
        assertTrue(parameters.contains("&comment=Test+comment%3A+A%2BB"));
        assertTrue(parameters.contains("&north=down"));
        assertTrue(parameters.contains("&east=left"));
        assertTrue(parameters.contains("&other=all"));
        assertTrue(parameters.contains("&dss=on"));
        assertTrue(parameters.contains("&lines=True"));
        assertTrue(parameters.contains("&special=binoc"));
    }

    @Test
    public void sendsBlankOtherOptionAndOmitsDisabledFlags() {
        VspApiClient.ChartOptions options = new VspApiClient.ChartOptions(
                150, " ", "", "up", "right", "", false, false, "");

        String parameters = VspApiClient.buildChartParameters(
                "star=SS+Cyg&fov=60&maglimit=14.5", options);

        assertTrue(parameters.contains("&other="));
        assertFalse(parameters.contains("&dss="));
        assertFalse(parameters.contains("&lines="));
        assertFalse(parameters.contains("&special="));
        assertFalse(parameters.contains("&title="));
        assertFalse(parameters.contains("&comment="));
        assertTrue(parameters.contains("&north=up"));
        assertTrue(parameters.contains("&east=right"));
    }

    @Test
    public void sendsAidForAidOtherVariablesOption() {
        VspApiClient.ChartOptions options = new VspApiClient.ChartOptions(
                150, "", "", "up", "right", "aid", false, false, "");

        String parameters = VspApiClient.buildChartParameters("star=SS+Cyg", options);

        assertTrue(parameters.contains("&other=aid"));
    }

    @Test
    public void loadsUtf8LanguageCatalogsAndFormatsMessages() {
        PluginLanguage spanish = PluginLanguage.forCode("es");

        assertEquals("Español", spanish.toString());
        assertEquals("Idioma", spanish.get("label.language"));
        assertEquals("Consulta de VSP completada: 3 estrellas. Chart ID: X123",
                spanish.get("status.query.complete", 3, "X123"));
        assertEquals("- v0.1.0 -", PluginLanguage.forCode("en").get("footer.version", "0.1.0"));
        assertEquals("Check for updates", PluginLanguage.forCode("en").get("updates.check"));
        assertEquals("- v0.1.0 -", spanish.get("footer.version", "0.1.0"));
        assertEquals("Buscar actualizaciones", spanish.get("updates.check"));
        assertTrue(PluginLanguage.available().contains(PluginLanguage.DEFAULT));
    }

    @Test
    public void detectsNewGitHubReleaseAndReturnsReleasePageUrl() throws IOException {
        String response = "{\"tag_name\":\"v0.1.1\","
                + "\"html_url\":\"https://github.com/jruizluque/astroimagej-vsp-plugin/releases/tag/v0.1.1\","
                + "\"assets\":["
                + "{\"name\":\"astroimagej_vsp_plugin-v0.1.1.jar\","
                + "\"browser_download_url\":\"https://github.com/jruizluque/"
                + "astroimagej-vsp-plugin/releases/download/v0.1.1/plugin.jar\"}]}";

        PluginUpdateChecker.Result result = PluginUpdateChecker.parseResponse(
                HttpURLConnection.HTTP_OK, response, "0.1.0");

        assertEquals(PluginUpdateChecker.Status.UPDATE_AVAILABLE, result.status);
        assertEquals("https://github.com/jruizluque/astroimagej-vsp-plugin/releases/tag/v0.1.1",
                result.releaseUrl);
    }

    @Test
    public void handlesMissingAndCurrentGitHubReleases() throws IOException {
        PluginUpdateChecker.Result missing = PluginUpdateChecker.parseResponse(
                HttpURLConnection.HTTP_NOT_FOUND, "", "0.1.0");
        PluginUpdateChecker.Result current = PluginUpdateChecker.parseResponse(
                HttpURLConnection.HTTP_OK, "{\"tag_name\":\"v0.1.0\"}", "0.1.0");

        assertEquals(PluginUpdateChecker.Status.NO_RELEASE, missing.status);
        assertEquals(PluginUpdateChecker.Status.CURRENT, current.status);
    }

    @Test
    public void identifiesGitHubApiRateLimitResponses() throws IOException {
        String response = "{\"message\":\"API rate limit exceeded for 181.44.118.83. "
                + "(Authenticated requests get a higher rate limit.)\","
                + "\"documentation_url\":\"https://docs.github.com/rest/overview/resources-in-the-rest-api#rate-limiting\"}";

        try {
            PluginUpdateChecker.parseResponse(
                    HttpURLConnection.HTTP_FORBIDDEN, response, "0.1.0");
        } catch (PluginUpdateChecker.RateLimitException exception) {
            return;
        }
        throw new AssertionError("Expected GitHub API rate limit response to be identified.");
    }

    @Test
    public void comparesReleaseVersionsNumerically() throws IOException {
        assertTrue(PluginUpdateChecker.compareVersions("v0.10.0", "0.9.9") > 0);
        assertTrue(PluginUpdateChecker.compareVersions("v1.0.0", "0.99.99") > 0);
        assertEquals(0, PluginUpdateChecker.compareVersions("v0.1.0", "0.1.0"));
    }

    @Test
    public void rejectsReleaseAssetsOutsideGitHub() throws IOException {
        String response = "{\"tag_name\":\"v0.1.1\","
                + "\"html_url\":\"https://github.com/jruizluque/astroimagej-vsp-plugin/releases/tag/v0.1.1\","
                + "\"assets\":["
                + "{\"name\":\"plugin.jar\",\"browser_download_url\":\"https://example.com/plugin.jar\"}]}";
        try {
            PluginUpdateChecker.parseResponse(HttpURLConnection.HTTP_OK, response, "0.1.0");
        } catch (IOException exception) {
            assertTrue(exception.getMessage().contains("trusted GitHub"));
            return;
        }
        throw new AssertionError("Expected untrusted download URL to be rejected.");
    }

    @Test
    public void rejectsReleasePagesOutsideGitHub() throws IOException {
        String response = "{\"tag_name\":\"v0.1.1\",\"html_url\":\"https://example.com/release\","
                + "\"assets\":[{\"name\":\"plugin.jar\","
                + "\"browser_download_url\":\"https://github.com/jruizluque/plugin.jar\"}]}";
        try {
            PluginUpdateChecker.parseResponse(HttpURLConnection.HTTP_OK, response, "0.1.0");
        } catch (IOException exception) {
            assertTrue(exception.getMessage().contains("trusted GitHub"));
            return;
        }
        throw new AssertionError("Expected untrusted release page URL to be rejected.");
    }

    @Test
    public void parsesSexagesimalCoordinatesIntoDegrees() {
        assertEquals(325.6575, VspApiClient.readCoordinate("21:42:37.8", true), 0.000001);
        assertEquals(325.6783333333, VspApiClient.readCoordinate("21:42:42.80", true), 0.000001);
        assertEquals(-44.0783333333, VspApiClient.readCoordinate("-44:04:42", false), 0.000001);
    }

    @Test
    public void parsesDecimalCoordinatesWithoutChangingUnits() {
        assertEquals(120.25, VspApiClient.readCoordinate("120.25", true), 0.0);
        assertEquals(-2.5, VspApiClient.readCoordinate("-2.5", false), 0.0);
    }

    @Test
    public void rejectsOutOfRangeSexagesimalCoordinates() {
        assertTrue(Double.isNaN(VspApiClient.readCoordinate("12:60:00", true)));
        assertTrue(Double.isNaN(VspApiClient.readCoordinate("-91:00:00", false)));
    }

    @Test
    public void writesIdentityForAllStarsAndKeepsExcludedCoordinatesCommented() {
        VspStar target = new VspStar("V123", "AUID-T", "T1", 15.0, -0.0, Double.NaN, true, "");
        VspStar included = new VspStar("AUID-C1", "AUID-C1", "42", 30.0, 10.0, 12.3, false, "nearby");
        VspStar excluded = new VspStar("AUID-C2", "AUID-C2", "43", 45.0, -10.0, 13.0, false, "blend");
        excluded.selected = false;

        String radec = RadecFileWriter.create(Arrays.asList(target, included, excluded));

        assertTrue(radec.startsWith("# AAVSO VSP - generated for AstroImageJ\n"));
        assertTrue(radec.contains("# AUID: AUID-T | Label: T1\n"));
        assertTrue(radec.contains("01:00:00.000,-00:00:00.000,0,1,99.999\n"));
        assertTrue(radec.contains("# AUID: AUID-C1 | Label: 42\n"));
        assertTrue(radec.contains("# Comparison AUID-C1: nearby\n"));
        assertTrue(radec.contains("02:00:00.000,+10:00:00.000,1,1,12.300\n"));
        assertTrue(radec.contains("# AUID: AUID-C2 | Label: 43\n"));
        assertTrue(radec.contains("# EXCLUDED AUID-C2 (43)\n"));
        assertTrue(radec.contains("# Comment: blend\n"));
        assertTrue(radec.contains("# 03:00:00.000,-10:00:00.000,1,1,13.000\n"));
    }

    @Test
    public void writesSelectedFilterMagnitudeInApertureLine() {
        VspStar comparison = new VspStar("AUID-C1", "AUID-C1", "42", 30.0, 10.0, 12.3, false, "");
        comparison.bandMagnitudes.put("V", 12.3);
        comparison.bandMagnitudes.put("B", 13.1);
        comparison.bandErrors.put("B", 0.03);

        String radec = RadecFileWriter.create(Arrays.asList(comparison), "X15223Z", "", "B");

        assertTrue(radec.contains("# Magnitude filter: B\n"));
        assertTrue(radec.contains("02:00:00.000,+10:00:00.000,1,1,13.100\n"));
    }

    @Test
    public void omitsMagnitudeFromRadecLineWhenNoFilterIsSelected() throws IOException {
        VspStar comparison = new VspStar("AUID-C1", "AUID-C1", "42", 30.0, 10.0, 12.3, false, "");
        comparison.bandMagnitudes.put("V", 12.3);

        String radec = RadecFileWriter.create(Arrays.asList(comparison), "X15223Z", "", "");

        assertTrue(radec.contains("# Magnitude filter: none\n"));
        assertTrue(radec.contains("02:00:00.000,+10:00:00.000,1,1\n"));
        assertTrue(Double.isNaN(VspRadecReader.parse(radec).stars.get(0).magnitude));
    }

    @Test
    public void suggestedRadecFilenameContainsSelectedFilterOrNoFilter() {
        assertEquals("V123_X15223Z_B",
                AavsoVspPlugin.appendRadecFilterSuffix("V123_X15223Z", "B", "no-filter"));
        assertEquals("V123_X15223Z_no-filter",
                AavsoVspPlugin.appendRadecFilterSuffix("V123_X15223Z", "", "no-filter"));
        assertEquals("V123_X15223Z_Clear",
                AavsoVspPlugin.appendRadecFilterSuffix("V123_X15223Z", "", "Clear"));
    }

    @Test
    public void findingChartFilenameIncludesFilterOnlyWhenRequested() {
        assertEquals("V123_X15223Z",
                AavsoVspPlugin.appendFindingChartFilterSuffix(
                        "V123_X15223Z", "B", "Clear", false));
        assertEquals("V123_X15223Z_B",
                AavsoVspPlugin.appendFindingChartFilterSuffix(
                        "V123_X15223Z", "B", "Clear", true));
        assertEquals("V123_X15223Z_Clear",
                AavsoVspPlugin.appendFindingChartFilterSuffix(
                        "V123_X15223Z", "", "Clear", true));
    }

    @Test
    public void selectsAvailableFilterFromRadecFilenameSuffix() {
        List<String> availableBands = Arrays.asList("B", "V", "Rc");

        assertEquals("Rc", AavsoVspPlugin.filterFromRadecFilename(
                "V123_X15223Z_rc.RADEC", availableBands));
        assertEquals("", AavsoVspPlugin.filterFromRadecFilename(
                "V123_X15223Z_no-filter.radec", availableBands));
        assertEquals("", AavsoVspPlugin.filterFromRadecFilename(
                "V123_X15223Z_Ic.radec", availableBands));
    }

    @Test
    public void wrapsRoundedRightAscensionAtTwentyFourHours() {
        assertEquals("00:00:00.000", RadecFileWriter.formatRa(359.999999));
    }

    @Test
    public void parsesNestedJsonAndEscapedText() throws IOException {
        Object parsed = VspApiClient.parseJson("{\"star\":\"A\\\"B\",\"photometry\":[{\"mag\":12.5},null]}");
        Map<?, ?> object = (Map<?, ?>) parsed;
        assertEquals("A\"B", object.get("star"));
        List<?> photometry = (List<?>) object.get("photometry");
        assertEquals(12.5, (Double) ((Map<?, ?>) photometry.get(0)).get("mag"), 0.0);
        assertEquals(null, photometry.get(1));
    }

    @Test
    public void preservesChartIdAndImageUriFromApiResponse() throws IOException {
        Map<?, ?> response = (Map<?, ?>) VspApiClient.parseJson(
                "{\"chartid\":\"X15223Z\",\"image_uri\":\"https://www.aavso.org/chart.png\"}");
        VspChart chart = VspApiClient.chartFromResponse(response,
                Arrays.asList(new VspStar("V123", "AUID-T", "T1", 15.0, -0.0,
                        Double.NaN, true, "")));

        assertEquals("X15223Z", chart.chartId);
        assertEquals("https://www.aavso.org/chart.png", chart.imageUri);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void keepsChartComparisonsWhenApiResponseDoesNotIdentifyTarget() throws IOException {
        Map<String, Object> response = (Map<String, Object>) VspApiClient.parseJson(
                "{\"chartid\":\"X43488DTJ\",\"image_uri\":\"https://www.aavso.org/chart.png\","
                        + "\"photometry\":[{\"ra\":\"12:00:00\",\"dec\":\"+20:00:00\","
                        + "\"auid\":\"AUID-C1\",\"label\":\"42\"}]}");

        VspChart chart = VspApiClient.chartFromChartIdResponse(response, "X43488DTJ");

        assertEquals("X43488DTJ", chart.chartId);
        assertEquals("https://www.aavso.org/chart.png", chart.imageUri);
        assertFalse(chart.hasTarget());
        assertEquals(1, chart.stars.size());
        assertEquals("AUID-C1", chart.stars.get(0).auid);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void keepsApiTargetWhenChartIdResponseIdentifiesIt() throws IOException {
        Map<String, Object> response = (Map<String, Object>) VspApiClient.parseJson(
                "{\"chartid\":\"X43488DTJ\",\"star\":\"V123\",\"auid\":\"AUID-T\","
                        + "\"ra\":\"12:00:00\",\"dec\":\"+20:00:00\"}");

        VspChart chart = VspApiClient.chartFromChartIdResponse(response, "X43488DTJ");

        assertTrue(chart.hasTarget());
        assertEquals("AUID-T", chart.stars.get(0).auid);
    }

    @Test
    public void parsesSelectedBandMagnitudes() throws IOException {
        List<?> rawBands = (List<?>) VspApiClient.parseJson(
                "[{\"band\":\"V\",\"mag\":12.4,\"error\":0.02},"
                        + "{\"band\":\"B\",\"mag\":13.1,\"error\":0.03},"
                        + "{\"band\":\"Rc\",\"mag\":11.8,\"error\":0.04}]");
        VspStar star = new VspStar("AUID-C1", "AUID-C1", "42", 30.0, 10.0, 12.4, false, "");
        star.bandMagnitudes.putAll(VspApiClient.parseBandMagnitudes(rawBands));
        star.bandErrors.putAll(VspApiClient.parseBandErrors(rawBands));

        assertEquals(12.4, star.magnitudeForBand("V"), 0.0);
        assertEquals(0.02, star.errorForBand("V"), 0.0);
        assertEquals(13.1, star.magnitudeForBand("B"), 0.0);
        assertEquals(0.03, star.errorForBand("B"), 0.0);
        assertEquals(0.7, star.magnitudeForBand("B-V"), 0.000001);
        assertEquals(11.8, star.magnitudeForBand("Rc"), 0.0);
    }

    @Test
    public void tableAssignsAijComparisonLabelsOnlyToSelectedStars() {
        VspStar target = new VspStar("V123", "AUID-T", "T1", 15.0, -0.0, Double.NaN, true, "");
        VspStar firstComparison = new VspStar("C1", "AUID-C1", "86", 30.0, 10.0, 12.4, false, "");
        firstComparison.bandMagnitudes.put("B", 13.1);
        firstComparison.bandMagnitudes.put("V", 12.4);
        firstComparison.bandErrors.put("B", 0.03);
        firstComparison.bandErrors.put("V", 0.02);
        VspStar excluded = new VspStar("C2", "AUID-C2", "96", 45.0, -10.0, 13.0, false, "");
        excluded.selected = false;
        VspStar nextComparison = new VspStar("C3", "AUID-C3", "98", 60.0, -5.0, 14.0, false, "");

        AavsoVspPlugin.StarTableModel table = new AavsoVspPlugin.StarTableModel(
                Arrays.asList(target, firstComparison, excluded, nextComparison), PluginLanguage.forCode("en"));

        assertEquals("Target", table.getValueAt(0, 2));
        assertEquals("V123", table.getValueAt(0, 4));
        assertEquals("T1", table.getValueAt(0, 3));
        assertEquals("C2", table.getValueAt(1, 3));
        assertEquals("-", table.getValueAt(2, 3));
        assertEquals("Unused", table.getValueAt(2, 2));
        assertEquals("C3", table.getValueAt(3, 3));
        table.setSelectedBand("V");
        assertEquals("0.020", table.getValueAt(1, 9));
        assertEquals("0.700", table.getValueAt(1, 10));
        table.setLanguage(PluginLanguage.forCode("es"));
        assertEquals("Tipo", table.getColumnName(2));
        assertEquals("Objetivo", table.getValueAt(0, 2));
        assertEquals("Sin usar", table.getValueAt(2, 2));
    }

    @Test
    public void selectsAndDeselectsAllComparisonStarsWithoutChangingTheTarget() {
        VspStar target = new VspStar("V123", "AUID-T", "T1", 15.0, 0.0, 12.0, true, "");
        VspStar control = new VspStar("C1", "AUID-C1", "86", 30.0, 10.0, 12.4, false, "");
        control.control = true;
        VspStar comparison = new VspStar("C2", "AUID-C2", "96", 45.0, -10.0, 13.0, false, "");
        comparison.selected = false;
        AavsoVspPlugin.StarTableModel table = new AavsoVspPlugin.StarTableModel(
                Arrays.asList(target, control, comparison), PluginLanguage.DEFAULT);

        assertTrue(table.hasComparisonStars());
        assertFalse(table.areAllComparisonsSelected());
        table.setAllComparisonsSelected(true);
        assertTrue(table.areAllComparisonsSelected());
        assertTrue(target.selected);
        assertTrue(control.selected);
        assertTrue(control.control);
        assertTrue(comparison.selected);

        table.setAllComparisonsSelected(false);
        assertFalse(table.areAllComparisonsSelected());
        assertTrue(target.selected);
        assertFalse(control.selected);
        assertFalse(control.control);
        assertFalse(comparison.selected);
    }

    @Test
    public void retainsPhotometryWhenTargetAlsoAppearsInChartBands() {
        VspStar target = new VspStar("V123", "AUID-T", "T1", 15.0, -0.0, Double.NaN, true, "");
        VspStar photometry = new VspStar("V123", "AUID-T", "1", 15.0, -0.0, 12.4, false, "");
        photometry.bandMagnitudes.put("V", 12.4);
        photometry.bandMagnitudes.put("B", 13.1);
        photometry.bandErrors.put("V", 0.02);

        List<VspStar> merged = VspApiClient.mergeTargetAndComparisons(
                target, Arrays.asList(photometry));

        assertEquals(1, merged.size());
        assertEquals(12.4, target.magnitudeForBand("V"), 0.0);
        assertEquals(0.02, target.errorForBand("V"), 0.0);
    }

    @Test
    public void writesChartIdAndControlStarToRadecComments() {
        VspStar control = new VspStar("AUID-C1", "AUID-C1", "42", 30.0, 10.0, 12.3, false, "");
        control.control = true;

        String radec = RadecFileWriter.create(Arrays.asList(control), "X15223Z");

        assertTrue(radec.contains("# Chart ID: X15223Z\n"));
        assertTrue(radec.contains("# CONTROL AUID-C1 (42)\n"));
        assertTrue(radec.contains("02:00:00.000,+10:00:00.000,0,1,12.300\n"));
    }

    @Test
    public void reloadsGeneratedRadecWithIdentityControlAndInactiveCoordinates() throws IOException {
        VspStar target = new VspStar("V123", "AUID-T", "T1", 15.0, -0.0, Double.NaN, true, "");
        VspStar control = new VspStar("AUID-C1", "AUID-C1", "42", 30.0, 10.0, 12.3, false, "check");
        control.control = true;
        control.bandMagnitudes.put("B", 13.1);
        control.bandMagnitudes.put("V", 12.3);
        control.bandErrors.put("B", 0.03);
        control.bandErrors.put("V", 0.02);
        control.bandMagnitudes.put("B-V", 0.7);
        VspStar excluded = new VspStar("AUID-C2", "AUID-C2", "43", 45.0, -10.0, 13.0, false, "blend");
        excluded.selected = false;
        String imageUri = "https://www.aavso.org/chart.png?format=plot";
        String text = RadecFileWriter.create(Arrays.asList(target, control, excluded),
                "X15223Z", imageUri);

        VspChart chart = VspRadecReader.parse(text);

        assertEquals("X15223Z", chart.chartId);
        assertEquals(imageUri, chart.imageUri);
        assertEquals(3, chart.stars.size());
        assertEquals("V123", chart.stars.get(0).name);
        assertEquals("AUID-C1", chart.stars.get(1).auid);
        assertEquals("42", chart.stars.get(1).label);
        assertTrue(chart.stars.get(1).control);
        assertFalse(chart.stars.get(1).target);
        assertEquals(0.7, chart.stars.get(1).magnitudeForBand("B-V"), 0.000001);
        assertEquals(13.1, chart.stars.get(1).magnitudeForBand("B"), 0.0);
        assertEquals(0.03, chart.stars.get(1).errorForBand("B"), 0.0);
        assertEquals(0.02, chart.stars.get(1).errorForBand("V"), 0.0);
        AavsoVspPlugin.StarTableModel table = new AavsoVspPlugin.StarTableModel(
                chart.stars, PluginLanguage.DEFAULT);
        table.setSelectedBand("V");
        assertEquals("0.020", table.getValueAt(1, 9));
        assertEquals("0.700", table.getValueAt(1, 10));
        assertFalse(chart.stars.get(2).selected);
        assertEquals(45.0, chart.stars.get(2).raDegrees, 0.000001);
        assertEquals(-10.0, chart.stars.get(2).decDegrees, 0.000001);
        assertEquals("blend", chart.stars.get(2).comment);
    }

    @Test
    public void comparisonTableDisplaysSelectedFilterAndAlwaysKeepsBvColumn() {
        VspStar target = new VspStar("V123", "AUID-T", "T1", 15.0, 0.0, 12.0, true, "");
        target.bandMagnitudes.put("V", 12.0);
        target.bandMagnitudes.put("B", 12.7);
        target.bandMagnitudes.put("TargetOnly", 4.0);
        VspStar comparison = new VspStar("AUID-C1", "AUID-C1", "42", 30.0, 10.0, 12.3, false, "");
        comparison.bandMagnitudes.put("V", 12.3);
        comparison.bandMagnitudes.put("B", 13.1);
        comparison.bandMagnitudes.put("B-V", 0.8);
        comparison.bandErrors.put("B", 0.03);
        comparison.bandErrors.put("Rc", 0.04);

        AavsoVspPlugin.StarTableModel table = new AavsoVspPlugin.StarTableModel(
                Arrays.asList(target, comparison), PluginLanguage.DEFAULT);

        assertEquals(Arrays.asList("V", "B", "Rc"), table.getAvailableBands());
        assertEquals("", table.getSelectedBand());
        assertEquals("Magnitude", table.getColumnName(8));
        assertEquals("", table.getValueAt(1, 8));

        table.setSelectedBand("V");

        assertEquals("V", table.getSelectedBand());
        assertEquals("V mag", table.getColumnName(8));
        assertEquals("12.300", table.getValueAt(1, 8));
        assertEquals("0.800", table.getValueAt(1, 10));

        table.setSelectedBand("B");

        assertEquals("B mag", table.getColumnName(8));
        assertEquals("B error", table.getColumnName(9));
        assertEquals("13.100", table.getValueAt(1, 8));
        assertEquals("0.030", table.getValueAt(1, 9));
        assertEquals("0.800", table.getValueAt(1, 10));

        table.setSelectedBand("");

        assertEquals("Magnitude", table.getColumnName(8));
        assertEquals("Error", table.getColumnName(9));
        assertEquals("", table.getValueAt(1, 8));
        assertEquals("", table.getValueAt(1, 9));
        assertEquals("0.800", table.getValueAt(1, 10));
    }

    @Test
    public void reloadsLegacyRadecNameFromGeneratedFilename() throws IOException {
        String legacyRadec = "# AAVSO VSP - generated for AstroImageJ\n"
                + "# Chart ID: X15223Z\n"
                + "# AUID: AUID-T | Label: T1\n"
                + "01:00:00.000,+10:00:00.000,0,1,99.999\n";
        Path directory = Files.createTempDirectory("vsp-radec-test");
        Path file = directory.resolve("V123_X15223Z.radec");
        try {
            Files.write(file, legacyRadec.getBytes(StandardCharsets.UTF_8));

            VspChart chart = VspRadecReader.read(file);

            assertEquals("V123", chart.stars.get(0).name);
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(directory);
        }
    }

    @Test
    public void rejectsRadecWithoutPluginGeneratedHeader() throws IOException {
        try {
            VspRadecReader.parse("# Chart ID: X15223Z\n"
                    + "01:00:00.000,+10:00:00.000,0,1,99.999\n");
            fail("Expected a non-plugin RADEC file to be rejected.");
        } catch (IOException exception) {
            assertEquals(PluginLanguage.DEFAULT.get("error.radec.not.plugin.generated"),
                    exception.getMessage());
        }
    }

    @Test
    public void controlStarKeepsItsComparisonNumberWithTLabel() {
        VspStar target = new VspStar("V123", "AUID-T", "T1", 15.0, -0.0, Double.NaN, true, "");
        VspStar control = new VspStar("C1", "AUID-C1", "86", 30.0, 10.0, 12.4, false, "");
        control.control = true;
        VspStar nextComparison = new VspStar("C2", "AUID-C2", "96", 45.0, -10.0, 13.0, false, "");

        AavsoVspPlugin.StarTableModel table = new AavsoVspPlugin.StarTableModel(
                Arrays.asList(target, control, nextComparison), PluginLanguage.DEFAULT);

        assertEquals("T2", table.getValueAt(1, 3));
        assertEquals("C3", table.getValueAt(2, 3));
    }

    @Test(expected = IOException.class)
    public void rejectsMalformedJson() throws IOException {
        VspApiClient.parseJson("{\"star\":}");
    }
}
