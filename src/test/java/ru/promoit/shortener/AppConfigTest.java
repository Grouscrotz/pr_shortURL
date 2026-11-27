package ru.promoit.shortener;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.promoit.shortener.config.AppConfig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты загрузки конфигурации из внешнего файла и каталога.
 */
class AppConfigTest {

    @TempDir
    Path tempDir;

    private Path writeConfig(String fileName) throws IOException {
        Path file = tempDir.resolve(fileName);
        Files.writeString(file, String.join("\n",
                "app.base-url=https://sho.rt/",
                "app.code-length=7",
                "app.default-ttl-seconds=5",
                "app.default-max-clicks=3",
                "app.cleanup-interval-seconds=1"
        ));
        return file;
    }

    private void assertCustomValues(AppConfig config) {
        assertEquals("https://sho.rt/", config.getBaseUrl());
        assertEquals(7, config.getCodeLength());
        assertEquals(5L, config.getDefaultTtlSeconds());
        assertEquals(3, config.getDefaultMaxClicks());
        assertEquals(1, config.getCleanupIntervalSeconds());
    }

    @Test
    @DisplayName("Загрузка конфигурации по пути к каталогу с config.properties")
    void testLoadFromDirectory() throws Exception {
        writeConfig("config.properties");
        assertCustomValues(AppConfig.load(tempDir.toString()));
    }

    @Test
    @DisplayName("Загрузка конфигурации по прямому пути к файлу")
    void testLoadFromFile() throws Exception {
        Path file = writeConfig("custom.properties");
        assertCustomValues(AppConfig.load(file.toString()));
    }

    @Test
    @DisplayName("Короткий TTL (5 секунд) допустим в конфигурационном файле")
    void testShortTtlIsAllowed() throws Exception {
        Path file = writeConfig("config.properties");
        assertEquals(5L, AppConfig.load(file.toString()).getDefaultTtlSeconds());
    }

    @Test
    @DisplayName("Некорректное значение TTL в конфигурации отклоняется")
    void testInvalidTtlRejected() throws Exception {
        Path file = tempDir.resolve("config.properties");
        Files.writeString(file, String.join("\n",
                "app.base-url=https://sho.rt/",
                "app.code-length=7",
                "app.default-ttl-seconds=0",
                "app.default-max-clicks=3",
                "app.cleanup-interval-seconds=1"
        ));
        NumberFormatException error = assertThrows(NumberFormatException.class,
                () -> AppConfig.load(file.toString()));
        assertTrue(error.getMessage().contains("app.default-ttl-seconds"));
    }

    @Test
    @DisplayName("Отсутствующий файл конфигурации приводит к IOException")
    void testMissingConfigRejected() {
        assertThrows(IOException.class,
                () -> AppConfig.load(tempDir.resolve("missing.properties").toString()));
    }
}
