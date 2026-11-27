package ru.promoit.shortener.service;

import ru.promoit.shortener.config.AppConfig;
import ru.promoit.shortener.model.ShortLink;
import ru.promoit.shortener.repository.InMemoryLinkRepository;
import ru.promoit.shortener.repository.LinkRepository;

import java.net.URI;
import java.net.URISyntaxException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * Сервис сокращения ссылок - вся бизнес-логика.
 */
public class UrlShortenerService {

    private static final String BASE62_ALPHABET = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private final SecureRandom random = new SecureRandom();

    private final AppConfig config;
    private final LinkRepository repository;
    private final Clock clock;
    private final BrowserOpener browserOpener;

    public UrlShortenerService(AppConfig config, LinkRepository repository, Clock clock, BrowserOpener browserOpener) {
        this.config = config;
        this.repository = repository;
        this.clock = clock;
        this.browserOpener = browserOpener;
    }

    /**
     * Создаёт короткую ссылку для текущего пользователя.
     * Если пользователь не авторизован (null), генерируется новый UUID.
     * @param url исходный URL
     * @param maxClicks лимит переходов (может быть null для использования по умолчанию)
     * @param currentUserId текущий UUID пользователя (может быть null)
     * @return короткая ссылка вида clck.ru/3DZHeG
     */
    public String createShortLink(String url, Integer maxClicks, String currentUserId) {
        // Валидация URL
        validateUrl(url);

        // Генерация UUID если не авторизован
        String userId = (currentUserId == null || currentUserId.trim().isEmpty()) 
                ? UUID.randomUUID().toString() 
                : currentUserId;

        // Валидация maxClicks
        int limit = (maxClicks == null) ? config.getDefaultMaxClicks() : maxClicks;
        if (limit <= 0) {
            throw new IllegalArgumentException("Должно быть больше 0 " + limit);
        }

        // Генерация уникального короткого кода
        String shortCode = generateUniqueShortCode();

        // Создание ссылки
        Instant now = clock.instant();
        long createdEpochSeconds = now.getEpochSecond();
        ShortLink link = new ShortLink(
                shortCode, 
                url, 
                userId, 
                createdEpochSeconds, 
                limit, 
                now, 
                config.getDefaultTtlSeconds()
        );

        // Сохранение в репозиторий
        repository.save(link);

        // Формирование полного короткого URL
        return config.getBaseUrl() + shortCode;
    }

    /**
     * Получает короткую ссылку по коду (с проверкой TTL).
     * @param shortCodeOrUrl короткий код или полный URL
     * @return ShortLink или null если не найдена или просрочена
     */
    public ShortLink getShortLink(String shortCodeOrUrl) {
        String code = extractShortCode(shortCodeOrUrl);
        ShortLink link = repository.getByShortCode(code);

        if (link == null) {
            return null;
        }

        // Проверка TTL при обращении
        Instant now = clock.instant();
        if (link.isExpired(now.getEpochSecond())) {
            repository.deleteByShortCode(code);
            return null; // Ссылка удалена
        }

        return link;
    }

    /**
     * Переход по короткой ссылке (увеличивает счётчик и открывает URL в браузере).
     * @param shortCodeOrUrl короткий код или полный URL
     * @return результат перехода
     */
    public OpenResult openShortLink(String shortCodeOrUrl) {
        String code = extractShortCode(shortCodeOrUrl);
        ShortLink link = repository.getByShortCode(code);

        if (link == null) {
            return new OpenResult(false, "Ссылка не найдена: " + code, null, false);
        }

        Instant now = clock.instant();
        long nowEpoch = now.getEpochSecond();

        // Проверка TTL
        if (link.isExpired(nowEpoch)) {
            repository.deleteByShortCode(code);
            return new OpenResult(false, 
                    "Ссылка истекла по времени жизни (TTL). Создайте новую короткую ссылку.", 
                    null, true);
        }

        // Проверка лимита переходов и атомарный инкремент счётчика.
        // Проверка и увеличение выполняются в одном синхронизированном методе,
        // поэтому параллельные переходы не могут превысить лимит.
        if (!link.incrementClickCount(nowEpoch)) {
            // Ссылка могла истечь между проверкой TTL и инкрементом
            if (link.isExpired(nowEpoch)) {
                repository.deleteByShortCode(code);
                return new OpenResult(false,
                        "Ссылка истекла по времени жизни (TTL). Создайте новую короткую ссылку.",
                        null, true);
            }
            return new OpenResult(false,
                    "Исчерпан лимит переходов (" + link.getMaxClicks() + "). Создайте новую короткую ссылку.",
                    null, false);
        }

        // Открываем URL в браузере
        boolean opened = browserOpener.openUrl(link.getOriginalUrl());

        String message = opened ? "Ссылка открыта в браузере" : "Не удалось открыть браузер";
        if (link.getClickCount() >= link.getMaxClicks()) {
            message += " Достигнут лимит переходов (" + link.getMaxClicks() + ").";
        }

        return new OpenResult(opened, message, link.getOriginalUrl(), false);
    }

    /**
     * Редактирование лимита переходов (только для владельца).
     * @param shortCodeOrUrl короткий код или полный URL
     * @param newMaxClicks новый лимит
     * @param currentUserId текущий UUID пользователя
     * @return true если успешно
     * @throws SecurityException если не владелец
     */
    public boolean editMaxClicks(String shortCodeOrUrl, int newMaxClicks, String currentUserId) {
        if (newMaxClicks <= 0) {
            throw new IllegalArgumentException("Должно быть больше 0 " + newMaxClicks);
        }

        String code = extractShortCode(shortCodeOrUrl);
        ShortLink link = repository.getByShortCode(code);

        if (link == null) {
            throw new IllegalArgumentException("Ссылка не найдена: " + code);
        }

        // Проверка TTL
        Instant now = clock.instant();
        if (link.isExpired(now.getEpochSecond())) {
            repository.deleteByShortCode(code);
            throw new IllegalStateException("Ссылка истекла по времени жизни (TTL)");
        }

        // Проверка прав доступа
        if (!link.getOwnerId().equals(currentUserId)) {
            throw new SecurityException("Доступ запрещён: вы не являетесь владельцем ссылки");
        }

        // Редактирование лимита
        return link.setMaxClicks(newMaxClicks);
    }

    /**
     * Удаление ссылки (только для владельца).
     * @param shortCodeOrUrl короткий код или полный URL
     * @param currentUserId текущий UUID пользователя
     * @return true если успешно
     * @throws SecurityException если не владелец
     */
    public boolean deleteShortLink(String shortCodeOrUrl, String currentUserId) {
        String code = extractShortCode(shortCodeOrUrl);
        ShortLink link = repository.getByShortCode(code);

        if (link == null) {
            throw new IllegalArgumentException("Ссылка не найдена: " + code);
        }

        // Проверка прав доступа
        if (!link.getOwnerId().equals(currentUserId)) {
            throw new SecurityException("Доступ запрещён: вы не являетесь владельцем ссылки");
        }

        return repository.deleteByShortCode(code);
    }

    /**
     * Получение всех ссылок текущего пользователя.
     * @param currentUserId UUID пользователя
     * @return список ссылок пользователя
     */
    public java.util.List<ShortLink> getUserLinks(String currentUserId) {
        java.util.List<ShortLink> userLinks = new java.util.ArrayList<>();
        Instant now = clock.instant();
        long nowEpoch = now.getEpochSecond();

        for (ShortLink link : repository.getAllLinks()) {
            // Проверяем TTL при просмотре
            if (link.isExpired(nowEpoch)) {
                repository.deleteByShortCode(link.getShortCode());
                continue;
            }
            if (link.getOwnerId().equals(currentUserId)) {
                userLinks.add(link);
            }
        }

        return userLinks;
    }

    /**
     * Очистка просроченных ссылок (для планировщика).
     * @return список удалённых ссылок (код, владелец)
     */
    public java.util.List<ExpiredLinkInfo> cleanupExpiredLinks() {
        java.util.List<ExpiredLinkInfo> expired = new java.util.ArrayList<>();
        Instant now = clock.instant();
        long nowEpoch = now.getEpochSecond();

        for (ShortLink link : repository.getAllLinks()) {
            if (link.isExpired(nowEpoch)) {
                repository.deleteByShortCode(link.getShortCode());
                expired.add(new ExpiredLinkInfo(link.getShortCode(), link.getOwnerId()));
            }
        }

        return expired;
    }

    /**
     * Генерация уникального короткого кода.
     */
    private String generateUniqueShortCode() {
        String code;
        int attempts = 0;
        int maxAttempts = 100;

        do {
            code = generateRandomBase62Code(config.getCodeLength());
            attempts++;
            if (attempts > maxAttempts) {
                throw new IllegalStateException("Не удалось сгенерировать уникальный код после " + maxAttempts + " попыток");
            }
        } while (repository.existsByShortCode(code));

        return code;
    }

    /**
     * Генерация случайного Base62 кода заданной длины.
     */
    private String generateRandomBase62Code(int length) {
        StringBuilder code = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            int index = random.nextInt(BASE62_ALPHABET.length());
            code.append(BASE62_ALPHABET.charAt(index));
        }
        return code.toString();
    }

    /**
     * Валидация URL.
     */
    private void validateUrl(String url) {
        if (url == null || url.trim().isEmpty()) {
            throw new IllegalArgumentException("URL не может быть пустым");
        }

        String trimmed = url.trim();
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            throw new IllegalArgumentException("URL должен начинаться с http:// или https://");
        }

        try {
            new URI(trimmed);
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("Некорректный синтаксис URL: " + e.getMessage());
        }
    }

    /**
     * Извлечение короткого кода из кода или полного URL.
     */
    private String extractShortCode(String shortCodeOrUrl) {
        if (shortCodeOrUrl == null || shortCodeOrUrl.trim().isEmpty()) {
            throw new IllegalArgumentException("Короткий код не может быть пустым");
        }

        String trimmed = shortCodeOrUrl.trim();

        // Если это полный URL с доменом, извлекаем код
        if (trimmed.contains("/")) {
            String[] parts = trimmed.split("/");
            for (int i = parts.length - 1; i >= 0; i--) {
                if (!parts[i].isEmpty()) {
                    return parts[i];
                }
            }
        }

        // Если это просто код
        return trimmed;
    }

    /**
     * Результат открытия ссылки.
     */
    public static class OpenResult {
        private final boolean success;
        private final String message;
        private final String originalUrl;
        private final boolean expired;

        public OpenResult(boolean success, String message, String originalUrl, boolean expired) {
            this.success = success;
            this.message = message;
            this.originalUrl = originalUrl;
            this.expired = expired;
        }

        public boolean isSuccess() {
            return success;
        }

        public String getMessage() {
            return message;
        }

        public String getOriginalUrl() {
            return originalUrl;
        }

        public boolean isExpired() {
            return expired;
        }
    }

    /**
     * Информация об истёкшей ссылке.
     */
    public static class ExpiredLinkInfo {
        private final String shortCode;
        private final String ownerId;

        public ExpiredLinkInfo(String shortCode, String ownerId) {
            this.shortCode = shortCode;
            this.ownerId = ownerId;
        }

        public String getShortCode() {
            return shortCode;
        }

        public String getOwnerId() {
            return ownerId;
        }

        @Override
        public String toString() {
            return "ExpiredLinkInfo{shortCode='" + shortCode + "', ownerId='" + ownerId + "'}";
        }
    }

    // Геттеры для тестов
    public AppConfig getConfig() {
        return config;
    }

    public LinkRepository getRepository() {
        return repository;
    }

    public Clock getClock() {
        return clock;
    }

    public BrowserOpener getBrowserOpener() {
        return browserOpener;
    }
}
