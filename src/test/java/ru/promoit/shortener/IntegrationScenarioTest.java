package ru.promoit.shortener;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ru.promoit.shortener.config.AppConfig;
import ru.promoit.shortener.model.ShortLink;
import ru.promoit.shortener.repository.InMemoryLinkRepository;
import ru.promoit.shortener.repository.LinkRepository;
import ru.promoit.shortener.service.BrowserOpener;
import ru.promoit.shortener.service.LinkCleanupScheduler;
import ru.promoit.shortener.service.UrlShortenerService;
import ru.promoit.shortener.service.UrlShortenerService.ExpiredLinkInfo;
import ru.promoit.shortener.service.UrlShortenerService.OpenResult;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Интеграционные тесты (сквозные сценарии).
 */
class IntegrationScenarioTest {

    private AppConfig config;
    private InMemoryLinkRepository repository;
    private Clock clock;
    private BrowserOpener browserOpener;
    private UrlShortenerService service;

    private static class FakeBrowserOpener implements BrowserOpener {
        @Override
        public boolean isDesktopSupported() {
            return true;
        }

        @Override
        public boolean openUrl(String url) {
            return true;
        }
    }

    @BeforeEach
    void setUp() {
        config = new AppConfig("clck.ru/", 6, 86400L, 10, 15);
        repository = new InMemoryLinkRepository();
        clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneId.of("UTC"));
        browserOpener = new FakeBrowserOpener();
        service = new UrlShortenerService(config, repository, clock, browserOpener);
    }

    @Test
    @DisplayName("Интеграция: фоновое автоудаление протухших ссылок через LinkCleanupScheduler")
    void testBackgroundCleanup() throws InterruptedException {
        // Создаём ссылку с коротким TTL
        config = new AppConfig("clck.ru/", 6, 1L, 10, 15);
        service = new UrlShortenerService(config, repository, clock, browserOpener);
        
        String url = "https://example.com/test";
        String shortUrl = service.createShortLink(url, 5, "user");
        String code = shortUrl.substring("clck.ru/".length());
        
        // Проверяем, что ссылка существует
        assertNotNull(repository.getByShortCode(code));
        
        // Сдвигаем часы на 2 секунды
        Clock futureClock = Clock.fixed(clock.instant().plusSeconds(2), ZoneId.of("UTC"));
        UrlShortenerService futureService = new UrlShortenerService(config, repository, futureClock, browserOpener);
        
        // Запускаем планировщик
        LinkCleanupScheduler scheduler = new LinkCleanupScheduler(futureService, 1);
        scheduler.start();
        
        // Ждём выполнения задачи очистки
        Thread.sleep(2000);
        
        // Проверяем, что ссылка удалена
        assertNull(repository.getByShortCode(code));
        
        scheduler.stop();
    }

    @Test
    @DisplayName("Интеграция: чтение настроек из реального config.properties")
    void testRealConfigLoading() throws Exception {
        AppConfig realConfig = AppConfig.load(null);
        assertNotNull(realConfig);
        assertEquals("clck.ru/", realConfig.getBaseUrl());
        assertEquals(6, realConfig.getCodeLength());
        assertEquals(86400L, realConfig.getDefaultTtlSeconds());
        assertEquals(10, realConfig.getDefaultMaxClicks());
        assertEquals(15, realConfig.getCleanupIntervalSeconds());
    }

    @Test
    @DisplayName("Интеграция: полный цикл создания, открытия, редактирования и удаления")
    void testFullLifecycle() {
        String url = "https://example.com/lifecycle";
        String owner = "owner-uuid";
        
        // Создание
        String shortUrl = service.createShortLink(url, 3, owner);
        String code = shortUrl.substring("clck.ru/".length());
        assertNotNull(repository.getByShortCode(code));
        
        // Открытие (первый переход)
        OpenResult r1 = service.openShortLink(code);
        assertTrue(r1.isSuccess());
        assertEquals(1, repository.getByShortCode(code).getClickCount());
        
        // Редактирование лимита
        boolean edited = service.editMaxClicks(code, 5, owner);
        assertTrue(edited);
        assertEquals(5, repository.getByShortCode(code).getMaxClicks());
        
        // Удаление
        boolean deleted = service.deleteShortLink(code, owner);
        assertTrue(deleted);
        assertNull(repository.getByShortCode(code));
    }

    @Test
    @DisplayName("Интеграция: проверка потокобезопасности репозитория")
    void testThreadSafety() throws InterruptedException {
        int threadCount = 10;
        Thread[] threads = new Thread[threadCount];
        
        for (int i = 0; i < threadCount; i++) {
            final int idx = i;
            threads[i] = new Thread(() -> {
                service.createShortLink("https://example.com/" + idx, 5, "user-" + idx);
            });
        }
        
        for (Thread t : threads) {
            t.start();
        }
        
        for (Thread t : threads) {
            t.join();
        }
        
        assertEquals(threadCount, repository.size());
    }

    @Test
    @DisplayName("Интеграция: проверка извлечения кода из разных форматов URL")
    void testCodeExtraction() {
        String url = "https://example.com/test";
        String shortUrl = service.createShortLink(url, 5, "user");
        String code = shortUrl.substring("clck.ru/".length());
        
        // Тестирование различных форматов
        OpenResult r1 = service.openShortLink(code);
        assertTrue(r1.isSuccess());
        
        OpenResult r2 = service.openShortLink(shortUrl);
        assertTrue(r2.isSuccess());
        
        OpenResult r3 = service.openShortLink("http://" + shortUrl);
        assertTrue(r3.isSuccess());
        
        OpenResult r4 = service.openShortLink("https://" + shortUrl);
        assertTrue(r4.isSuccess());
    }

    @Test
    @DisplayName("Интеграция: проверка уведомлений о просроченных ссылках")
    void testExpiredNotifications() {
        config = new AppConfig("clck.ru/", 6, 1L, 10, 15);
        service = new UrlShortenerService(config, repository, clock, browserOpener);
        
        String url = "https://example.com/test";
        String shortUrl = service.createShortLink(url, 5, "user");
        String code = shortUrl.substring("clck.ru/".length());
        
        // Сдвигаем часы
        Clock futureClock = Clock.fixed(clock.instant().plusSeconds(2), ZoneId.of("UTC"));
        UrlShortenerService futureService = new UrlShortenerService(config, repository, futureClock, browserOpener);
        
        OpenResult result = futureService.openShortLink(code);
        assertFalse(result.isSuccess());
        assertTrue(result.isExpired());
        assertTrue(result.getMessage().contains("истекла по времени жизни"));
    }

    @Test
    @DisplayName("Интеграция: проверка очистки просроченных ссылок")
    void testCleanupExpiredLinks() {
        config = new AppConfig("clck.ru/", 6, 1L, 10, 15);
        service = new UrlShortenerService(config, repository, clock, browserOpener);
        
        String url1 = "https://example.com/1";
        String url2 = "https://example.com/2";
        
        String shortUrl1 = service.createShortLink(url1, 5, "user1");
        String shortUrl2 = service.createShortLink(url2, 5, "user2");
        String code1 = shortUrl1.substring("clck.ru/".length());
        String code2 = shortUrl2.substring("clck.ru/".length());
        
        // Сдвигаем часы
        Clock futureClock = Clock.fixed(clock.instant().plusSeconds(2), ZoneId.of("UTC"));
        UrlShortenerService futureService = new UrlShortenerService(config, repository, futureClock, browserOpener);
        
        List<ExpiredLinkInfo> expired = futureService.cleanupExpiredLinks();
        assertEquals(2, expired.size());
        assertNull(repository.getByShortCode(code1));
        assertNull(repository.getByShortCode(code2));
    }

    @Test
    @DisplayName("Интеграция: проверка прав доступа при редактировании и удалении")
    void testAccessControl() {
        String url = "https://example.com/test";
        String owner = "owner-uuid";
        String other = "other-uuid";
        
        String shortUrl = service.createShortLink(url, 5, owner);
        String code = shortUrl.substring("clck.ru/".length());
        
        // Редактирование другим пользователем
        assertThrows(SecurityException.class, () -> {
            service.editMaxClicks(code, 10, other);
        });
        
        // Удаление другим пользователем
        assertThrows(SecurityException.class, () -> {
            service.deleteShortLink(code, other);
        });
        
        // Владелец может редактировать
        assertTrue(service.editMaxClicks(code, 10, owner));
        
        // Владелец может удалить
        assertTrue(service.deleteShortLink(code, owner));
    }

    @Test
    @DisplayName("Интеграция: проверка валидации URL при создании")
    void testUrlValidation() {
        assertThrows(IllegalArgumentException.class, () -> {
            service.createShortLink("", 5, "user");
        });
        
        assertThrows(IllegalArgumentException.class, () -> {
            service.createShortLink("   ", 5, "user");
        });
        
        assertThrows(IllegalArgumentException.class, () -> {
            service.createShortLink("example.com", 5, "user");
        });
        
        assertThrows(IllegalArgumentException.class, () -> {
            service.createShortLink("ftp://example.com", 5, "user");
        });
    }

    @Test
    @DisplayName("Интеграция: проверка валидации maxClicks при создании")
    void testMaxClicksValidation() {
        assertThrows(IllegalArgumentException.class, () -> {
            service.createShortLink("https://example.com", 0, "user");
        });
        
        assertThrows(IllegalArgumentException.class, () -> {
            service.createShortLink("https://example.com", -1, "user");
        });
    }

    @Test
    @DisplayName("Интеграция: проверка открытия несуществующей ссылки")
    void testOpenNonExistent() {
        OpenResult result = service.openShortLink("nonexistent-code");
        assertFalse(result.isSuccess());
        assertTrue(result.getMessage().contains("не найдена"));
    }

    @Test
    @DisplayName("Интеграция: проверка списка ссылок пользователя")
    void testUserLinksList() {
        String user = "user-uuid";
        service.createShortLink("https://example.com/1", 5, user);
        service.createShortLink("https://example.com/2", 3, user);
        
        List<ShortLink> links = service.getUserLinks(user);
        assertEquals(2, links.size());
        
        // Другой пользователь не видит эти ссылки
        List<ShortLink> otherLinks = service.getUserLinks("other-user");
        assertEquals(0, otherLinks.size());
    }

    @Test
    @DisplayName("Интеграция: проверка разблокировки ссылки после увеличения лимита")
    void testUnblockAfterLimitIncrease() {
        String url = "https://example.com/test";
        String owner = "owner-uuid";
        
        String shortUrl = service.createShortLink(url, 1, owner);
        String code = shortUrl.substring("clck.ru/".length());
        
        // Исчерпываем лимит
        OpenResult r1 = service.openShortLink(code);
        assertTrue(r1.isSuccess());
        
        OpenResult blocked = service.openShortLink(code);
        assertFalse(blocked.isSuccess());
        assertTrue(blocked.getMessage().contains("Исчерпан лимит"));
        
        // Увеличиваем лимит
        service.editMaxClicks(code, 5, owner);
        
        // Теперь переход работает
        OpenResult unblocked = service.openShortLink(code);
        assertTrue(unblocked.isSuccess());
    }

    @Test
    @DisplayName("Интеграция: проверка, что разные пользователи получают разные ссылки на один URL")
    void testDifferentUsersDifferentCodes() {
        String url = "https://example.com/same";
        String user1 = "user-1";
        String user2 = "user-2";
        
        String link1 = service.createShortLink(url, 5, user1);
        String link2 = service.createShortLink(url, 5, user2);
        
        assertNotEquals(link1, link2);
        
        String code1 = link1.substring("clck.ru/".length());
        String code2 = link2.substring("clck.ru/".length());
        
        assertNotEquals(code1, code2);
    }

    @Test
    @DisplayName("Интеграция: параллельные переходы не превышают лимит и не теряют счётчик")
    void testConcurrentClicksRespectLimit() throws InterruptedException {
        int maxClicks = 5;
        int threadCount = 32;
        String shortUrl = service.createShortLink("https://example.com/race", maxClicks, "owner");
        String code = shortUrl.substring("clck.ru/".length());

        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threadCount);
        AtomicInteger successes = new AtomicInteger();

        for (int i = 0; i < threadCount; i++) {
            new Thread(() -> {
                try {
                    start.await();
                    if (service.openShortLink(code).isSuccess()) {
                        successes.incrementAndGet();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            }).start();
        }

        start.countDown();
        assertTrue(done.await(10, TimeUnit.SECONDS), "Потоки не завершились вовремя");

        assertEquals(maxClicks, successes.get(),
                "Успешных переходов должно быть ровно maxClicks");
        assertEquals(maxClicks, repository.getByShortCode(code).getClickCount(),
                "Счётчик не должен превышать лимит");
    }

    @Test
    @DisplayName("Интеграция: проверка автоматического создания UUID при первом создании ссылки")
    void testAutoUuidGeneration() {
        // Пользователь не авторизован (null)
        String shortUrl = service.createShortLink("https://example.com/test", 5, null);
        assertNotNull(shortUrl);
        
        String code = shortUrl.substring("clck.ru/".length());
        ShortLink link = repository.getByShortCode(code);
        assertNotNull(link.getOwnerId());
        assertFalse(link.getOwnerId().isEmpty());
    }
}
