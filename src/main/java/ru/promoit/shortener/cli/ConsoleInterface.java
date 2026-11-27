package ru.promoit.shortener.cli;

import ru.promoit.shortener.config.AppConfig;
import ru.promoit.shortener.model.ShortLink;
import ru.promoit.shortener.service.BrowserOpener;
import ru.promoit.shortener.service.UrlShortenerService;
import ru.promoit.shortener.service.UrlShortenerService.OpenResult;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Scanner;
import java.util.UUID;

/**
 * Интерактивный консольный интерфейс.
 */
public class ConsoleInterface {

    private final UrlShortenerService service;
    private final AppConfig config;
    private final Scanner scanner;
    private String currentUserId;

    public ConsoleInterface(UrlShortenerService service, AppConfig config) {
        this.service = service;
        this.config = config;
        this.scanner = new Scanner(System.in);
        this.currentUserId = null;
    }

    /**
     * Запускает интерактивный цикл CLI.
     */
    public void start() {
        printWelcome();

        while (true) {
            System.out.print("> ");
            String input = scanner.nextLine().trim();

            if (input.isEmpty()) {
                continue;
            }

            String[] parts = input.split("\\s+", 2);
            String command = parts[0].toLowerCase();

            try {
                switch (command) {
                    case "create":
                        handleCreate(input);
                        break;
                    case "open":
                        handleOpen(input);
                        break;
                    case "list":
                        handleList();
                        break;
                    case "edit":
                        handleEdit(input);
                        break;
                    case "delete":
                        handleDelete(input);
                        break;
                    case "whoami":
                        handleWhoami();
                        break;
                    case "login":
                        handleLogin(input);
                        break;
                    case "newuser":
                        handleNewUser();
                        break;
                    case "help":
                        printHelp();
                        break;
                    case "exit":
                        System.out.println("До свидания!");
                        return;
                    default:
                        System.out.println("Неизвестная команда. Введите 'help' для справки.");
                }
            } catch (Exception e) {
                System.out.println("Ошибка: " + e.getMessage());
            }
        }
    }

    /**
     * Обработка команды create.
     */
    private void handleCreate(String input) {
        String[] parts = input.split("\\s+");
        if (parts.length < 2) {
            System.out.println("Использование: create <url> [maxClicks]");
            return;
        }

        String url = parts[1];
        Integer maxClicks = null;
        if (parts.length >= 3) {
            try {
                maxClicks = Integer.parseInt(parts[2]);
            } catch (NumberFormatException e) {
                System.out.println("Некорректное значение maxClicks: " + parts[2]);
                return;
            }
        }

        try {
            // Если пользователь не авторизован, генерируем UUID
            if (currentUserId == null) {
                currentUserId = UUID.randomUUID().toString();
                System.out.println("\n=== Новый пользователь ===");
                System.out.println("Ваш UUID: " + currentUserId);
                System.out.println("Сохраните его для повторного входа!");
                System.out.println("==========================\n");
            }

            String shortUrl = service.createShortLink(url, maxClicks, currentUserId);
            System.out.println("Короткая ссылка создана: " + shortUrl);
        } catch (IllegalArgumentException e) {
            System.out.println("Ошибка: " + e.getMessage());
        }
    }

    /**
     * Обработка команды open.
     */
    private void handleOpen(String input) {
        String[] parts = input.split("\\s+");
        if (parts.length < 2) {
            System.out.println("Использование: open <shortCode_or_url>");
            return;
        }

        String shortCodeOrUrl = parts[1];
        OpenResult result = service.openShortLink(shortCodeOrUrl);

        System.out.println(result.getMessage());
        if (result.isSuccess() && result.getOriginalUrl() != null) {
            System.out.println("URL: " + result.getOriginalUrl());
        }
        if (result.isExpired()) {
            System.out.println("Создайте новую короткую ссылку командой: create <url>");
        }
    }

    /**
     * Обработка команды list.
     */
    private void handleList() {
        if (currentUserId == null) {
            System.out.println("Вы не авторизованы. Создайте новую ссылку или войдите через login <uuid>.");
            return;
        }

        List<ShortLink> links = service.getUserLinks(currentUserId);
        if (links.isEmpty()) {
            System.out.println("У вас нет активных ссылок.");
            return;
        }

        System.out.println("\n=== Ваши ссылки ===");
        System.out.printf("%-15s %-40s %-15s %-25s%n", "Код", "Исходный URL", "Переходы", "Истекает");
        System.out.println("-".repeat(100));

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                .withZone(ZoneId.systemDefault());

        for (ShortLink link : links) {
            String shortUrl = config.getBaseUrl() + link.getShortCode();
            String expires = formatter.format(Instant.ofEpochSecond(link.getExpiresEpochSeconds()));
            System.out.printf("%-15s %-40s %d / %-8d %-25s%n",
                    shortUrl,
                    truncate(link.getOriginalUrl(), 40),
                    link.getClickCount(),
                    link.getMaxClicks(),
                    expires);
        }
        System.out.println();
    }

    /**
     * Обработка команды edit.
     */
    private void handleEdit(String input) {
        String[] parts = input.split("\\s+");
        if (parts.length < 3) {
            System.out.println("Использование: edit <shortCode> <newMaxClicks>");
            return;
        }

        if (currentUserId == null) {
            System.out.println("Вы не авторизованы. Войдите через login <uuid>.");
            return;
        }

        String shortCode = parts[1];
        int newMaxClicks;
        try {
            newMaxClicks = Integer.parseInt(parts[2]);
        } catch (NumberFormatException e) {
            System.out.println("Некорректное значение newMaxClicks: " + parts[2]);
            return;
        }

        try {
            boolean success = service.editMaxClicks(shortCode, newMaxClicks, currentUserId);
            if (success) {
                System.out.println("Лимит переходов обновлён: " + newMaxClicks);
            } else {
                System.out.println("Не удалось обновить лимит.");
            }
        } catch (SecurityException e) {
            System.out.println("Доступ запрещён: " + e.getMessage());
        } catch (IllegalArgumentException | IllegalStateException e) {
            System.out.println("Ошибка: " + e.getMessage());
        }
    }

    /**
     * Обработка команды delete.
     */
    private void handleDelete(String input) {
        String[] parts = input.split("\\s+");
        if (parts.length < 2) {
            System.out.println("Использование: delete <shortCode>");
            return;
        }

        if (currentUserId == null) {
            System.out.println("Вы не авторизованы. Войдите через login <uuid>.");
            return;
        }

        String shortCode = parts[1];

        try {
            boolean success = service.deleteShortLink(shortCode, currentUserId);
            if (success) {
                System.out.println("Ссылка удалена.");
            } else {
                System.out.println("Не удалось удалить ссылку.");
            }
        } catch (SecurityException e) {
            System.out.println("Доступ запрещён: " + e.getMessage());
        } catch (IllegalArgumentException e) {
            System.out.println("Ошибка: " + e.getMessage());
        }
    }

    /**
     * Обработка команды whoami.
     */
    private void handleWhoami() {
        if (currentUserId == null) {
            System.out.println("Вы не авторизованы. Создайте ссылку или войдите через login <uuid>.");
        } else {
            System.out.println("Текущий пользователь: " + currentUserId);
        }
    }

    /**
     * Обработка команды login.
     */
    private void handleLogin(String input) {
        String[] parts = input.split("\\s+");
        if (parts.length < 2) {
            System.out.println("Использование: login <uuid>");
            return;
        }

        String uuid = parts[1];
        try {
            UUID.fromString(uuid); // Валидация UUID
            currentUserId = uuid;
            System.out.println("Вход выполнен: " + currentUserId);
        } catch (IllegalArgumentException e) {
            System.out.println("Некорректный UUID: " + uuid);
        }
    }

    /**
     * Обработка команды newuser.
     */
    private void handleNewUser() {
        currentUserId = UUID.randomUUID().toString();
        System.out.println("\n=== Новый пользователь ===");
        System.out.println("Ваш UUID: " + currentUserId);
        System.out.println("Сохраните его для повторного входа!");
        System.out.println("==========================\n");
    }

    /**
     * Печать приветствия.
     */
    private void printWelcome() {
        System.out.println("========================================");
        System.out.println("  Сервис сокращения ссылок (CLI)");
        System.out.println("  TTL: " + config.getDefaultTtlSeconds() + " сек");
        System.out.println("  Лимит по умолчанию: " + config.getDefaultMaxClicks() + " переходов");
        System.out.println("========================================");
        System.out.println("Введите 'help' для справки по командам.");
        System.out.println();
    }

    /**
     * Печать справки.
     */
    private void printHelp() {
        System.out.println("\n=== Справка по командам ===");
        System.out.println("create <url> [maxClicks]  — создать короткую ссылку (лимит опционален)");
        System.out.println("open <shortCode_or_url>   — перейти по короткой ссылке в браузер");
        System.out.println("list                     — вывести список ваших ссылок");
        System.out.println("edit <shortCode> <newMaxClicks> — изменить лимит переходов (только владелец)");
        System.out.println("delete <shortCode>        — удалить ссылку (только владелец)");
        System.out.println("whoami                   — показать текущий UUID пользователя");
        System.out.println("login <uuid>             — войти под существующим UUID");
        System.out.println("newuser                  — создать нового пользователя");
        System.out.println("help                     — эта справка");
        System.out.println("exit                     — завершение работы");
        System.out.println("\nПримеры:");
        System.out.println("  create https://www.baeldung.com/java-9-http-client");
        System.out.println("  create https://example.com 5");
        System.out.println("  open 3DZHeG");
        System.out.println("  open clck.ru/3DZHeG");
        System.out.println("  edit 3DZHeG 20");
        System.out.println("  delete 3DZHeG");
        System.out.println();
    }

    /**
     * Обрезка строки для вывода.
     */
    private String truncate(String str, int maxLen) {
        if (str == null) return "";
        if (str.length() <= maxLen) return str;
        return str.substring(0, maxLen - 3) + "...";
    }
}
