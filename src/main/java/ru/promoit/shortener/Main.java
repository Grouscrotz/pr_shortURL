package ru.promoit.shortener;

import ru.promoit.shortener.cli.ConsoleInterface;
import ru.promoit.shortener.config.AppConfig;
import ru.promoit.shortener.repository.InMemoryLinkRepository;
import ru.promoit.shortener.repository.LinkRepository;
import ru.promoit.shortener.service.BrowserOpener;
import ru.promoit.shortener.service.DesktopBrowserOpener;
import ru.promoit.shortener.service.LinkCleanupScheduler;
import ru.promoit.shortener.service.UrlShortenerService;

import java.time.Clock;

/**
 * Точка входа в приложение.
 */
public class Main {

    public static void main(String[] args) {
        try {
            // Чтение пути к конфигу из аргументов командной строки
            String configPath = null;
            if (args.length > 0) {
                configPath = args[0];
            }

            // Загрузка конфигурации
            AppConfig config = (configPath != null) 
                    ? AppConfig.load(configPath) 
                    : AppConfig.load(null);

            System.out.println("Загружена конфигурация: " + config);

            // Инициализация зависимостей
            LinkRepository repository = new InMemoryLinkRepository();
            Clock clock = Clock.systemDefaultZone();
            BrowserOpener browserOpener = new DesktopBrowserOpener();
            UrlShortenerService service = new UrlShortenerService(config, repository, clock, browserOpener);

            // Запуск планировщика очистки
            LinkCleanupScheduler scheduler = new LinkCleanupScheduler(service, config.getCleanupIntervalSeconds());
            scheduler.start();
            System.out.println("Планировщик очистки запущен (интервал: " + config.getCleanupIntervalSeconds() + " сек)");

            // Запуск CLI
            ConsoleInterface cli = new ConsoleInterface(service, config);
            cli.start();

            // Остановка планировщика при выходе
            scheduler.stop();
            System.out.println("Планировщик остановлен.");

        } catch (Exception e) {
            System.err.println("Ошибка при запуске приложения: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }
}
