package com.education.courses.service;

import com.education.common.exception.BusinessException;
import com.education.courses.entity.BlockType;
import com.education.files.repository.StoredFileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@Component
@RequiredArgsConstructor
public class BlockContentValidator {
    private static final Pattern FILE_URL = Pattern.compile("^/api/v1/files/(\\d+)/(download|content)$");
    private final StoredFileRepository files;

    public Map<String, Object> validate(BlockType type, Map<String, Object> content, Long courseId) {
        if (content == null) throw invalid("Укажите содержимое блока");
        Map<String, Object> clean = new LinkedHashMap<>();
        switch (type) {
            case TEST -> { /* The public representation is built from Task, not arbitrary JSON. */ }
            case TEXT -> {
                clean.put("text", required(content, "text", "Введите текст блока"));
                String format = optional(content, "format");
                if (!format.isEmpty() && !List.of("PLAIN", "MARKDOWN").contains(format)) throw invalid("Неизвестный формат текста");
                clean.put("format", format.isEmpty() ? "PLAIN" : format);
            }
            case CODE -> {
                clean.put("code", required(content, "code", "Введите пример кода"));
                clean.put("language", optional(content, "language"));
            }
            case CALLOUT -> {
                clean.put("text", required(content, "text", "Введите текст сообщения"));
                clean.put("title", optional(content, "title"));
                String variant = optional(content, "variant");
                if (!variant.isEmpty() && !List.of("INFO", "WARNING", "SUCCESS").contains(variant)) throw invalid("Неизвестный тип сообщения");
                clean.put("variant", variant.isEmpty() ? "INFO" : variant);
            }
            case IMAGE, VIDEO, FILE, LINK -> {
                String url = required(content, "url", "Укажите ссылку или загрузите файл").trim();
                validateUrl(url, type != BlockType.LINK, courseId);
                clean.put("url", url);
                clean.put("title", type == BlockType.LINK ? required(content, "title", "Укажите название ссылки") : optional(content, "title"));
                clean.put("alt", optional(content, "alt"));
                clean.put("description", optional(content, "description"));
                clean.put("mimeType", optional(content, "mimeType"));
                if (content.get("sizeBytes") instanceof Number size) clean.put("sizeBytes", size.longValue());
            }
        }
        return clean;
    }

    private void validateUrl(String url, boolean allowFile, Long courseId) {
        var matcher = FILE_URL.matcher(url);
        if (allowFile && matcher.matches()) {
            Long id;
            try { id = Long.valueOf(matcher.group(1)); } catch (NumberFormatException ex) { throw invalid("Некорректная ссылка на файл"); }
            var file = files.findById(id).orElseThrow(() -> new BusinessException("FILE_NOT_FOUND", "Материал не найден"));
            if (file.getCourse() == null || !file.getCourse().getId().equals(courseId)) {
                throw invalid("Загрузите материал в этот курс. Файл принадлежит другому курсу");
            }
            return;
        }
        try {
            URI uri = URI.create(url);
            if (uri.getHost() != null && ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))) return;
        } catch (IllegalArgumentException ignored) { }
        throw invalid("Допустимы ссылки http:// или https:// и загруженные материалы этого курса");
    }

    private String required(Map<String, Object> content, String key, String message) {
        String value = optional(content, key);
        if (value.isBlank()) throw invalid(message);
        return value;
    }

    private String optional(Map<String, Object> content, String key) {
        Object value = content.get(key);
        if (value == null) return "";
        if (!(value instanceof String text)) throw invalid("Поле «" + key + "» должно быть текстом");
        return text;
    }

    private BusinessException invalid(String message) { return new BusinessException("INVALID_BLOCK_CONTENT", message); }
}
