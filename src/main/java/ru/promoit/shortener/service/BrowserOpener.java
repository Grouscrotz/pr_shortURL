package ru.promoit.shortener.service;

import java.net.URI;
import java.net.URISyntaxException;

/**
 * Интерфейс для открытия URL в браузере.
 * Вынесен в интерфейс для удобного мокирования в тестах и защиты от headless-ошибок.
 */
public interface BrowserOpener {

    /**
     * Открывает URL в браузере по умолчанию.
     * @param url URL для открытия
     * @return true если успешно открыт, false иначе
     */
    boolean openUrl(String url);

    /**
     * Проверяет, поддерживается ли Desktop API.
     * @return true если поддерживается, false иначе
     */
    boolean isDesktopSupported();
}

