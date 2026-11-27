package ru.promoit.shortener.model;

import java.time.Instant;

/**
 * Модель короткой ссылки.
 */
public class ShortLink {

    private String shortCode;              // Базовый код (без домена)
    private String originalUrl;            // Исходный URL
    private String ownerId;                // UUID владельца (создателя)
    private int clickCount;                // Счётчик переходов
    private int maxClicks;                 // Лимит переходов
    private long createdEpochSeconds;      // Время создания (в секундах с эпохи)
    private long expiresEpochSeconds;      // Время истечения
    
    public ShortLink(String shortCode, String originalUrl, String ownerId, 
                     long createdEpochSeconds, int maxClicks, Instant now, long defaultTtlSeconds) {
        this.shortCode = shortCode;
        this.originalUrl = originalUrl;
        this.ownerId = ownerId;
        this.createdEpochSeconds = createdEpochSeconds;
        this.clickCount = 0;
        this.maxClicks = maxClicks;
        
        // TTL считается от времени создания (createdAt + defaultTtlSeconds из конфига)
        this.expiresEpochSeconds = now.getEpochSecond() + defaultTtlSeconds;
    }

    public String getShortCode() {
        return shortCode;
    }

    public String getOriginalUrl() {
        return originalUrl;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public synchronized int getClickCount() {
        return clickCount;
    }

    public long getCreatedEpochSeconds() {
        return createdEpochSeconds;
    }

    public long getExpiresEpochSeconds() {
        return expiresEpochSeconds;
    }

    public synchronized int getMaxClicks() {
        return maxClicks;
    }

    /**
     * Проверяет, активна ли ссылка (не просрочена и лимит не исчерпан).
     */
    public synchronized boolean isActive(long nowEpochSeconds) {
        // Ссылка активна если: срок не истёк И лимит переходов не исчерпан
        return nowEpochSeconds < expiresEpochSeconds && clickCount < maxClicks;
    }

    /**
     * Проверяет, истёк ли срок жизни ссылки.
     */
    public synchronized boolean isExpired(long nowEpochSeconds) {
        return nowEpochSeconds >= expiresEpochSeconds;
    }

    /**
     * Атомарно увеличивает счётчик переходов, не превышая лимит.
     * @return true если переход разрешён, false если ссылка просрочена или лимит исчерпан
     */
    public synchronized boolean incrementClickCount(long nowEpochSeconds) {
        if (nowEpochSeconds >= expiresEpochSeconds || clickCount >= maxClicks) {
            return false;
        }
        clickCount++;
        return true;
    }

    /**
     * Устанавливает новый лимит переходов (только для владельца).
     * Счётчик уже выполненных переходов не сбрасывается: если новый лимит
     * меньше счётчика, ссылка остаётся заблокированной до его повышения.
     *
     * @param newMaxClicks новый лимит
     * @return true если успешно
     */
    public synchronized boolean setMaxClicks(int newMaxClicks) {
        if (newMaxClicks <= 0) {
            return false;
        }
        this.maxClicks = newMaxClicks;
        return true;
    }

    @Override
    public String toString() {
        return "ShortLink{" +
                "shortCode='" + shortCode + '\'' +
                ", originalUrl='" + originalUrl + '\'' +
                ", ownerId='" + ownerId + '\'' +
                ", clickCount=" + clickCount + '/' + maxClicks +
                ", expiresAt=" + expiresEpochSeconds +
                '}';
    }
}
