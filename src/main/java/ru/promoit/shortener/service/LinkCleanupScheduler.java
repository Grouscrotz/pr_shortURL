package ru.promoit.shortener.service;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Фоновый планировщик для автоматического удаления просроченных ссылок.
 */
public class LinkCleanupScheduler {

    private final UrlShortenerService service;
    private final int intervalSeconds;
    private final ScheduledExecutorService executor;
    private volatile boolean running = false;

    public LinkCleanupScheduler(UrlShortenerService service, int intervalSeconds) {
        this.service = service;
        this.intervalSeconds = intervalSeconds;
        this.executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "LinkCleanupScheduler");
            thread.setDaemon(true);
            return thread;
        });
    }

    /**
     * Запускает планировщик.
     */
    public void start() {
        if (running) {
            return;
        }
        running = true;
        executor.scheduleAtFixedRate(this::cleanupTask, intervalSeconds, intervalSeconds, TimeUnit.SECONDS);
    }

    /**
     * Задача очистки, выполняемая планировщиком.
     */
    private void cleanupTask() {
        try {
            java.util.List<UrlShortenerService.ExpiredLinkInfo> expired = service.cleanupExpiredLinks();
            if (!expired.isEmpty()) {
                System.out.println("[Планировщик] Удалены просроченные ссылки:");
                for (UrlShortenerService.ExpiredLinkInfo info : expired) {
                    System.out.println("  - Код: " + info.getShortCode() + 
                            ", Владелец: " + info.getOwnerId());
                }
            }
        } catch (Exception e) {
            System.err.println("[Планировщик] Ошибка при очистке: " + e.getMessage());
        }
    }

    /**
     * Останавливает планировщик.
     */
    public void stop() {
        running = false;
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Проверяет, запущен ли планировщик.
     */
    public boolean isRunning() {
        return running;
    }

    /**
     * Возвращает интервал очистки в секундах.
     */
    public int getIntervalSeconds() {
        return intervalSeconds;
    }
}
