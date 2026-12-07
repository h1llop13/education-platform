package com.education.files.controller;

import com.education.files.dto.FileContent;
import com.education.files.dto.FileUploadResponse;
import com.education.files.service.FileService;
import com.education.users.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/v1/files")
@RequiredArgsConstructor
public class FileController {

    private final FileService fileService;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<FileUploadResponse> uploadFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "courseId", required = false) Long courseId,
            @AuthenticationPrincipal CustomUserDetails userDetails) {

        FileUploadResponse response = fileService.uploadFile(file, courseId, userDetails);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<Resource> downloadFile(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails userDetails) {

        FileContent fileContent = fileService.getFileForContent(id, userDetails);

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(fileContent.originalFilename(), StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .body(fileContent.resource());
    }

    /**
     * Отдаёт файл для просмотра в уроке. В отличие от download, сохраняет MIME-тип
     * и не заставляет браузер скачать изображение или видео.
     */
    @GetMapping("/{id}/content")
    public ResponseEntity<Resource> getFileContent(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails userDetails) {

        FileContent fileContent = fileService.getFileForContent(id, userDetails);

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(fileContent.mimeType()))
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline()
                                .filename(fileContent.originalFilename(), StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .body(fileContent.resource());
    }
}
