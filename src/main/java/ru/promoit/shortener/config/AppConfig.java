package ru.promoit.shortener.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

/**
 * Класс конфигурации приложения. Загружает параметры из config.properties с валидацией.
 */
public class AppConfig {

    private String baseUrl;
    private int codeLength;
    private long defaultTtlSeconds;
    private int defaultMaxClicks;
    private int cleanupIntervalSeconds;

    /**
     * Загружает конфигурацию из classpath или из указанного пути.
     * Путь может быть как каталогом, содержащим {@code config.properties},
     * так и путём к самому файлу конфигурации.
     *
     * @param configPath путь к каталогу/файлу конфигурации или {@code null} для classpath
     */
    public static AppConfig load(String configPath) throws IOException {
        Properties props = new Properties();

        if (configPath == null) {
            try (InputStream inputStream = AppConfig.class.getClassLoader()
                    .getResourceAsStream("config.properties")) {
                if (inputStream == null) {
                    // Если файл не найден в classpath, используются встроенные значения
                    props.put("app.base-url", "clck.ru/");
                    props.put("app.code-length", "6");
                    props.put("app.default-ttl-seconds", "86400");
                    props.put("app.default-max-clicks", "10");
                    props.put("app.cleanup-interval-seconds", "15");
                } else {
                    loadProperties(props, inputStream);
                }
            }
            return new AppConfig(props);
        }

        Path path = Paths.get(configPath);
        if (Files.isDirectory(path)) {
            path = path.resolve("config.properties");
        }
        if (!Files.isRegularFile(path)) {
            throw new IOException("Config file not found: " + path.toAbsolutePath());
        }

        try (InputStream inputStream = Files.newInputStream(path)) {
            loadProperties(props, inputStream);
        }
        return new AppConfig(props);
    }

    private static void loadProperties(Properties props, InputStream inputStream) throws IOException {
        byte[] bytes = inputStream.readAllBytes();
        int offset = 0;
        if (bytes.length >= 3
                && bytes[0] == (byte) 0xEF
                && bytes[1] == (byte) 0xBB
                && bytes[2] == (byte) 0xBF) {
            offset = 3;
        }
        String content = new String(bytes, offset, bytes.length - offset, StandardCharsets.UTF_8);
        props.load(new StringReader(content));
    }

    public AppConfig() {
        this.baseUrl = "clck.ru/";
        this.codeLength = 6;
        this.defaultTtlSeconds = 86400L;
        this.defaultMaxClicks = 10;
        this.cleanupIntervalSeconds = 15;
    }

    public AppConfig(String baseUrl, int codeLength, long defaultTtlSeconds, int defaultMaxClicks, int cleanupIntervalSeconds) {
        this.baseUrl = baseUrl;
        this.codeLength = codeLength;
        this.defaultTtlSeconds = defaultTtlSeconds;
        this.defaultMaxClicks = defaultMaxClicks;
        this.cleanupIntervalSeconds = cleanupIntervalSeconds;
    }

    private AppConfig(Properties props) {
        this.baseUrl = validateString(props.getProperty("app.base-url"), 
                    "app.base-url", "clck.ru/");
        this.codeLength = Integer.parseInt(validateNumber(props.getProperty("app.code-length"), 
                    "app.code-length", 1, 20));
        this.defaultTtlSeconds = Long.parseLong(validateNumber(props.getProperty("app.default-ttl-seconds"), 
                    "app.default-ttl-seconds", 1, 31536000)); // 1 сек - 1 год
        this.defaultMaxClicks = Integer.parseInt(validateNumber(props.getProperty("app.default-max-clicks"), 
                    "app.default-max-clicks", 1, 1000));
        this.cleanupIntervalSeconds = Integer.parseInt(validateNumber(props.getProperty("app.cleanup-interval-seconds"), 
                    "app.cleanup-interval-seconds", 1, 86400));
    }

    private String validateString(String value, String propName, String defaultValue) {
        if (value == null || value.trim().isEmpty()) {
            return defaultValue;
        }
        return value.trim();
    }

    private String validateNumber(String value, String propName, int min, int max) {
        if (value == null) {
            throw new NumberFormatException("Значение null для " + propName);
        }
        
        int num = Integer.parseInt(value.trim());
        if (num < min) {
            throw new NumberFormatException(
                propName + " не меньше " + min + ", получено: " + num);
        }
        if (num > max) {
            throw new NumberFormatException(
                propName + " должно быть от " + max + ", получено: " + num);
        }
        return value.trim();
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public int getCodeLength() {
        return codeLength;
    }

    public long getDefaultTtlSeconds() {
        return defaultTtlSeconds;
    }

    public int getDefaultMaxClicks() {
        return defaultMaxClicks;
    }

    public int getCleanupIntervalSeconds() {
        return cleanupIntervalSeconds;
    }

    @Override
    public String toString() {
        return "AppConfig{" +
                "baseUrl='" + baseUrl + '\'' +
                ", codeLength=" + codeLength +
                ", defaultTtlSeconds=" + defaultTtlSeconds +
                ", defaultMaxClicks=" + defaultMaxClicks +
                ", cleanupIntervalSeconds=" + cleanupIntervalSeconds +
                '}';
    }
}
