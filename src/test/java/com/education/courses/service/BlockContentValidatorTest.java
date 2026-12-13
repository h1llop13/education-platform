package com.education.courses.service;

import com.education.common.exception.BusinessException;
import com.education.courses.entity.BlockType;
import com.education.courses.entity.Course;
import com.education.files.entity.StoredFile;
import com.education.files.repository.StoredFileRepository;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class BlockContentValidatorTest {
    private final StoredFileRepository files = mock(StoredFileRepository.class);
    private final BlockContentValidator validator = new BlockContentValidator(files);

    @Test
    void preservesCodeWhitespaceAndRejectsEmptyContent() {
        String code = "\n    return 42;\n";
        assertThat(validator.validate(BlockType.CODE, Map.of("code", code), 1L)).containsEntry("code", code);
        assertThatThrownBy(() -> validator.validate(BlockType.TEXT, Map.of("text", "   "), 1L))
                .isInstanceOf(BusinessException.class);
        assertThat(validator.validate(BlockType.TEST, Map.of("correctAnswer", "secret"), 1L)).isEmpty();
    }

    @Test
    void rejectsExecutableAndMalformedLinks() {
        for (String url : new String[]{"javascript:alert(1)", "data:text/html,test", "file:///etc/passwd", "//example.com", "https:bad", "https://bad host"}) {
            assertThatThrownBy(() -> validator.validate(BlockType.LINK, Map.of("url", url, "title", "Ссылка"), 1L))
                    .as(url).isInstanceOf(BusinessException.class);
        }
        assertThat(validator.validate(BlockType.LINK, Map.of("url", "https://example.com", "title", "Ссылка"), 1L))
                .containsEntry("url", "https://example.com");
    }

    @Test
    void validatesFileOwnershipAndDoesNotExposePrivateFields() {
        when(files.findById(10L)).thenReturn(Optional.of(StoredFile.builder().id(10L)
                .course(Course.builder().id(1L).build()).build()));
        assertThat(validator.validate(BlockType.IMAGE, Map.of("url", "/api/v1/files/10/content", "correctAnswer", "secret"), 1L))
                .containsEntry("url", "/api/v1/files/10/content").doesNotContainKey("correctAnswer");
        assertThatThrownBy(() -> validator.validate(BlockType.IMAGE, Map.of("url", "/api/v1/files/10/content"), 2L))
                .isInstanceOf(BusinessException.class).hasMessageContaining("другому курсу");
    }
}
