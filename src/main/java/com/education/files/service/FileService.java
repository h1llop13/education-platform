package com.education.files.service;

import com.education.common.exception.BusinessException;
import com.education.courses.entity.Course;
import com.education.courses.repository.CourseRepository;
import com.education.courses.service.CourseAccessService;
import com.education.files.dto.FileContent;
import com.education.files.dto.FileUploadResponse;
import com.education.files.entity.StoredFile;
import com.education.files.repository.StoredFileRepository;
import com.education.users.entity.User;
import com.education.users.repository.UserRepository;
import com.education.users.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

@Service
@RequiredArgsConstructor
public class FileService {

    private final StorageService storageService;
    private final StoredFileRepository storedFileRepository;
    private final UserRepository userRepository;
    private final CourseRepository courseRepository;
    private final CourseAccessService courseAccessService;

    @Value("${app.storage.allowed-mime-types}")
    private String allowedMimeTypes;

    @Value("${app.storage.max-file-size-bytes}")
    private long maxFileSizeBytes;

    @Transactional
    public FileUploadResponse uploadFile(MultipartFile file, Long courseId, CustomUserDetails userDetails) {
        User uploader = userRepository.findById(userDetails.getId())
                .orElseThrow(() -> new BusinessException("USER_NOT_FOUND", "Пользователь не найден"));

        // 1. Проверка MIME-типа (п. 6.3 ТЗ)
        List<String> allowedTypes = Arrays.asList(allowedMimeTypes.split(","));
        String contentType = file.getContentType();
        if (contentType == null || !allowedTypes.contains(contentType)) {
            throw new BusinessException("INVALID_FILE_TYPE", "Недопустимый тип файла. Разрешены: " + allowedMimeTypes);
        }
        // 2. Проверка размера (п. 6.3 ТЗ)
        if (file.getSize() > maxFileSizeBytes) {
            throw new BusinessException("FILE_TOO_LARGE", "Размер файла превышает допустимый лимит");
        }
        if (!matchesSignature(file, contentType)) {
            throw new BusinessException("INVALID_FILE_TYPE", "Содержимое файла не соответствует заявленному типу");
        }

        // 3. Проверка прав на курс (если файл привязывается к курсу)
        Course course = null;
        if (courseId != null) {
            course = courseRepository.findById(courseId)
                    .orElseThrow(() -> new BusinessException("COURSE_NOT_FOUND", "Курс не найден"));

            courseAccessService.checkEditAccess(courseId, userDetails);
        }

        // 4. Генерация безопасного имени файла (п. 6.3 ТЗ)
        String originalFilename = file.getOriginalFilename();
        String extension = originalFilename != null && originalFilename.contains(".")
                ? originalFilename.substring(originalFilename.lastIndexOf("."))
                : "";
        String storedFileName = UUID.randomUUID().toString() + extension;

        // 5. Сохранение в хранилище и БД
        storageService.storeFile(file, storedFileName);

        StoredFile storedFile = StoredFile.builder()
                .originalFilename(originalFilename != null ? originalFilename : "unknown")
                .storedFilename(storedFileName)
                .mimeType(contentType)
                .sizeBytes(file.getSize())
                .course(course)
                .uploadedBy(uploader)
                .build();

        StoredFile savedFile = storedFileRepository.save(storedFile);

        return new FileUploadResponse(
                savedFile.getId(),
                savedFile.getOriginalFilename(),
                savedFile.getMimeType(),
                savedFile.getSizeBytes(),
                "/api/v1/files/" + savedFile.getId() + "/download"
        );
    }

    @Transactional(readOnly = true)
    public Resource getFileForDownload(Long fileId, CustomUserDetails userDetails) {
        return getAccessibleFile(fileId, userDetails).resource();
    }

    public Long copyCourseFile(Long fileId, Course original, Course copy, User author) {
        StoredFile source = storedFileRepository.findById(fileId)
                .orElseThrow(() -> new BusinessException("FILE_NOT_FOUND", "Материал курса не найден"));
        if (source.getCourse() == null || !source.getCourse().getId().equals(original.getId())) {
            throw new BusinessException("FORBIDDEN", "Материал не принадлежит исходному курсу");
        }
        String targetName = UUID.randomUUID().toString();
        storageService.copyFile(source.getStoredFilename(), targetName);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) storageService.deleteFile(targetName);
            }
        });
        StoredFile saved = storedFileRepository.save(StoredFile.builder()
                .originalFilename(source.getOriginalFilename())
                .storedFilename(targetName)
                .mimeType(source.getMimeType())
                .sizeBytes(source.getSizeBytes())
                .course(copy)
                .uploadedBy(author)
                .build());
        return saved.getId();
    }

    private boolean matchesSignature(MultipartFile file, String contentType) {
        try (InputStream input = file.getInputStream()) {
            byte[] header = input.readNBytes(16);
            return switch (contentType) {
                case "image/jpeg" -> startsWith(header, new byte[]{(byte) 0xff, (byte) 0xd8, (byte) 0xff});
                case "image/png" -> startsWith(header, new byte[]{(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a});
                case "image/gif" -> startsWith(header, "GIF87a".getBytes(StandardCharsets.US_ASCII))
                        || startsWith(header, "GIF89a".getBytes(StandardCharsets.US_ASCII));
                case "application/pdf" -> startsWith(header, "%PDF-".getBytes(StandardCharsets.US_ASCII));
                case "video/webm" -> startsWith(header, new byte[]{0x1a, 0x45, (byte) 0xdf, (byte) 0xa3});
                case "video/mp4" -> header.length >= 12 && header[4] == 'f' && header[5] == 't'
                        && header[6] == 'y' && header[7] == 'p';
                default -> false;
            };
        } catch (IOException ex) {
            throw new BusinessException("INVALID_FILE", "Не удалось прочитать файл");
        }
    }

    private boolean startsWith(byte[] bytes, byte[] prefix) {
        if (bytes.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if (bytes[i] != prefix[i]) return false;
        }
        return true;
    }

    @Transactional(readOnly = true)
    public FileContent getFileForContent(Long fileId, CustomUserDetails userDetails) {
        return getAccessibleFile(fileId, userDetails);
    }

    private FileContent getAccessibleFile(Long fileId, CustomUserDetails userDetails) {
        StoredFile file = storedFileRepository.findById(fileId)
                .orElseThrow(() -> new BusinessException("FILE_NOT_FOUND", "Файл не найден"));

        // Проверка прав доступа перед скачиванием (п. 6.3 и 11.4 ТЗ)
        boolean isOwner = file.getUploadedBy().getId().equals(userDetails.getId());
        boolean isAdmin = "ADMIN".equals(userDetails.getRole());

        boolean hasCourseAccess = file.getCourse() != null
                && courseAccessService.hasAccess(file.getCourse(), userDetails);

        if (!isOwner && !isAdmin && !hasCourseAccess) {
            throw new BusinessException("FORBIDDEN", "Нет прав на скачивание этого файла");
        }

        return new FileContent(
                storageService.loadFileAsResource(file.getStoredFilename()),
                file.getOriginalFilename(),
                file.getMimeType()
        );
    }
}
