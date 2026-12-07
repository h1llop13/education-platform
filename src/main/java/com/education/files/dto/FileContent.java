package com.education.files.dto;

import org.springframework.core.io.Resource;

/**
 * Файл с метаданными, нужными для безопасного показа в браузере.
 */
public record FileContent(
        Resource resource,
        String originalFilename,
        String mimeType
) {
}
