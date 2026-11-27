package ru.promoit.shortener.repository;

import ru.promoit.shortener.model.ShortLink;

/**
 * Интерфейс хранилища ссылок.
 */
public interface LinkRepository {

    /**
     * Сохраняет новую короткую ссылку.
     * @param shortLink ссылка для сохранения
     */
    void save(ShortLink shortLink);

    /**
     * Возвращает короткую ссылку по коду.
     * @param shortCode короткий код ссылки (например "3DZHeG")
     * @return ShortLink или null если не найдена
     */
    ShortLink getByShortCode(String shortCode);

    /**
     * Удаляет ссылку по коду.
     * @param shortCode короткий код ссылки
     * @return true если удалено, false если не найдена
     */
    boolean deleteByShortCode(String shortCode);

    /**
     * Проверяет существование ссылки по коду без удаления.
     * @param shortCode короткий код ссылки
     * @return true если существует, false иначе
     */
    boolean existsByShortCode(String shortCode);

    /**
     * Возвращает все ссылки в хранилище.
     * @return коллекция всех ссылок
     */
    java.util.Collection<ShortLink> getAllLinks();
}
