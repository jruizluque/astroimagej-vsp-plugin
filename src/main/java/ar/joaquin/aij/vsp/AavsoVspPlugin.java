package ar.joaquin.aij.vsp;

import ij.IJ;
import ij.ImagePlus;
import ij.Prefs;
import ij.WindowManager;
import ij.gui.ImageWindow;
import ij.gui.OvalRoi;
import ij.gui.Overlay;
import ij.gui.Roi;
import ij.gui.TextRoi;
import ij.io.FileSaver;
import ij.plugin.PlugIn;
import ij.process.ImageProcessor;

import javax.swing.BorderFactory;
import javax.swing.AbstractAction;
import javax.swing.Box;
import javax.swing.DefaultCellEditor;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingWorker;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.border.TitledBorder;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.AbstractTableModel;
import javax.swing.text.JTextComponent;
import javax.swing.ListSelectionModel;
import javax.swing.UIManager;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Toolkit;
import java.awt.HeadlessException;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.datatransfer.DataFlavor;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.awt.datatransfer.UnsupportedFlavorException;

public class AavsoVspPlugin implements PlugIn {
    private static PluginLanguage currentLanguage = PluginLanguage.DEFAULT;
    public static final String PLUGIN_VERSION = loadPluginVersion();
    private static final String PLUGIN_URL = loadPluginProperty("plugin.url");

    private final VspApiClient apiClient = new VspApiClient();

    @Override
    public void run(String argument) {
        final Query query = showQueryDialog();
        if (query == null) return;

        IJ.showStatus(query.radecPath == null
                ? query.language.get("status.querying")
                : query.language.get("status.loading.radec"));
        new SwingWorker<VspChart, Void>() {
            @Override
            protected VspChart doInBackground() throws Exception {
                if (query.mode == 0) {
                    return apiClient.queryByName(
                            query.starName, query.fov, query.magnitudeLimit,
                            query.chartOptions, query.language);
                }
                if (query.mode == 1) {
                    return apiClient.queryByCoordinates(query.raDegrees, query.decDegrees,
                            query.targetName, query.fov, query.magnitudeLimit,
                            query.chartOptions, query.language);
                }
                if (query.mode == 2) return apiClient.queryByChartId(query.chartId, query.language);
                return VspRadecReader.read(query.radecPath, query.language);
            }

            @Override
            protected void done() {
                try {
                    finishQuery(get(), query);
                } catch (Exception exception) {
                    showQueryError(exception, query);
                }
            }
        }.execute();
    }

    private void finishQuery(VspChart chart, Query query) throws IOException {
        if (query.mode == 2 && !chart.hasTarget()) {
            String targetName = requestChartTargetName(query);
            if (targetName == null) {
                IJ.showStatus("");
                return;
            }
            IJ.showStatus(query.language.get("status.resolving.target", targetName));
            new SwingWorker<VspChart, Void>() {
                @Override
                protected VspChart doInBackground() throws Exception {
                    return apiClient.resolveChartIdTarget(chart, targetName, query.language);
                }

                @Override
                protected void done() {
                    try {
                        showWorkspace(get(), query);
                    } catch (Exception exception) {
                        showQueryError(exception, query);
                    }
                }
            }.execute();
            return;
        }
        showWorkspace(chart, query);
    }

    private static String requestChartTargetName(Query query) {
        while (true) {
            String targetName = JOptionPane.showInputDialog(IJ.getInstance(),
                    query.language.get("prompt.chart.target", query.chartId),
                    query.language.get("dialog.title.target"), JOptionPane.QUESTION_MESSAGE);
            if (targetName == null) return null;
            if (!targetName.trim().isEmpty()) return targetName.trim();
            JOptionPane.showMessageDialog(IJ.getInstance(), query.language.get("error.enter.target"),
                    query.language.get("dialog.title.target"), JOptionPane.WARNING_MESSAGE);
        }
    }

    private void showWorkspace(VspChart chart, Query query) throws IOException {
        if (chart.stars.isEmpty()) {
            throw new IOException(query.language.get("error.no.stars"));
        }
        new StarWorkspace(chart, WindowManager.getCurrentImage(), apiClient,
                query.language, query.radecPath == null ? null : query.radecPath.getFileName().toString()).show();
        IJ.showStatus(query.language.get("status.query.complete", chart.stars.size(), chart.chartId));
    }

    private static void showQueryError(Exception exception, Query query) {
        Throwable cause = exception.getCause() == null ? exception : exception.getCause();
        IJ.showStatus("");
        String title = query.radecPath == null
                ? query.language.get("error.title.query")
                : query.language.get("error.title.radec");
        IJ.error(title, cause.getMessage() == null ? cause.toString() : cause.getMessage());
    }

    private static Query showQueryDialog() {
        JComboBox<PluginLanguage> language = new JComboBox<>(
                PluginLanguage.available().toArray(new PluginLanguage[0]));
        language.setSelectedItem(currentLanguage);
        JComboBox<String> mode = new JComboBox<>(searchModes(currentLanguage));
        JTextField starName = new JTextField(24);
        JTextField ra = new JTextField(24);
        JTextField dec = new JTextField(24);
        JTextField targetName = new JTextField(24);
        JTextField chartId = new JTextField(24);
        JTextField radecPath = new JTextField(24);
        JButton browseRadec = new JButton();
        JPanel radecFilePanel = new JPanel(new BorderLayout(5, 0));
        radecFilePanel.add(radecPath, BorderLayout.CENTER);
        radecFilePanel.add(browseRadec, BorderLayout.EAST);
        browseRadec.addActionListener(event -> {
            JFileChooser chooser = StarWorkspace.newFileChooser();
            chooser.setDialogTitle(currentLanguage.get("chooser.load.radec"));
            chooser.setFileFilter(new FileNameExtensionFilter(
                    currentLanguage.get("filter.radec"), "radec"));
            if (chooser.showOpenDialog(IJ.getInstance()) == JFileChooser.APPROVE_OPTION) {
                radecPath.setText(chooser.getSelectedFile().getAbsolutePath());
            }
        });
        JTextField fov = new JTextField(10);
        JTextField magnitudeLimit = new JTextField(10);
        JTextField resolution = new JTextField(10);
        JTextField title = new JTextField(24);
        JTextField comments = new JTextField(24);
        JComboBox<ChartChoice> north = new JComboBox<>();
        JComboBox<ChartChoice> east = new JComboBox<>();
        JComboBox<ChartChoice> otherVariables = new JComboBox<>(new ChartChoice[]{
                new ChartChoice("", "none"),
                new ChartChoice("all", "Yes, all in VSX"),
                new ChartChoice("aid", "Yes, in the AID")
        });
        JCheckBox dss = new JCheckBox();
        JCheckBox lines = new JCheckBox();
        JPanel chartDisplayOptions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        chartDisplayOptions.add(dss);
        chartDisplayOptions.add(lines);
        JComboBox<String> special = new JComboBox<>(
                new String[]{"normal", "std_field"});
        TextContextMenu textContextMenu = new TextContextMenu(
                starName, ra, dec, targetName, chartId, radecPath,
                fov, magnitudeLimit, resolution, title, comments);

        JPanel form = new JPanel(new GridBagLayout());
        JPanel searchPanel = new JPanel(new GridBagLayout());
        TitledBorder searchBorder = createSectionBorder("");
        searchPanel.setBorder(BorderFactory.createCompoundBorder(
                searchBorder, BorderFactory.createEmptyBorder(3, 5, 3, 5)));
        JPanel chartOptionsPanel = new JPanel(new GridBagLayout());
        TitledBorder chartOptionsBorder = createSectionBorder("");
        chartOptionsPanel.setBorder(BorderFactory.createCompoundBorder(
                chartOptionsBorder, BorderFactory.createEmptyBorder(3, 5, 3, 5)));
        JPanel mandatoryLegend = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 0));
        mandatoryLegend.setOpaque(false);
        JLabel mandatoryMarker = new JLabel("*");
        mandatoryMarker.setForeground(new Color(204, 0, 0));
        mandatoryMarker.setFont(mandatoryMarker.getFont().deriveFont(Font.BOLD));
        JLabel mandatoryText = new JLabel();
        mandatoryText.setForeground(Color.BLACK);
        mandatoryLegend.add(mandatoryMarker);
        mandatoryLegend.add(mandatoryText);
        JPanel languageControls = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        languageControls.setOpaque(false);
        languageControls.add(language);
        languageControls.add(mandatoryLegend);
        int row = 0;
        FormLabel languageLabel = addFormRow(form, "", languageControls, row++);
        row = 0;
        FormLabel modeLabel = addFormRow(searchPanel, "", mode, row++);
        FormLabel starNameLabel = addFormRow(searchPanel, "", starName, row++);
        FormLabel raLabel = addFormRow(searchPanel, "", ra, row++);
        FormLabel decLabel = addFormRow(searchPanel, "", dec, row++);
        FormLabel targetNameLabel = addFormRow(searchPanel, "", targetName, row++);
        FormLabel chartIdLabel = addFormRow(searchPanel, "", chartId, row++);
        FormLabel radecLabel = addFormRow(searchPanel, "", radecFilePanel, row++);
        row = 0;
        FormLabel fovLabel = addFormRow(chartOptionsPanel, "", fov, row++);
        FormLabel magnitudeLabel = addFormRow(chartOptionsPanel, "", magnitudeLimit, row++);
        FormLabel resolutionLabel = addFormRow(chartOptionsPanel, "", resolution, row++);
        FormLabel titleLabel = addFormRow(chartOptionsPanel, "", title, row++);
        FormLabel commentsLabel = addFormRow(chartOptionsPanel, "", comments, row++);
        FormLabel northLabel = addFormRow(chartOptionsPanel, "", north, row++);
        FormLabel eastLabel = addFormRow(chartOptionsPanel, "", east, row++);
        FormLabel otherVariablesLabel = addFormRow(chartOptionsPanel, "", otherVariables, row++);
        addFormRow(chartOptionsPanel, "", chartDisplayOptions, row++);
        GridBagConstraints sectionConstraints = new GridBagConstraints();
        sectionConstraints.gridx = 0;
        sectionConstraints.gridwidth = 2;
        sectionConstraints.weightx = 1;
        sectionConstraints.fill = GridBagConstraints.HORIZONTAL;
        sectionConstraints.insets = new Insets(0, 2, 5, 2);
        sectionConstraints.gridy = 1;
        form.add(searchPanel, sectionConstraints);
        sectionConstraints.gridy = 2;
        form.add(Box.createVerticalStrut(2), sectionConstraints);
        sectionConstraints.gridy = 3;
        sectionConstraints.insets = new Insets(0, 2, 0, 2);
        form.add(chartOptionsPanel, sectionConstraints);
        //Implement Standard Fields
        //JLabel specialLabel = addFormRow(form, "", special, row++);
        JDialog dialog = new JDialog(IJ.getInstance(), true);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        JButton accept = new JButton();
        JButton cancel = new JButton();
        Query[] queryResult = {null};
        accept.addActionListener(event -> {
            currentLanguage = (PluginLanguage) language.getSelectedItem();
            try {
                int selected = mode.getSelectedIndex();
                VspApiClient.ChartOptions chartOptions = VspApiClient.ChartOptions.defaults();
                if (selected == 0 || selected == 1) {
                    int resolutionPpi;
                    try {
                        resolutionPpi = Integer.parseInt(resolution.getText().trim());
                    } catch (NumberFormatException exception) {
                        throw new IllegalArgumentException(currentLanguage.get(
                                "error.valid.number", currentLanguage.get("field.resolution")));
                    }
                    if (resolutionPpi <= 0) {
                        throw new IllegalArgumentException(currentLanguage.get(
                                "error.positive.number", currentLanguage.get("field.resolution")));
                    }
                    chartOptions = new VspApiClient.ChartOptions(
                            resolutionPpi,
                            title.getText(),
                            comments.getText(),
                            ((ChartChoice) north.getSelectedItem()).value,
                            ((ChartChoice) east.getSelectedItem()).value,
                            ((ChartChoice) otherVariables.getSelectedItem()).value,
                            dss.isSelected(),
                            lines.isSelected(),
                            (String) special.getSelectedItem());
                }

                if (selected == 0) {
                    if (starName.getText().trim().isEmpty()) {
                        throw new IllegalArgumentException(currentLanguage.get("error.enter.target"));
                    }
                    double fieldOfView = readPositiveValue(fov.getText(),
                            currentLanguage.get("field.name"));
                    double limit = readFiniteValue(magnitudeLimit.getText(),
                            currentLanguage.get("field.magnitude.limit"));
                    queryResult[0] = Query.byName(starName.getText().trim(), fieldOfView, limit,
                            chartOptions, currentLanguage);
                } else if (selected == 1) {
                    double raDegrees = VspApiClient.readCoordinate(ra.getText().trim(), true);
                    double decDegrees = VspApiClient.readCoordinate(dec.getText().trim(), false);
                    if (!Double.isFinite(raDegrees) || raDegrees < 0 || raDegrees >= 360) {
                        throw new IllegalArgumentException(currentLanguage.get("error.ra.range"));
                    }
                    if (!Double.isFinite(decDegrees) || decDegrees < -90 || decDegrees > 90) {
                        throw new IllegalArgumentException(currentLanguage.get("error.dec.range"));
                    }
                    if (targetName.getText().trim().isEmpty()) {
                        throw new IllegalArgumentException(currentLanguage.get("error.enter.target"));
                    }
                    double fieldOfView = readPositiveValue(fov.getText(),
                            currentLanguage.get("field.name"));
                    double limit = readFiniteValue(magnitudeLimit.getText(),
                            currentLanguage.get("field.magnitude.limit"));
                    queryResult[0] = Query.byCoordinates(raDegrees, decDegrees,
                            targetName.getText().trim(), fieldOfView, limit,
                            chartOptions, currentLanguage);
                } else if (selected == 2) {
                    String id = chartId.getText().trim();
                    if (id.isEmpty()) {
                        throw new IllegalArgumentException(currentLanguage.get("error.enter.chart.id"));
                    }
                    if (!id.matches("[A-Za-z0-9_-]+")) {
                        throw new IllegalArgumentException(currentLanguage.get("error.chart.id.characters"));
                    }
                    queryResult[0] = Query.byChartId(id, currentLanguage);
                } else {
                    String selectedPath = radecPath.getText().trim();
                    if (selectedPath.isEmpty()) {
                        throw new IllegalArgumentException(currentLanguage.get("error.select.radec"));
                    }
                    Path file = new File(selectedPath).toPath();
                    if (!Files.isRegularFile(file)) {
                        throw new IllegalArgumentException(currentLanguage.get("error.radec.not.found"));
                    }
                    VspRadecReader.validatePluginGenerated(file, currentLanguage);
                    queryResult[0] = Query.byRadecFile(file, currentLanguage);
                }
                dialog.dispose();
            } catch (IllegalArgumentException exception) {
                IJ.error(currentLanguage.get("error.dialog.title"), exception.getMessage());
            } catch (IOException exception) {
                JOptionPane.showMessageDialog(dialog, exception.getMessage(),
                        currentLanguage.get("error.title.radec"), JOptionPane.ERROR_MESSAGE);
            }
        });
        cancel.addActionListener(event -> dialog.dispose());
        JPanel dialogButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        dialogButtons.add(accept);
        dialogButtons.add(cancel);
        JButton aboutButton = new JButton();
        aboutButton.setFont(aboutButton.getFont().deriveFont(aboutButton.getFont().getSize2D() - 2));
        aboutButton.setBorderPainted(false);
        aboutButton.setContentAreaFilled(false);
        aboutButton.setFocusPainted(true);
        aboutButton.setMargin(new Insets(0, 0, 0, 0));
        aboutButton.setForeground(UIManager.getColor("Component.linkColor") == null
                ? new Color(0, 0, 180) : UIManager.getColor("Component.linkColor"));
        aboutButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        JLabel versionLabel = new JLabel();
        versionLabel.setFont(versionLabel.getFont().deriveFont(versionLabel.getFont().getSize2D() - 2));
        JButton updatesButton = new JButton();
        updatesButton.setFont(updatesButton.getFont().deriveFont(updatesButton.getFont().getSize2D() - 2));
        updatesButton.setBorderPainted(false);
        updatesButton.setContentAreaFilled(false);
        updatesButton.setFocusPainted(true);
        updatesButton.setMargin(new Insets(0, 0, 0, 0));
        updatesButton.setForeground(UIManager.getColor("Component.linkColor") == null
                ? new Color(0, 0, 180) : UIManager.getColor("Component.linkColor"));
        updatesButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        JPanel versionAndUpdates = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        versionAndUpdates.add(aboutButton);
        versionAndUpdates.add(versionLabel);
        versionAndUpdates.add(updatesButton);
        JPanel dialogFooter = new JPanel(new BorderLayout(8, 0));
        dialogFooter.add(versionAndUpdates, BorderLayout.WEST);
        dialogFooter.add(dialogButtons, BorderLayout.EAST);
        JPanel dialogContent = new JPanel(new BorderLayout(8, 8));
        dialogContent.setBorder(BorderFactory.createEmptyBorder(8, 8, 6, 8));
        dialogContent.add(form, BorderLayout.CENTER);
        dialogContent.add(dialogFooter, BorderLayout.SOUTH);
        dialog.setContentPane(dialogContent);
        dialog.getRootPane().setDefaultButton(accept);

        PluginUpdateChecker.Result[] updateResult = {null};
        boolean[] checkingForUpdates = {false};
        Runnable updateRequiredMarkers = () -> {
            int selected = mode.getSelectedIndex();
            boolean newChart = selected == 0 || selected == 1;
            starNameLabel.setRequired(selected == 0);
            raLabel.setRequired(selected == 1);
            decLabel.setRequired(selected == 1);
            targetNameLabel.setRequired(selected == 1);
            chartIdLabel.setRequired(selected == 2);
            radecLabel.setRequired(selected == 3);
            fovLabel.setRequired(newChart);
            magnitudeLabel.setRequired(newChart);
            resolutionLabel.setRequired(newChart);
        };
        Runnable updateLanguage = () -> {
            currentLanguage = (PluginLanguage) language.getSelectedItem();
            updateChartChoice(north, new ChartChoice[]{
                    new ChartChoice("up", currentLanguage.get("option.north.up")),
                    new ChartChoice("down", currentLanguage.get("option.north.down"))
            });
            updateChartChoice(east, new ChartChoice[]{
                    new ChartChoice("left", currentLanguage.get("option.east.left")),
                    new ChartChoice("right", currentLanguage.get("option.east.right"))
            });
            dialog.setTitle(currentLanguage.get("dialog.title.query"));
            searchBorder.setTitle(currentLanguage.get("section.search"));
            chartOptionsBorder.setTitle(currentLanguage.get("section.chart.options"));
            aboutButton.setText(linkText(currentLanguage.get("about.label")));
            versionLabel.setText(currentLanguage.get("footer.version", PLUGIN_VERSION));
            if (checkingForUpdates[0]) {
                updatesButton.setText(linkText(currentLanguage.get("updates.checking")));
            } else if (updateResult[0] == null) {
                updatesButton.setText(linkText(currentLanguage.get("updates.check")));
            } else {
                switch (updateResult[0].status) {
                    case NO_RELEASE:
                        updatesButton.setText(linkText(currentLanguage.get("updates.no.release")));
                        break;
                    case CURRENT:
                        updatesButton.setText(linkText(currentLanguage.get("updates.none")));
                        break;
                    case UPDATE_AVAILABLE:
                        updatesButton.setText(linkText(currentLanguage.get("updates.download")));
                        break;
                    default:
                        throw new IllegalStateException("Unsupported update status: " + updateResult[0].status);
                }
            }
            updatesButton.setEnabled(!checkingForUpdates[0]);
            accept.setText(currentLanguage.get("button.ok"));
            cancel.setText(currentLanguage.get("button.cancel"));
            textContextMenu.updateLanguage(currentLanguage);
            languageLabel.setText(currentLanguage.get("label.language"));
            mandatoryText.setText(currentLanguage.get("label.mandatory.fields"));
            modeLabel.setText(currentLanguage.get("label.search.by"));
            starNameLabel.setText(currentLanguage.get("label.star.name"));
            raLabel.setText(currentLanguage.get("label.ra"));
            decLabel.setText(currentLanguage.get("label.dec"));
            targetNameLabel.setText(currentLanguage.get("label.target.star"));
            chartIdLabel.setText(currentLanguage.get("label.chart.id"));
            radecLabel.setText(currentLanguage.get("label.radec.file"));
            fovLabel.setText(currentLanguage.get("label.field.of.view"));
            magnitudeLabel.setText(currentLanguage.get("label.magnitude.limit"));
            resolutionLabel.setText(currentLanguage.get("label.resolution"));
            titleLabel.setText(currentLanguage.get("label.title"));
            commentsLabel.setText(currentLanguage.get("label.comments"));
            northLabel.setText(currentLanguage.get("label.north"));
            eastLabel.setText(currentLanguage.get("label.east"));
            otherVariablesLabel.setText(currentLanguage.get("label.other.variables"));
            dss.setText(currentLanguage.get("label.dss"));
            lines.setText(currentLanguage.get("label.lines"));
            //TODO: implement Standard Fields
            //specialLabel.setText(currentLanguage.get("label.special"));
            browseRadec.setText(currentLanguage.get("button.browse"));
            int selectedMode = mode.getSelectedIndex();
            mode.removeAllItems();
            for (String searchMode : searchModes(currentLanguage)) mode.addItem(searchMode);
            mode.setSelectedIndex(selectedMode < 0 ? 0 : selectedMode);
            updateRequiredMarkers.run();
            form.revalidate();
            form.repaint();
        };
        updatesButton.addActionListener(event -> {
            PluginUpdateChecker.Result result = updateResult[0];
            if (result != null && result.status == PluginUpdateChecker.Status.UPDATE_AVAILABLE) {
                openReleasePage(result.releaseUrl, dialog, currentLanguage);
                return;
            }
            if (checkingForUpdates[0]) return;

            checkingForUpdates[0] = true;
            updatesButton.setText(linkText(currentLanguage.get("updates.checking")));
            updatesButton.setEnabled(false);
            new SwingWorker<PluginUpdateChecker.Result, Void>() {
                @Override
                protected PluginUpdateChecker.Result doInBackground() throws Exception {
                    return PluginUpdateChecker.checkForUpdates(PLUGIN_VERSION);
                }

                @Override
                protected void done() {
                    checkingForUpdates[0] = false;
                    updatesButton.setEnabled(true);
                    try {
                        updateResult[0] = get();
                        updateLanguage.run();
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        updatesButton.setText(linkText(currentLanguage.get("updates.check")));
                        JOptionPane.showMessageDialog(dialog,
                                currentLanguage.get("updates.error.check", exception.getMessage()),
                                currentLanguage.get("updates.error.title"), JOptionPane.ERROR_MESSAGE);
                    } catch (java.util.concurrent.ExecutionException exception) {
                        Throwable cause = exception.getCause() == null ? exception : exception.getCause();
                        updatesButton.setText(linkText(currentLanguage.get("updates.check")));
                        String errorMessage = cause instanceof PluginUpdateChecker.RateLimitException
                                ? currentLanguage.get("updates.error.rate.limit")
                                : currentLanguage.get("updates.error.check",
                                        cause.getMessage() == null ? cause.toString() : cause.getMessage());
                        JOptionPane.showMessageDialog(dialog,
                                errorMessage,
                                currentLanguage.get("updates.error.title"), JOptionPane.ERROR_MESSAGE);
                    }
                }
            }.execute();
        });
        aboutButton.addActionListener(event -> openAboutWebsite(dialog, currentLanguage));
        language.addActionListener(event -> updateLanguage.run());
        updateLanguage.run();

        Runnable updateEnabledFields = () -> {
            int selected = mode.getSelectedIndex();
            starName.setEnabled(selected == 0);
            ra.setEnabled(selected == 1);
            dec.setEnabled(selected == 1);
            targetName.setEnabled(selected == 1);
            chartId.setEnabled(selected == 2);
            radecPath.setEnabled(selected == 3);
            browseRadec.setEnabled(selected == 3);
            fov.setEnabled(selected == 0 || selected == 1);
            magnitudeLimit.setEnabled(selected == 0 || selected == 1);
            boolean newChart = selected == 0 || selected == 1;
            resolution.setEnabled(newChart);
            title.setEnabled(newChart);
            comments.setEnabled(newChart);
            north.setEnabled(newChart);
            east.setEnabled(newChart);
            otherVariables.setEnabled(newChart);
            dss.setEnabled(newChart);
            lines.setEnabled(newChart);
            special.setEnabled(newChart);
            updateRequiredMarkers.run();
        };
        mode.addActionListener(event -> updateEnabledFields.run());
        updateEnabledFields.run();

        dialog.pack();
        dialog.setLocationRelativeTo(IJ.getInstance());
        dialog.setVisible(true);
        return queryResult[0];
    }

    private static String linkText(String text) {
        return "<html><u>" + text + "</u></html>";
    }

    private static void openReleasePage(String releaseUrl, JDialog dialog, PluginLanguage language) {
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            JOptionPane.showMessageDialog(dialog, language.get("updates.error.browser"),
                    language.get("updates.error.title"), JOptionPane.ERROR_MESSAGE);
            return;
        }
        try {
            Desktop.getDesktop().browse(URI.create(releaseUrl));
        } catch (IOException | IllegalArgumentException | UnsupportedOperationException
                 | SecurityException exception) {
            JOptionPane.showMessageDialog(dialog,
                    language.get("updates.error.open",
                            exception.getMessage() == null ? exception.toString() : exception.getMessage()),
                    language.get("updates.error.title"), JOptionPane.ERROR_MESSAGE);
        }
    }

    private static void openAboutWebsite(JDialog dialog, PluginLanguage language) {
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            JOptionPane.showMessageDialog(dialog, language.get("about.error.browser"),
                    language.get("about.error.title"), JOptionPane.ERROR_MESSAGE);
            return;
        }
        try {
            Desktop.getDesktop().browse(URI.create(PLUGIN_URL));
        } catch (IOException | IllegalArgumentException | UnsupportedOperationException
                 | SecurityException exception) {
            JOptionPane.showMessageDialog(dialog,
                    language.get("about.error.open",
                            exception.getMessage() == null ? exception.toString() : exception.getMessage()),
                    language.get("about.error.title"), JOptionPane.ERROR_MESSAGE);
        }
    }

    private static String[] searchModes(PluginLanguage language) {
        return new String[]{
                language.get("mode.star.name"),
                language.get("mode.coordinates"),
                language.get("mode.chart.id"),
                language.get("mode.radec")
        };
    }

    private static void updateChartChoice(JComboBox<ChartChoice> combo, ChartChoice[] choices) {
        ChartChoice selected = (ChartChoice) combo.getSelectedItem();
        String selectedValue = selected == null ? choices[0].value : selected.value;
        combo.removeAllItems();
        int selectedIndex = 0;
        for (int i = 0; i < choices.length; i++) {
            combo.addItem(choices[i]);
            if (choices[i].value.equals(selectedValue)) selectedIndex = i;
        }
        combo.setSelectedIndex(selectedIndex);
    }

    private static final class FilterChoice {
        final String band;
        String label;

        FilterChoice(String band, String label) {
            this.band = band;
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private static final class ChartChoice {
        final String value;
        final String label;

        ChartChoice(String value, String label) {
            this.value = value;
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private static FormLabel addFormRow(JPanel form, String label, Component field, int row) {
        GridBagConstraints labelConstraints = new GridBagConstraints();
        labelConstraints.gridx = 0;
        labelConstraints.gridy = row;
        labelConstraints.anchor = GridBagConstraints.LINE_START;
        labelConstraints.insets = new Insets(3, 5, 3, 10);
        FormLabel labelComponent = new FormLabel(label);
        form.add(labelComponent, labelConstraints);

        GridBagConstraints fieldConstraints = new GridBagConstraints();
        fieldConstraints.gridx = 1;
        fieldConstraints.gridy = row;
        fieldConstraints.weightx = 1;
        fieldConstraints.fill = GridBagConstraints.HORIZONTAL;
        fieldConstraints.insets = new Insets(3, 5, 3, 5);
        form.add(field, fieldConstraints);
        return labelComponent;
    }

    private static final class FormLabel extends JPanel {
        private final JLabel textLabel;
        private final JLabel requiredMarker;

        private FormLabel(String text) {
            super(new FlowLayout(FlowLayout.LEFT, 0, 0));
            setOpaque(false);
            textLabel = new JLabel(text);
            requiredMarker = new JLabel(" ");
            requiredMarker.setForeground(new Color(204, 0, 0));
            requiredMarker.setFont(requiredMarker.getFont().deriveFont(Font.BOLD));
            textLabel.setForeground(Color.BLACK);
            Dimension markerSize = new Dimension(
                    requiredMarker.getFontMetrics(requiredMarker.getFont()).stringWidth("*"),
                    requiredMarker.getPreferredSize().height);
            requiredMarker.setPreferredSize(markerSize);
            requiredMarker.setMinimumSize(markerSize);
            requiredMarker.setMaximumSize(markerSize);
            add(textLabel);
            add(requiredMarker);
        }

        private void setText(String text) {
            textLabel.setText(text);
        }

        private void setRequired(boolean required) {
            requiredMarker.setText(required ? "*" : " ");
        }
    }

    private static final class TextContextMenu {
        private final JPopupMenu popup = new JPopupMenu();
        private final JMenuItem cut = new JMenuItem();
        private final JMenuItem copy = new JMenuItem();
        private final JMenuItem paste = new JMenuItem();
        private final JMenuItem selectAll = new JMenuItem();

        private TextContextMenu(JTextComponent... components) {
            cut.addActionListener(event -> {
                JTextComponent target = target();
                if (target != null) target.cut();
            });
            copy.addActionListener(event -> {
                JTextComponent target = target();
                if (target != null) target.copy();
            });
            paste.addActionListener(event -> {
                JTextComponent target = target();
                if (target != null) target.paste();
            });
            selectAll.addActionListener(event -> {
                JTextComponent target = target();
                if (target != null) target.selectAll();
            });
            popup.add(cut);
            popup.add(copy);
            popup.add(paste);
            popup.addSeparator();
            popup.add(selectAll);
            popup.addPopupMenuListener(new PopupMenuListener() {
                @Override
                public void popupMenuWillBecomeVisible(PopupMenuEvent event) {
                    updateActions();
                }

                @Override
                public void popupMenuWillBecomeInvisible(PopupMenuEvent event) {
                }

                @Override
                public void popupMenuCanceled(PopupMenuEvent event) {
                }
            });
            for (JTextComponent component : components) {
                component.setComponentPopupMenu(popup);
            }
        }

        private void updateLanguage(PluginLanguage language) {
            cut.setText(language.get("menu.cut"));
            copy.setText(language.get("menu.copy"));
            paste.setText(language.get("menu.paste"));
            selectAll.setText(language.get("menu.select.all"));
        }

        private void updateActions() {
            JTextComponent target = target();
            boolean enabled = target != null && target.isEnabled();
            boolean hasSelection = enabled && target.getSelectionStart() != target.getSelectionEnd();
            cut.setEnabled(hasSelection && target.isEditable());
            copy.setEnabled(hasSelection);
            paste.setEnabled(enabled && target.isEditable());
            selectAll.setEnabled(enabled && target.getDocument().getLength() > 0);
        }

        private JTextComponent target() {
            Component invoker = popup.getInvoker();
            return invoker instanceof JTextComponent component ? component : null;
        }
    }

    private static TitledBorder createSectionBorder(String title) {
        Color borderColor = UIManager.getColor("Component.borderColor");
        if (borderColor == null) borderColor = UIManager.getColor("Separator.foreground");
        if (borderColor == null) borderColor = Color.GRAY;
        return BorderFactory.createTitledBorder(BorderFactory.createLineBorder(borderColor), title);
    }

    private static double readPositiveValue(String value, String fieldName) {
        double parsed = readFiniteValue(value, fieldName);
        if (parsed <= 0) {
            throw new IllegalArgumentException(currentLanguage.get("error.positive.number", fieldName));
        }
        return parsed;
    }

    private static double readFiniteValue(String value, String fieldName) {
        try {
            double parsed = Double.parseDouble(value.trim());
            if (!Double.isFinite(parsed)) throw new NumberFormatException();
            return parsed;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(currentLanguage.get("error.valid.number", fieldName));
        }
    }

    static String appendRadecFilterSuffix(String baseName, String selectedBand, String noFilterSuffix) {
        String filterPart = selectedBand == null || selectedBand.isEmpty()
                ? noFilterSuffix : safeFilePart(selectedBand);
        return baseName + "_" + filterPart;
    }

    static String appendFindingChartFilterSuffix(String baseName, String selectedBand,
                                                 String noFilterSuffix, boolean includeFilter) {
        if (!includeFilter) return baseName;
        return appendRadecFilterSuffix(baseName, selectedBand, noFilterSuffix);
    }

    static String filterFromRadecFilename(String fileName, List<String> availableBands) {
        if (fileName == null || availableBands == null) return "";
        int extension = fileName.lastIndexOf('.');
        String baseName = extension > 0 ? fileName.substring(0, extension) : fileName;
        for (String band : availableBands) {
            String suffix = "_" + safeFilePart(band);
            if (suffix.length() > 1 && baseName.length() >= suffix.length()
                    && baseName.regionMatches(true, baseName.length() - suffix.length(),
                            suffix, 0, suffix.length())) {
                return band;
            }
        }
        return "";
    }

    private static String safeFilePart(String value) {
        if (value == null) return "";
        return value.trim().replaceAll("[^\\p{L}\\p{N}._-]+", "_")
                .replaceAll("^[_\\.]+|[_\\.]+$", "");
    }

    private static final class Query {
        final int mode;
        final String starName;
        final String targetName;
        final String chartId;
        final Path radecPath;
        final PluginLanguage language;
        final double raDegrees;
        final double decDegrees;
        final double fov;
        final double magnitudeLimit;
        final VspApiClient.ChartOptions chartOptions;

        private Query(int mode, String starName, String targetName, String chartId, Path radecPath,
                      double raDegrees, double decDegrees, double fov, double magnitudeLimit,
                      VspApiClient.ChartOptions chartOptions, PluginLanguage language) {
            this.mode = mode;
            this.starName = starName;
            this.targetName = targetName;
            this.chartId = chartId;
            this.radecPath = radecPath;
            this.raDegrees = raDegrees;
            this.decDegrees = decDegrees;
            this.fov = fov;
            this.magnitudeLimit = magnitudeLimit;
            this.chartOptions = chartOptions;
            this.language = language;
        }

        static Query byName(String name, double fov, double magnitudeLimit,
                            VspApiClient.ChartOptions chartOptions, PluginLanguage language) {
            return new Query(0, name, null, null, null,
                    Double.NaN, Double.NaN, fov, magnitudeLimit, chartOptions, language);
        }

        static Query byCoordinates(double ra, double dec, String target, double fov, double magnitudeLimit,
                                   VspApiClient.ChartOptions chartOptions, PluginLanguage language) {
            return new Query(1, null, target, null, null,
                    ra, dec, fov, magnitudeLimit, chartOptions, language);
        }

        static Query byChartId(String chartId, PluginLanguage language) {
            return new Query(2, null, null, chartId, null,
                    Double.NaN, Double.NaN, Double.NaN, Double.NaN,
                    VspApiClient.ChartOptions.defaults(), language);
        }

        static Query byRadecFile(Path radecPath, PluginLanguage language) {
            return new Query(3, null, null, null, radecPath,
                    Double.NaN, Double.NaN, Double.NaN, Double.NaN,
                    VspApiClient.ChartOptions.defaults(), language);
        }
    }

    private static final class StarWorkspace {
        private static final int ACTIVE = 0;
        private static final int CONTROL = 1;
        private static final int TYPE = 2;
        private static final int AIJ_LABEL = 3;
        private static final int VSP_LABEL = 4;
        private static final int AUID = 5;

        private final VspChart chart;
        private final VspApiClient apiClient;
        private final List<VspStar> stars;
        private final StarTableModel tableModel;
        private final JTable table;
        private final JTextField commentEditor = new JTextField();
        private final DefaultCellEditor commentCellEditor = new DefaultCellEditor(commentEditor);
        private final TextContextMenu commentTextContextMenu = new TextContextMenu(commentEditor);
        private final JLabel filterLabel = new JLabel();
        private final FilterChoice noFilterChoice;
        private final JComboBox<FilterChoice> filterSelector;
        private final JCheckBox includeFilterInPngName = new JCheckBox();
        private final JFrame frame = new JFrame();
        private final JLabel status = new JLabel();
        private final JButton openChartImageButton = new JButton();
        private final JButton applyButton = new JButton();
        private final JButton savePngButton = new JButton();
        private final JButton toggleComparisonSelectionButton = new JButton();
        private final JButton copyChartIdButton = new JButton();
        private final JLabel chartInfo = new JLabel();
        private final JLabel languageLabel = new JLabel();
        private final JComboBox<PluginLanguage> languageSelector = new JComboBox<>(
                PluginLanguage.available().toArray(new PluginLanguage[0]));
        private JMenuItem copyCellMenuItem;
        private JMenuItem pasteCellMenuItem;
        private PluginLanguage language;
        private ImagePlus image;
        private ImagePlus directAperturesImage;
        private Overlay originalOverlay;
        private Object wcs;
        private ImagePlus wcsImage;

        StarWorkspace(VspChart chart, ImagePlus image, VspApiClient apiClient, PluginLanguage language,
                      String radecFileName) {
            this.chart = chart;
            this.apiClient = apiClient;
            this.stars = chart.stars;
            this.image = image;
            this.language = language;
            this.originalOverlay = copyOverlay(image);
            this.tableModel = new StarTableModel(this.stars, language);
            this.table = new JTable(tableModel);
            List<FilterChoice> filterChoices = new ArrayList<>();
            this.noFilterChoice = new FilterChoice("", language.get("filter.none"));
            filterChoices.add(noFilterChoice);
            for (String band : tableModel.getAvailableBands()) {
                filterChoices.add(new FilterChoice(band, band));
            }
            this.filterSelector = new JComboBox<>(filterChoices.toArray(new FilterChoice[0]));
            this.filterSelector.setSelectedIndex(0);
            this.filterSelector.addActionListener(event -> {
                FilterChoice selectedFilter = (FilterChoice) filterSelector.getSelectedItem();
                if (selectedFilter == null) return;
                tableModel.setSelectedBand(selectedFilter.band);
                configureTableColumns();
            });
            String filenameBand = filterFromRadecFilename(radecFileName, tableModel.getAvailableBands());
            if (!filenameBand.isEmpty()) {
                for (int i = 1; i < filterSelector.getItemCount(); i++) {
                    if (filenameBand.equalsIgnoreCase(filterSelector.getItemAt(i).band)) {
                        filterSelector.setSelectedIndex(i);
                        break;
                    }
                }
            }
            this.table.setAutoCreateRowSorter(true);
            this.table.setFillsViewportHeight(true);
            this.table.setRowHeight(23);
            this.table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
            this.table.setCellSelectionEnabled(true);
            this.table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            configureTableColumns();
            this.tableModel.addTableModelListener(event -> {
                refreshOverlay();
                updateComparisonSelectionButton();
            });
            installCellCopy();
        }

        private String text(String key, Object... arguments) {
            return language.get(key, arguments);
        }

        private void configureTableColumns() {
            table.setToolTipText(text("table.copy.tooltip"));
            table.getColumnModel().getColumn(ACTIVE).setPreferredWidth(52);
            table.getColumnModel().getColumn(CONTROL).setPreferredWidth(68);
            table.getColumnModel().getColumn(TYPE).setPreferredWidth(80);
            table.getColumnModel().getColumn(AIJ_LABEL).setPreferredWidth(55);
            table.getColumnModel().getColumn(VSP_LABEL).setPreferredWidth(90);
            table.getColumnModel().getColumn(AUID).setPreferredWidth(130);
            table.getColumnModel().getColumn(8).setPreferredWidth(82);
            table.getColumnModel().getColumn(9).setPreferredWidth(82);
            table.getColumnModel().getColumn(10).setPreferredWidth(70);
            int commentColumn = tableModel.getCommentColumn();
            table.getColumnModel().getColumn(commentColumn).setPreferredWidth(240);
            table.getColumnModel().getColumn(commentColumn).setCellEditor(commentCellEditor);
        }

        private void installCellCopy() {
            table.getInputMap(JComponent.WHEN_FOCUSED).put(
                    KeyStroke.getKeyStroke(KeyEvent.VK_C, InputEvent.CTRL_DOWN_MASK), "copyCellValue");
            table.getActionMap().put("copyCellValue", new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    copySelectedCell();
                }
            });

            JPopupMenu popup = new JPopupMenu();
            copyCellMenuItem = new JMenuItem();
            copyCellMenuItem.addActionListener(event -> copySelectedCell());
            pasteCellMenuItem = new JMenuItem();
            pasteCellMenuItem.addActionListener(event -> pasteClipboardToSelectedCell());
            popup.add(copyCellMenuItem);
            popup.add(pasteCellMenuItem);
            table.addMouseListener(new MouseAdapter() {
                private void showPopup(MouseEvent event) {
                    if (!event.isPopupTrigger()) return;
                    int row = table.rowAtPoint(event.getPoint());
                    int column = table.columnAtPoint(event.getPoint());
                    if (row < 0 || column < 0) return;
                    table.changeSelection(row, column, false, false);
                    int modelRow = table.convertRowIndexToModel(row);
                    int modelColumn = table.convertColumnIndexToModel(column);
                    pasteCellMenuItem.setEnabled(modelColumn == tableModel.getCommentColumn()
                            && tableModel.isCellEditable(modelRow, modelColumn));
                    popup.show(table, event.getX(), event.getY());
                }

                @Override
                public void mousePressed(MouseEvent event) {
                    showPopup(event);
                }

                @Override
                public void mouseReleased(MouseEvent event) {
                    showPopup(event);
                }
            });
        }

        void show() {
            frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
            frame.setLayout(new BorderLayout(8, 8));
            includeFilterInPngName.setSelected(false);

            JPanel tableActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 2));
            toggleComparisonSelectionButton.addActionListener(event ->
                    tableModel.setAllComparisonsSelected(!tableModel.areAllComparisonsSelected()));
            tableActions.add(toggleComparisonSelectionButton);
            tableActions.add(filterLabel);
            tableActions.add(filterSelector);
            tableActions.add(includeFilterInPngName);
            JPanel tablePanel = new JPanel(new BorderLayout());
            tablePanel.add(tableActions, BorderLayout.NORTH);
            tablePanel.add(new JScrollPane(table), BorderLayout.CENTER);
            frame.add(tablePanel, BorderLayout.CENTER);

            JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT));
            openChartImageButton.addActionListener(event -> openAndSaveChartImage());
            applyButton.addActionListener(event -> saveAndApplyRadec());
            savePngButton.addActionListener(event -> savePng());
            buttons.add(openChartImageButton);
            buttons.add(applyButton);
            buttons.add(savePngButton);
            openChartImageButton.setEnabled(!chart.imageUri.isEmpty());

            JPanel controls = new JPanel(new BorderLayout());
            chartInfo.setBorder(BorderFactory.createEmptyBorder(5, 8, 0, 8));
            copyChartIdButton.setEnabled(!chart.chartId.isEmpty());
            copyChartIdButton.addActionListener(event -> copyChartId());
            JPanel chartDetails = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 2));
            chartDetails.add(chartInfo);
            chartDetails.add(copyChartIdButton);
            chartDetails.add(languageLabel);
            chartDetails.add(languageSelector);
            languageSelector.setSelectedItem(language);
            languageSelector.addActionListener(event -> {
                language = (PluginLanguage) languageSelector.getSelectedItem();
                currentLanguage = language;
                applyLanguage();
            });
            controls.add(chartDetails, BorderLayout.NORTH);
            controls.add(buttons, BorderLayout.SOUTH);
            frame.add(controls, BorderLayout.NORTH);

            status.setBorder(BorderFactory.createEmptyBorder(0, 8, 6, 8));
            frame.add(status, BorderLayout.SOUTH);
            frame.setSize(1023, 473);
            frame.setLocationByPlatform(true);
            applyLanguage();
            frame.setVisible(true);
            refreshOverlay();
        }

        private void applyLanguage() {
            frame.setTitle(text("window.comparison.stars"));
            status.setText(text("status.image.required"));
            openChartImageButton.setText(text("button.download.chart"));
            applyButton.setText(text("button.save.import.radec"));
            savePngButton.setText(text("button.save.marked.png"));
            filterLabel.setText(text("label.filter"));
            noFilterChoice.label = text("filter.none");
            includeFilterInPngName.setText(text("checkbox.include.filter.filename"));
            includeFilterInPngName.setToolTipText(text("checkbox.include.filter.filename.tooltip"));
            filterSelector.repaint();
            updateComparisonSelectionButton();
            chartInfo.setText(text("chart.id.value",
                    chart.chartId.isEmpty() ? text("chart.id.not.provided") : chart.chartId));
            copyChartIdButton.setText(text("button.copy.chart.id"));
            languageLabel.setText(text("label.language.colon"));
            if (copyCellMenuItem != null) {
                copyCellMenuItem.setText(text("table.copy.cell"));
            }
            if (pasteCellMenuItem != null) {
                pasteCellMenuItem.setText(text("table.paste.cell"));
            }
            commentTextContextMenu.updateLanguage(language);
            tableModel.setLanguage(language);
            configureTableColumns();
        }

        private void updateComparisonSelectionButton() {
            boolean allSelected = tableModel.areAllComparisonsSelected();
            toggleComparisonSelectionButton.setText(text(
                    allSelected ? "table.deselect.all" : "table.select.all"));
            toggleComparisonSelectionButton.setEnabled(tableModel.hasComparisonStars());
        }

        private void refreshOverlay() {
            if (image == null) {
                status.setText(text("status.image.required"));
                return;
            }
            try {
                skyToPixel(stars.get(0).raDegrees, stars.get(0).decDegrees);
                Overlay overlay = originalOverlay == null ? new Overlay() : originalOverlay.duplicate();
                int mapped = 0;
                int skipped = 0;
                for (int i = 0; i < stars.size(); i++) {
                    VspStar star = stars.get(i);
                    double[] pixel;
                    try {
                        pixel = skyToPixel(star.raDegrees, star.decDegrees);
                    } catch (Exception exception) {
                        skipped++;
                        continue;
                    }
                    if (pixel[0] < 0 || pixel[1] < 0 || pixel[0] >= image.getWidth()
                            || pixel[1] >= image.getHeight()) continue;
                    addMarker(overlay, star, pixel[0], pixel[1], i);
                    mapped++;
                }
                if (directAperturesImage == image) addDirectRadecApertures(overlay);
                image.setOverlay(overlay);
                image.setHideOverlay(false);
                image.updateAndDraw();
                String message = text("status.marked.stars", mapped, image.getTitle());
                if (skipped > 0) {
                    message += " " + text("status.coordinates.skipped", skipped);
                }
                status.setText(message);
            } catch (Exception exception) {
                image.setOverlay(originalOverlay == null ? null : originalOverlay.duplicate());
                image.updateAndDraw();
                status.setText(text("status.project.failed", exception.getMessage()));
            }
        }

        private void addMarker(Overlay overlay, VspStar star, double x, double y, int rowIndex) {
            Color color = star.target ? Color.YELLOW
                    : star.control ? Color.CYAN : star.selected ? Color.GREEN : Color.RED;
            double scale = annotationScale();
            double radius = (star.target ? 14.0 : 10.0) * scale;
            Roi marker = new OvalRoi(x - radius, y - radius, radius * 2, radius * 2);
            marker.setStrokeColor(color);
            marker.setStrokeWidth(2.5 * scale);
            overlay.add(marker);
            Object vspLabel = tableModel.getValueAt(rowIndex, VSP_LABEL);
            String labelText = vspLabel == null ? "" : vspLabel.toString();
            if (labelText.isEmpty()) return;
            int fontSize = scaledPixels(16, scale);
            int estimatedWidth = (int) Math.ceil(labelText.length() * fontSize * 0.62);
            int labelX = (int) Math.round(x + radius + 4 * scale);
            if (labelX + estimatedWidth >= image.getWidth()) {
                labelX = (int) Math.round(x - radius - estimatedWidth - 4 * scale);
            }
            labelX = Math.max(0, Math.min(labelX, image.getWidth() - estimatedWidth));
            int labelY = (int) Math.round(y - 8 * scale);
            if (labelY < 0) labelY = (int) Math.round(y + radius + 3 * scale);
            labelY = Math.max(0, Math.min(labelY, image.getHeight() - fontSize));
            TextRoi label = new TextRoi(labelX, labelY, labelText,
                    new Font(Font.SANS_SERIF, Font.BOLD, fontSize));
            label.setStrokeColor(color);
            overlay.add(label);
        }

        private double annotationScale() {
            return annotationScale(image.getWidth(), image.getHeight());
        }

        private static double annotationScale(int width, int height) {
            return Math.max(1.0, Math.sqrt(Math.max(width, height) / 512.0));
        }

        private static int scaledPixels(int pixels, double scale) {
            return Math.max(1, (int) Math.round(pixels * scale));
        }

        private double[] skyToPixel(double raDegrees, double decDegrees) throws Exception {
            Object imageWcs = getWcs();
            Method convert = imageWcs.getClass().getMethod("wcs2pixels", double[].class);
            Object result = convert.invoke(imageWcs, new Object[]{new double[]{raDegrees, decDegrees}});
            if (!(result instanceof double[]) || ((double[]) result).length < 2) {
                throw new IOException(text("error.wcs.invalid.coordinates"));
            }
            double[] pixel = (double[]) result;
            if (!Double.isFinite(pixel[0]) || !Double.isFinite(pixel[1])) {
                throw new IOException(text("error.wcs.outside.projection"));
            }
            return pixel;
        }

        private Object getWcs() throws Exception {
            if (wcsImage != image) {
                wcs = null;
                wcsImage = image;
            }
            if (wcs == null) {
                Class<?> wcsClass = Class.forName("astroj.WCS");
                Method hasWcs = wcsClass.getMethod("hasWCS");
                Object candidate = null;
                ImageWindow window = image.getWindow();
                Class<?> astroWindowClass = Class.forName("astroj.AstroStackWindow");
                if (astroWindowClass.isInstance(window)) {
                    candidate = astroWindowClass.getMethod("getWCS").invoke(window);
                }
                if (candidate == null || !Boolean.TRUE.equals(hasWcs.invoke(candidate))) {
                    Constructor<?> constructor = wcsClass.getConstructor(ImagePlus.class);
                    candidate = constructor.newInstance(image);
                }
                if (!Boolean.TRUE.equals(hasWcs.invoke(candidate))) {
                    throw new IOException(text("error.wcs.not.found"));
                }
                wcs = candidate;
            }
            return wcs;
        }

        private void saveAndApplyRadec() {
            commitEdits();
            refreshCurrentImage();
            if (image == null) {
                showError(text("error.image.required.radec"));
                return;
            }

            try {
                skyToPixel(stars.get(0).raDegrees, stars.get(0).decDegrees);
            } catch (Exception exception) {
                showError(text("error.image.requires.wcs", exception.getMessage()));
                return;
            }
            JFileChooser chooser = saveChooser(text("chooser.save.radec"), "radec",
                    suggestedRadecBaseName() + ".radec");
            if (chooser.showSaveDialog(frame) != JFileChooser.APPROVE_OPTION) return;
            Path output = withExtension(chooser.getSelectedFile().toPath(), ".radec");
            if (!confirmOverwrite(output)) return;
            try {
                Files.write(output, RadecFileWriter.create(
                        stars, chart.chartId, chart.imageUri, tableModel.getSelectedBand())
                        .getBytes(StandardCharsets.UTF_8));
                importRadecToCurrentImage(output);
                status.setText(text("status.radec.saved", output));
            } catch (Exception exception) {
                showError(text("error.radec.import", output, rootMessage(exception)));
            }
        }

        private void importRadecToCurrentImage(Path radecFile) throws Exception {
            ImageWindow window = image.getWindow();
            if (window != null) window.toFront();

            Class<?> astroWindowClass = Class.forName("astroj.AstroStackWindow");
            if (astroWindowClass.isInstance(window)) {
                Class<?> aijUtilities = Class.forName("astroj.IJU");
                Method importRadec = aijUtilities.getMethod("openRaDecApertures", String.class);
                importRadec.invoke(null, radecFile.toString());
                return;
            }

            Overlay overlay = image.getOverlay() == null
                    ? new Overlay() : image.getOverlay().duplicate();
            for (Roi roi : overlay.toArray()) {
                String name = roi.getName();
                if (name != null && name.startsWith("AAVSO VSP aperture ")) {
                    overlay.remove(roi);
                }
            }

            addDirectRadecApertures(overlay);
            image.setOverlay(overlay);
            image.updateAndDraw();
            directAperturesImage = image;
        }

        private void addDirectRadecApertures(Overlay overlay) throws Exception {
            double radius = Prefs.get("aperture.radius", 20.0);
            int targetNumber = 0;
            int comparisonNumber = 0;
            for (VspStar star : stars) {
                if (!star.target && !star.selected) continue;
                double[] pixel = skyToPixel(star.raDegrees, star.decDegrees);
                OvalRoi aperture = new OvalRoi(
                        pixel[0] - radius, pixel[1] - radius, radius * 2, radius * 2);
                boolean targetAperture = star.target || star.control;
                String name = targetAperture
                        ? "T" + ++targetNumber : "C" + ++comparisonNumber;
                aperture.setName("AAVSO VSP aperture " + name);
                aperture.setStrokeColor(star.target ? Color.YELLOW
                        : star.control ? Color.CYAN : Color.GREEN);
                aperture.setStrokeWidth(2.0);
                overlay.add(aperture);
            }
        }

        private void refreshCurrentImage() {
            ImagePlus currentImage = WindowManager.getCurrentImage();
            if (currentImage == null || currentImage == image) return;
            image = currentImage;
            originalOverlay = copyOverlay(image);
            wcs = null;
            wcsImage = null;
            refreshOverlay();
        }

        private void savePng() {
            commitEdits();
            if (image == null) {
                image = WindowManager.getCurrentImage();
                originalOverlay = copyOverlay(image);
                wcs = null;
                wcsImage = null;
            }
            if (image == null) {
                showError(text("error.image.none"));
                return;
            }
            if (image.getOverlay() == null || image.getOverlay().size() == 0) {
                refreshOverlay();
            }
            if (image.getOverlay() == null || image.getOverlay().size() == 0) {
                showError(text("error.png.no.stars"));
                return;
            }
            JFileChooser chooser = saveChooser(text("chooser.save.marked.png"), "png",
                    appendFindingChartFilterSuffix(suggestedBaseName(), tableModel.getSelectedBand(),
                            noFilterChoice.label, includeFilterInPngName.isSelected()) + ".png");
            if (chooser.showSaveDialog(frame) != JFileChooser.APPROVE_OPTION) return;
            Path output = withExtension(chooser.getSelectedFile().toPath(), ".png");
            if (!confirmOverwrite(output)) return;
            image.updateImage();
            ImagePlus flattened = image.flatten();
            if (flattened == null) {
                showError(text("error.png.flatten"));
                return;
            }
            drawPngLegend(flattened);
            if (!new FileSaver(flattened).saveAsPng(output.toString())) {
                showError(text("error.png.save", output));
                return;
            }
            try {
                openInDefaultViewer(output);
                status.setText(text("status.png.saved", output));
            } catch (Exception exception) {
                showError(text("error.default.viewer.open", output, rootMessage(exception)));
            }
        }

        private void drawPngLegend(ImagePlus flattened) {
            ImageProcessor processor = flattened.getProcessor();
            double scale = annotationScale(flattened.getWidth(), flattened.getHeight());
            int margin = scaledPixels(8, scale);
            int panelWidth = scaledPixels(112, scale);
            int rowHeight = scaledPixels(17, scale);
            int panelHeight = rowHeight * 4 + margin;
            int x = flattened.getWidth() >= panelWidth + margin * 2 ? margin : 0;
            int y = flattened.getHeight() >= panelHeight + margin * 2 ? margin : 0;
            processor.setColor(Color.BLACK);
            processor.fillRect(x, y, panelWidth, panelHeight);
            processor.setColor(Color.WHITE);
            processor.drawRect(x, y, panelWidth - 1, panelHeight - 1);
            processor.setFont(new Font(Font.SANS_SERIF, Font.BOLD, scaledPixels(12, scale)));

            String[] labels = {
                    text("legend.target"), text("legend.comp"),
                    text("legend.check"), text("legend.unused")
            };
            Color[] colors = {Color.YELLOW, Color.GREEN, Color.CYAN, Color.RED};
            for (int i = 0; i < labels.length; i++) {
                int rowY = y + scaledPixels(5, scale) + i * rowHeight;
                processor.setColor(colors[i]);
                processor.fillOval(x + scaledPixels(7, scale), rowY + scaledPixels(2, scale),
                        scaledPixels(9, scale), scaledPixels(9, scale));
                processor.setColor(Color.WHITE);
                processor.drawString(labels[i], x + scaledPixels(23, scale),
                        rowY + scaledPixels(11, scale));
            }
        }

        private void openAndSaveChartImage() {
            if (chart.imageUri.isEmpty()) {
                showError(text("error.chart.image.url"));
                return;
            }
            JFileChooser chooser = saveChooser(text("chooser.save.chart"), "png",
                    suggestedBaseName() + text("filename.chart.suffix") + ".png");
            if (chooser.showSaveDialog(frame) != JFileChooser.APPROVE_OPTION) return;
            Path output = withExtension(chooser.getSelectedFile().toPath(), ".png");
            if (!confirmOverwrite(output)) return;
            status.setText(text("status.chart.downloading", chart.chartId));
            new SwingWorker<byte[], Void>() {
                @Override
                protected byte[] doInBackground() throws Exception {
                    return apiClient.downloadImage(chart.imageUri, language);
                }

                @Override
                protected void done() {
                    try {
                        Files.write(output, get());
                        openInDefaultViewer(output);
                        status.setText(text("status.chart.saved", output));
                    } catch (Exception exception) {
                        Throwable cause = exception.getCause() == null ? exception : exception.getCause();
                        showError(text("error.chart.download.open", rootMessage(
                                cause instanceof Exception ? (Exception) cause : exception)));
                    }
                }
            }.execute();
        }

        private void openInDefaultViewer(Path imagePath) throws IOException {
            if (!Desktop.isDesktopSupported()) {
                throw new IOException(text("error.desktop.open.unsupported"));
            }
            Desktop desktop = Desktop.getDesktop();
            if (!desktop.isSupported(Desktop.Action.OPEN)) {
                throw new IOException(text("error.desktop.open.unsupported"));
            }
            desktop.open(imagePath.toFile());
        }

        private void copyChartId() {
            copyTextToClipboard(chart.chartId, text("label.chart.id"));
        }

        private void copySelectedCell() {
            int row = table.getSelectedRow();
            int column = table.getSelectedColumn();
            if (row < 0 || column < 0) return;
            Object value = table.getValueAt(row, column);
            int modelColumn = table.convertColumnIndexToModel(column);
            copyTextToClipboard(value == null ? "" : value.toString(),
                    table.getModel().getColumnName(modelColumn));
        }

        private void pasteClipboardToSelectedCell() {
            int row = table.getSelectedRow();
            int column = table.getSelectedColumn();
            if (row < 0 || column < 0) return;
            int modelRow = table.convertRowIndexToModel(row);
            int modelColumn = table.convertColumnIndexToModel(column);
            if (modelColumn != tableModel.getCommentColumn()
                    || !tableModel.isCellEditable(modelRow, modelColumn)) return;
            try {
                Object value = Toolkit.getDefaultToolkit().getSystemClipboard()
                        .getData(DataFlavor.stringFlavor);
                tableModel.setValueAt(value == null ? "" : value.toString(), modelRow, modelColumn);
            } catch (IOException | UnsupportedFlavorException | HeadlessException
                     | IllegalStateException | SecurityException exception) {
                showError(text("error.clipboard.paste", exception.getMessage()));
            }
        }

        private void copyTextToClipboard(String value, String description) {
            try {
                Toolkit.getDefaultToolkit().getSystemClipboard()
                        .setContents(new StringSelection(value), null);
                status.setText(text("status.clipboard.copied", description, value));
            } catch (HeadlessException | IllegalStateException | SecurityException exception) {
                showError(text("error.clipboard.copy", description, exception.getMessage()));
            }
        }

        private String suggestedBaseName() {
            String starName = safeFilePart(targetStarName());
            String chartId = safeFilePart(chart.chartId);
            if (starName.isEmpty()) starName = text("filename.star");
            if (chartId.isEmpty()) chartId = text("filename.no.chart.id");
            return starName + "_" + chartId;
        }

        private String suggestedRadecBaseName() {
            return appendRadecFilterSuffix(suggestedBaseName(), tableModel.getSelectedBand(),
                    text("filename.no.filter"));
        }

        private String targetStarName() {
            for (VspStar star : stars) {
                if (star.target) return star.name;
            }
            return "";
        }

        private static JFileChooser saveChooser(String title, String extension, String suggestedName) {
            JFileChooser chooser = newFileChooser();
            chooser.setDialogTitle(title);
            chooser.setFileFilter(new FileNameExtensionFilter(extension.toUpperCase(Locale.ROOT), extension));
            chooser.setSelectedFile(new File(chooser.getCurrentDirectory(), suggestedName));
            return chooser;
        }

        private static JFileChooser newFileChooser() {
            return new JFileChooser(new File(System.getProperty("user.home", ".")));
        }

        private static Path withExtension(Path path, String extension) {
            return path.toString().toLowerCase(Locale.ROOT).endsWith(extension)
                    ? path : path.resolveSibling(path.getFileName() + extension);
        }

        private boolean confirmOverwrite(Path output) {
            if (!Files.exists(output)) return true;
            return JOptionPane.showConfirmDialog(frame,
                    text("overwrite.prompt", output),
                    text("chooser.save.overwrite.title"),
                    JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION;
        }

        private static Overlay copyOverlay(ImagePlus source) {
            return source == null || source.getOverlay() == null ? null : source.getOverlay().duplicate();
        }

        private void commitEdits() {
            if (table.isEditing()) table.getCellEditor().stopCellEditing();
        }

        private void showError(String message) {
            JOptionPane.showMessageDialog(frame, message,
                    text("error.dialog.title"), JOptionPane.ERROR_MESSAGE);
        }

        private static String rootMessage(Exception exception) {
            Throwable cause = exception.getCause();
            return cause == null || cause.getMessage() == null ? exception.getMessage() : cause.getMessage();
        }

    }

    private static String loadPluginVersion() {
        return loadPluginProperty("plugin.version");
    }

    private static String loadPluginProperty(String propertyName) {
        Properties properties = new Properties();
        InputStream input = AavsoVspPlugin.class.getResourceAsStream("/plugin.properties");
        if (input == null) {
            throw new IllegalStateException("Could not find plugin.properties");
        }
        try (InputStream resource = input) {
            properties.load(resource);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not load plugin properties", exception);
        }
        String value = properties.getProperty(propertyName);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("The plugin property is missing: " + propertyName);
        }
        return value;
    }

    static final class StarTableModel extends AbstractTableModel {
        private final List<VspStar> stars;
        private final List<String> availableBands;
        private String selectedBand;
        private int commentColumn;
        private PluginLanguage language;
        private String[] columns;

        StarTableModel(List<VspStar> stars, PluginLanguage language) {
            this.stars = new ArrayList<>(stars);
            this.availableBands = collectAvailableBands(this.stars);
            this.selectedBand = "";
            this.language = language;
            updateColumns();
        }

        private static List<String> collectAvailableBands(List<VspStar> stars) {
            List<String> bands = new ArrayList<>();
            for (VspStar star : stars) {
                if (star.target) continue;
                addAvailableBands(bands, star.bandMagnitudes.keySet());
                addAvailableBands(bands, star.bandErrors.keySet());
            }
            if (bands.isEmpty()) {
                for (VspStar star : stars) {
                    addAvailableBands(bands, star.bandMagnitudes.keySet());
                    addAvailableBands(bands, star.bandErrors.keySet());
                }
            }
            if (bands.isEmpty()) bands.add("V");
            return bands;
        }

        private static void addAvailableBands(List<String> bands, Iterable<String> candidates) {
            for (String candidate : candidates) {
                if ("B-V".equalsIgnoreCase(candidate)) continue;
                boolean alreadyAvailable = false;
                for (String band : bands) {
                    if (band.equalsIgnoreCase(candidate)) {
                        alreadyAvailable = true;
                        break;
                    }
                }
                if (!alreadyAvailable) bands.add(candidate);
            }
        }

        private void updateColumns() {
            List<String> headers = new ArrayList<>();
            headers.add(language.get("table.active"));
            headers.add(language.get("table.check"));
            headers.add(language.get("table.type"));
            headers.add(language.get("table.aij"));
            headers.add(language.get("table.vsp.label"));
            headers.add(language.get("table.auid"));
            headers.add(language.get("table.ra"));
            headers.add(language.get("table.dec"));
            headers.add(selectedBand.isEmpty()
                    ? language.get("table.band.mag.none")
                    : language.get("table.band.mag", selectedBand));
            headers.add(selectedBand.isEmpty()
                    ? language.get("table.band.error.none")
                    : language.get("table.band.error", selectedBand));
            headers.add(language.get("table.bv.index"));
            this.commentColumn = headers.size();
            headers.add(language.get("table.comment"));
            this.columns = headers.toArray(new String[0]);
        }

        List<String> getAvailableBands() {
            return new ArrayList<>(availableBands);
        }

        String getSelectedBand() {
            return selectedBand;
        }

        void setSelectedBand(String band) {
            if (band != null && band.isEmpty()) {
                if (selectedBand.isEmpty()) return;
                selectedBand = "";
                updateColumns();
                fireTableStructureChanged();
                return;
            }
            for (String availableBand : availableBands) {
                if (!availableBand.equalsIgnoreCase(band)) continue;
                if (selectedBand.equals(availableBand)) return;
                selectedBand = availableBand;
                updateColumns();
                fireTableStructureChanged();
                return;
            }
            throw new IllegalArgumentException("Unavailable filter: " + band);
        }

        void setLanguage(PluginLanguage language) {
            if (this.language == language) return;
            this.language = language;
            updateColumns();
            fireTableStructureChanged();
        }

        int getCommentColumn() {
            return commentColumn;
        }

        boolean hasComparisonStars() {
            for (VspStar star : stars) {
                if (!star.target) return true;
            }
            return false;
        }

        boolean areAllComparisonsSelected() {
            boolean hasComparisons = false;
            for (VspStar star : stars) {
                if (star.target) continue;
                hasComparisons = true;
                if (!star.selected) return false;
            }
            return hasComparisons;
        }

        void setAllComparisonsSelected(boolean selected) {
            boolean changed = false;
            for (VspStar star : stars) {
                if (star.target) continue;
                if (star.selected != selected || (!selected && star.control)) changed = true;
                star.selected = selected;
                if (!selected) star.control = false;
            }
            if (changed && !stars.isEmpty()) fireTableRowsUpdated(0, stars.size() - 1);
        }

        @Override
        public int getRowCount() {
            return stars.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int column) {
            return columns[column];
        }

        @Override
        public Class<?> getColumnClass(int column) {
            return column == 0 || column == 1 ? Boolean.class : String.class;
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            VspStar star = stars.get(rowIndex);
            switch (columnIndex) {
                case 0: return star.selected;
                case 1: return star.control;
                case 2: return star.target ? language.get("type.target")
                        : !star.selected ? language.get("type.unused")
                        : star.control ? language.get("type.check") : language.get("type.comp");
                case 3: return aijLabel(rowIndex);
                case 4: return star.target ? star.name : star.displayLabel(rowIndex + 1);
                case 5: return star.auid;
                case 6: return RadecFileWriter.formatRa(star.raDegrees);
                case 7: return RadecFileWriter.formatDec(star.decDegrees);
                default:
                    if (selectedBand.isEmpty() && (columnIndex == 8 || columnIndex == 9)) return "";
                    if (columnIndex == 8) return formatMagnitude(star.magnitudeForBand(selectedBand));
                    if (columnIndex == 9) return formatMagnitude(star.errorForBand(selectedBand));
                    if (columnIndex == 10) return formatMagnitude(star.magnitudeForBand("B-V"));
                    if (columnIndex == commentColumn) return star.comment;
                    throw new IndexOutOfBoundsException("Column " + columnIndex);
            }
        }

        private String aijLabel(int rowIndex) {
            VspStar star = stars.get(rowIndex);
            if (star.target) return "T1";
            if (!star.selected) return "-";
            int comparisonNumber = 2;
            for (int i = 0; i < rowIndex; i++) {
                VspStar preceding = stars.get(i);
                if (!preceding.target && preceding.selected) comparisonNumber++;
            }
            return (star.control ? "T" : "C") + comparisonNumber;
        }

        private static String formatMagnitude(double magnitude) {
            return Double.isFinite(magnitude) ? String.format(Locale.US, "%.3f", magnitude) : "";
        }

        @Override
        public boolean isCellEditable(int rowIndex, int columnIndex) {
            if (columnIndex == 0) return !stars.get(rowIndex).target;
            if (columnIndex == 1) return !stars.get(rowIndex).target;
            return columnIndex == commentColumn;
        }

        @Override
        public void setValueAt(Object value, int rowIndex, int columnIndex) {
            VspStar star = stars.get(rowIndex);
            if (columnIndex == 0 && !star.target && value instanceof Boolean) {
                star.selected = (Boolean) value;
                if (!star.selected) star.control = false;
                fireTableRowsUpdated(0, stars.size() - 1);
                return;
            } else if (columnIndex == 1 && !star.target && value instanceof Boolean) {
                boolean selectedAsControl = (Boolean) value;
                if (selectedAsControl) {
                    for (VspStar candidate : stars) candidate.control = false;
                    star.control = true;
                    star.selected = true;
                } else {
                    star.control = false;
                }
                fireTableRowsUpdated(0, stars.size() - 1);
                return;
            } else if (columnIndex == commentColumn) {
                star.comment = value == null ? "" : value.toString();
            } else {
                return;
            }
            fireTableCellUpdated(rowIndex, columnIndex);
        }
    }
}