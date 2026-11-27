package ru.promoit.shortener;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import ru.promoit.shortener.config.AppConfig;
import ru.promoit.shortener.model.ShortLink;
import ru.promoit.shortener.repository.InMemoryLinkRepository;
import ru.promoit.shortener.repository.LinkRepository;
import ru.promoit.shortener.service.BrowserOpener;
import ru.promoit.shortener.service.UrlShortenerService;
import ru.promoit.shortener.service.UrlShortenerService.OpenResult;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit-тесты для UrlShortenerService.
 */
class UrlShortenerServiceTest {

    private AppConfig config;
    private LinkRepository repository;
    private Clock clock;
    private BrowserOpener browserOpener;
    private UrlShortenerService service;

    // Фейковый BrowserOpener для тестов
    private static class FakeBrowserOpener implements BrowserOpener {
        public boolean lastOpened = false;
        public String lastUrl = null;
        public boolean desktopSupported = true;

        @Override
        public boolean isDesktopSupported() {
            return desktopSupported;
        }

        @Override
        public boolean openUrl(String url) {
            lastOpened = true;
            lastUrl = url;
            return true;
        }
    }

    private FakeBrowserOpener fakeBrowser;

    @BeforeEach
    void setUp() {
        config = new AppConfig("clck.ru/", 6, 86400L, 10, 15);
        repository = new InMemoryLinkRepository();
        clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneId.of("UTC"));
        fakeBrowser = new FakeBrowserOpener();
        browserOpener = fakeBrowser;
        service = new UrlShortenerService(config, repository, clock, browserOpener);
    }

    @Test
    @DisplayName("Создание короткой ссылки и корректный формат результата")
    void testCreateShortLink() {
        String url = "https://www.baeldung.com/java-9-http-client";
        String result = service.createShortLink(url, null, null);
        
        assertNotNull(result);
        assertTrue(result.startsWith("clck.ru/"));
        assertEquals(6 + "clck.ru/".length(), result.length());
        
        // Проверяем, что ссылка сохранена в репозитории
        String code = result.substring("clck.ru/".length());
        ShortLink link = repository.getByShortCode(code);
        assertNotNull(link);
        assertEquals(url, link.getOriginalUrl());
    }

    @Test
    @DisplayName("Генерация разных коротких ссылок при сокращении одного и того же URL двумя разными пользователями")
    void testDifferentUsersDifferentLinks() {
        String url = "https://example.com/test";
        String user1 = "user-uuid-1";
        String user2 = "user-uuid-2";
        
        String link1 = service.createShortLink(url, null, user1);
        String link2 = service.createShortLink(url, null, user2);
        
        assertNotEquals(link1, link2);
        
        String code1 = link1.substring("clck.ru/".length());
        String code2 = link2.substring("clck.ru/".length());
        
        ShortLink sl1 = repository.getByShortCode(code1);
        ShortLink sl2 = repository.getByShortCode(code2);
        
        assertEquals(user1, sl1.getOwnerId());
        assertEquals(user2, sl2.getOwnerId());
        assertEquals(url, sl1.getOriginalUrl());
        assertEquals(url, sl2.getOriginalUrl());
    }

    @Test
    @DisplayName("Создание нескольких разных ссылок одним пользователем")
    void testMultipleLinksOneUser() {
        String user = "user-uuid";
        String url1 = "https://example.com/1";
        String url2 = "https://example.com/2";
        
        String link1 = service.createShortLink(url1, null, user);
        String link2 = service.createShortLink(url2, null, user);
        
        assertNotEquals(link1, link2);
        
        List<ShortLink> userLinks = service.getUserLinks(user);
        assertEquals(2, userLinks.size());
    }

    @Test
    @DisplayName("Успешный переход по ссылке, вызов BrowserOpener с исходным URL и инкремент счётчика переходов")
    void testSuccessfulOpen() {
        String url = "https://example.com/test";
        String user = "user-uuid";
        String shortUrl = service.createShortLink(url, 5, user);
        String code = shortUrl.substring("clck.ru/".length());
        
        OpenResult result = service.openShortLink(code);
        
        assertTrue(result.isSuccess());
        assertEquals(url, result.getOriginalUrl());
        assertTrue(fakeBrowser.lastOpened);
        assertEquals(url, fakeBrowser.lastUrl);
        
        ShortLink link = repository.getByShortCode(code);
        assertEquals(1, link.getClickCount());
    }

    @Test
    @DisplayName("Поддержка ввода как короткого кода, так и полного URL при открытии")
    void testOpenWithCodeAndFullUrl() {
        String url = "https://example.com/test";
        String shortUrl = service.createShortLink(url, 5, "user");
        String code = shortUrl.substring("clck.ru/".length());
        
        // Открытие по коду
        OpenResult result1 = service.openShortLink(code);
        assertTrue(result1.isSuccess());
        
        // Открытие по полному URL (с http://)
        OpenResult result2 = service.openShortLink("http://" + shortUrl);
        assertTrue(result2.isSuccess());
        
        // Открытие по полному URL (без протокола)
        OpenResult result3 = service.openShortLink(shortUrl);
        assertTrue(result3.isSuccess());
    }

    @Test
    @DisplayName("Блокировка перехода при достижении maxClicks и генерация уведомления об исчерпании лимита")
    void testMaxClicksBlocking() {
        String url = "https://example.com/test";
        String shortUrl = service.createShortLink(url, 2, "user");
        String code = shortUrl.substring("clck.ru/".length());
        
        // Первый переход
        OpenResult r1 = service.openShortLink(code);
        assertTrue(r1.isSuccess());
        
        // Второй переход
        OpenResult r2 = service.openShortLink(code);
        assertTrue(r2.isSuccess());
        
        // Третий переход - должен быть заблокирован
        OpenResult r3 = service.openShortLink(code);
        assertFalse(r3.isSuccess());
        assertTrue(r3.getMessage().contains("Исчерпан лимит переходов"));
    }

    @Test
    @DisplayName("Автоматическое удаление ссылки по истечении TTL при обращении (с использованием управляемого Clock)")
    void testTtlExpirationOnAccess() {
        // Создаём ссылку с TTL 1 час
        config = new AppConfig("clck.ru/", 6, 3600L, 10, 15);
        service = new UrlShortenerService(config, repository, clock, browserOpener);
        
        String url = "https://example.com/test";
        String shortUrl = service.createShortLink(url, 5, "user");
        String code = shortUrl.substring("clck.ru/".length());
        
        // Сдвигаем часы на 2 часа вперёд
        Clock futureClock = Clock.fixed(clock.instant().plusSeconds(7200), ZoneId.of("UTC"));
        UrlShortenerService futureService = new UrlShortenerService(config, repository, futureClock, browserOpener);
        
        // Пытаемся открыть - ссылка должна быть удалена
        OpenResult result = futureService.openShortLink(code);
        assertFalse(result.isSuccess());
        assertTrue(result.isExpired());
        assertTrue(result.getMessage().contains("истекла по времени жизни"));
        
        // Проверяем, что ссылка удалена из репозитория
        assertNull(repository.getByShortCode(code));
    }

    @Test
    @DisplayName("Права доступа: запрет на редактирование лимита чужой ссылки")
    void testEditAccessDenied() {
        String url = "https://example.com/test";
        String shortUrl = service.createShortLink(url, 5, "owner-uuid");
        String code = shortUrl.substring("clck.ru/".length());
        
        assertThrows(SecurityException.class, () -> {
            service.editMaxClicks(code, 20, "other-uuid");
        });
    }

    @Test
    @DisplayName("Права доступа: запрет на удаление чужой ссылки")
    void testDeleteAccessDenied() {
        String url = "https://example.com/test";
        String shortUrl = service.createShortLink(url, 5, "owner-uuid");
        String code = shortUrl.substring("clck.ru/".length());
        
        assertThrows(SecurityException.class, () -> {
            service.deleteShortLink(code, "other-uuid");
        });
    }

    @Test
    @DisplayName("Успешное редактирование лимита владельцем (в том числе разблокировка ссылки после увеличения лимита)")
    void testEditMaxClicksByOwner() {
        String url = "https://example.com/test";
        String owner = "owner-uuid";
        String shortUrl = service.createShortLink(url, 2, owner);
        String code = shortUrl.substring("clck.ru/".length());
        
        // Исчерпываем лимит
        service.openShortLink(code);
        service.openShortLink(code);
        
        // Проверяем, что третий переход заблокирован
        OpenResult blocked = service.openShortLink(code);
        assertFalse(blocked.isSuccess());
        
        // Увеличиваем лимит
        boolean edited = service.editMaxClicks(code, 5, owner);
        assertTrue(edited);
        
        // Теперь переход должен работать
        OpenResult afterEdit = service.openShortLink(code);
        assertTrue(afterEdit.isSuccess());
    }

    @Test
    @DisplayName("Успешное удаление ссылки владельцем")
    void testDeleteByOwner() {
        String url = "https://example.com/test";
        String owner = "owner-uuid";
        String shortUrl = service.createShortLink(url, 5, owner);
        String code = shortUrl.substring("clck.ru/".length());
        
        boolean deleted = service.deleteShortLink(code, owner);
        assertTrue(deleted);
        assertNull(repository.getByShortCode(code));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "example.com", "ftp://example.com", "not-a-url"})
    @DisplayName("Валидация невалидных URL")
    void testInvalidUrls(String invalidUrl) {
        assertThrows(IllegalArgumentException.class, () -> {
            service.createShortLink(invalidUrl, 5, "user");
        });
    }

    @Test
    @DisplayName("Валидация некорректных лимитов (<= 0)")
    void testInvalidMaxClicks() {
        assertThrows(IllegalArgumentException.class, () -> {
            service.createShortLink("https://example.com", 0, "user");
        });
        
        assertThrows(IllegalArgumentException.class, () -> {
            service.createShortLink("https://example.com", -5, "user");
        });
    }

    @Test
    @DisplayName("Попытка открыть несуществующую ссылку")
    void testOpenNonExistent() {
        OpenResult result = service.openShortLink("nonexistent");
        assertFalse(result.isSuccess());
        assertTrue(result.getMessage().contains("не найдена"));
    }

    @Test
    @DisplayName("Чтение настроек из config.properties")
    void testConfigLoading() throws Exception {
        AppConfig realConfig = AppConfig.load(null);
        assertNotNull(realConfig);
        assertEquals("clck.ru/", realConfig.getBaseUrl());
        assertEquals(6, realConfig.getCodeLength());
        assertEquals(86400L, realConfig.getDefaultTtlSeconds());
        assertEquals(10, realConfig.getDefaultMaxClicks());
        assertEquals(15, realConfig.getCleanupIntervalSeconds());
    }

    @Test
    @DisplayName("Уведомление о достижении лимита при последнем разрешённом переходе")
    void testLimitReachedNotification() {
        String shortUrl = service.createShortLink("https://example.com/test", 1, "user");
        String code = shortUrl.substring("clck.ru/".length());

        OpenResult result = service.openShortLink(code);

        assertTrue(result.isSuccess());
        assertTrue(result.getMessage().contains("Достигнут лимит переходов"),
                "После последнего разрешённого перехода должно быть уведомление: " + result.getMessage());
    }

    @Test
    @DisplayName("Понижение лимита не сбрасывает счётчик уже выполненных переходов")
    void testLoweringLimitKeepsClickCount() {
        String shortUrl = service.createShortLink("https://example.com/test", 5, "owner");
        String code = shortUrl.substring("clck.ru/".length());

        service.openShortLink(code);
        service.openShortLink(code);
        service.openShortLink(code);
        assertEquals(3, repository.getByShortCode(code).getClickCount());

        assertTrue(service.editMaxClicks(code, 2, "owner"));
        assertEquals(3, repository.getByShortCode(code).getClickCount());
        assertFalse(service.openShortLink(code).isSuccess());

        // После повышения лимита остаётся корректный остаток: 5 - 3 = 2 перехода
        assertTrue(service.editMaxClicks(code, 5, "owner"));
        assertTrue(service.openShortLink(code).isSuccess());
        assertTrue(service.openShortLink(code).isSuccess());
        assertFalse(service.openShortLink(code).isSuccess());
        assertEquals(5, repository.getByShortCode(code).getClickCount());
    }

    @Test
    @DisplayName("Полный сквозной сценарий: 2 пользователя, одна ссылка, переключение UUID, исчерпание лимита у одного при сохранении работоспособности у другого")
    void testFullScenario() {
        String url = "https://example.com/shared";
        String user1 = "user-uuid-1";
        String user2 = "user-uuid-2";
        
        // Пользователь 1 создаёт ссылку
        String link1 = service.createShortLink(url, 2, user1);
        String code1 = link1.substring("clck.ru/".length());
        
        // Пользователь 2 создаёт свою ссылку на тот же URL
        String link2 = service.createShortLink(url, 3, user2);
        String code2 = link2.substring("clck.ru/".length());
        
        // Ссылки разные
        assertNotEquals(link1, link2);
        
        // Пользователь 1 исчерпывает лимит
        service.openShortLink(code1);
        service.openShortLink(code1);
        OpenResult blocked1 = service.openShortLink(code1);
        assertFalse(blocked1.isSuccess());
        assertTrue(blocked1.getMessage().contains("Исчерпан лимит переходов"));
        
        // Пользователь 2 всё ещё может переходить
        OpenResult r2 = service.openShortLink(code2);
        assertTrue(r2.isSuccess());
    }
}
