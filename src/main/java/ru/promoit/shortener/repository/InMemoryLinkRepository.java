package ru.promoit.shortener.repository;

import ru.promoit.shortener.model.ShortLink;

import java.util.Collection;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Потокобезопасная реализация хранилища ссылок на основе ConcurrentHashMap.
 */
public class InMemoryLinkRepository implements LinkRepository {

    private final ConcurrentHashMap<String, ShortLink> linksByCode = new ConcurrentHashMap<>();

    @Override
    public void save(ShortLink shortLink) {
        if (shortLink == null) {
            throw new IllegalArgumentException("Короткая ссылка не может быть null");
        }
        linksByCode.put(shortLink.getShortCode(), shortLink);
    }

    @Override
    public ShortLink getByShortCode(String shortCode) {
        if (shortCode == null) {
            return null;
        }
        return linksByCode.get(shortCode);
    }

    @Override
    public boolean deleteByShortCode(String shortCode) {
        if (shortCode == null) {
            return false;
        }
        return linksByCode.remove(shortCode) != null;
    }

    @Override
    public boolean existsByShortCode(String shortCode) {
        if (shortCode == null) {
            return false;
        }
        return linksByCode.containsKey(shortCode);
    }

    /**
     * Возвращает все ссылки в хранилище (для тестов и планировщика).
     * @return коллекция всех ссылок
     */
    public Collection<ShortLink> getAllLinks() {
        return linksByCode.values();
    }

    /**
     * Возвращает количество ссылок в хранилище.
     * @return размер хранилища
     */
    public int size() {
        return linksByCode.size();
    }

    /**
     * Очищает все ссылки из хранилища.
     * @return количество удалённых ссылок
     */
    public int clear() {
        int size = linksByCode.size();
        linksByCode.clear();
        return size;
    }
}
