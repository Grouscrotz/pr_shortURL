package ru.promoit.shortener.service;

import java.net.URI;

/**
 * Реализация BrowserOpener через java.awt.Desktop.
 */
public class DesktopBrowserOpener implements BrowserOpener {

    @Override
    public boolean isDesktopSupported() {
        return java.awt.Desktop.isDesktopSupported();
    }

    @Override
    public boolean openUrl(String url) {
        try {
            if (!isDesktopSupported()) {
                System.err.println("Не поддерживается!");
                return false;
            }
            java.awt.Desktop desktop = java.awt.Desktop.getDesktop();
            if (!desktop.isSupported(java.awt.Desktop.Action.BROWSE)) {
                System.err.println("Не поддерживается!");
                return false;
            }
            desktop.browse(new URI(url));
            return true;
        } catch (Exception e) {
            System.err.println("Ошибка открытия:  " + e.getMessage());
            return false;
        }
    }
}
