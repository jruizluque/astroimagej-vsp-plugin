package ar.joaquin.aavso.vsp;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

final class PluginLanguage {
    private static final String RESOURCE_PATH = "/ar/joaquin/aavso/vsp/i18n/";
    private static final Properties LANGUAGE_CONFIG = load("languages.properties");
    private static final String DEFAULT_CODE = required(LANGUAGE_CONFIG, "default");
    private static final Properties DEFAULT_MESSAGES = load("messages_" + DEFAULT_CODE + ".properties");
    private static final List<PluginLanguage> AVAILABLE = loadLanguages();
    static final PluginLanguage DEFAULT = find(DEFAULT_CODE);

    private final String code;
    private final String displayName;
    private final Properties messages;

    private PluginLanguage(String code, String displayName, Properties messages) {
        this.code = code;
        this.displayName = displayName;
        this.messages = messages;
    }

    static List<PluginLanguage> available() {
        return AVAILABLE;
    }

    static PluginLanguage forCode(String code) {
        return find(code);
    }

    String get(String key, Object... arguments) {
        String pattern = messages.getProperty(key);
        if (pattern == null) pattern = DEFAULT_MESSAGES.getProperty(key);
        if (pattern == null) throw new IllegalArgumentException("Missing translation key: " + key);
        return new MessageFormat(pattern, Locale.ROOT).format(arguments);
    }

    @Override
    public String toString() {
        return displayName;
    }

    private static List<PluginLanguage> loadLanguages() {
        String configuredCodes = required(LANGUAGE_CONFIG, "languages");
        List<PluginLanguage> languages = new ArrayList<>();
        for (String code : configuredCodes.split(",")) {
            String normalizedCode = code.trim();
            if (normalizedCode.isEmpty()) continue;
            String displayName = required(LANGUAGE_CONFIG, "language." + normalizedCode);
            Properties messages = normalizedCode.equals(DEFAULT_CODE)
                    ? DEFAULT_MESSAGES : load("messages_" + normalizedCode + ".properties");
            languages.add(new PluginLanguage(normalizedCode, displayName, messages));
        }
        if (languages.isEmpty()) throw new IllegalStateException("No plugin languages are configured.");
        return Collections.unmodifiableList(languages);
    }

    private static PluginLanguage find(String code) {
        for (PluginLanguage language : AVAILABLE) {
            if (language.code.equals(code)) return language;
        }
        throw new IllegalStateException("The default plugin language is not listed: " + code);
    }

    private static String required(Properties properties, String key) {
        String value = properties.getProperty(key);
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalStateException("Missing language configuration value: " + key);
        }
        return value.trim();
    }

    private static Properties load(String fileName) {
        String resource = RESOURCE_PATH + fileName;
        try (InputStream stream = PluginLanguage.class.getResourceAsStream(resource)) {
            if (stream == null) throw new IllegalStateException("Missing language resource: " + resource);
            Properties properties = new Properties();
            properties.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
            return properties;
        } catch (IOException exception) {
            throw new IllegalStateException("Could not load language resource: " + resource, exception);
        }
    }
}
