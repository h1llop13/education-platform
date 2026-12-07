package com.education.files.service;

import com.education.common.exception.BusinessException;
import com.education.courses.entity.Course;
import com.education.courses.entity.CourseStatus;
import com.education.courses.repository.CourseRepository;
import com.education.courses.service.CourseAccessService;
import com.education.files.dto.FileUploadResponse;
import com.education.files.dto.FileContent;
import com.education.files.entity.StoredFile;
import com.education.files.repository.StoredFileRepository;
import com.education.users.entity.Role;
import com.education.users.entity.User;
import com.education.users.repository.UserRepository;
import com.education.users.security.CustomUserDetails;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("FileService Unit Tests")
class FileServiceTest {

    @Mock
    private StorageService storageService;

    @Mock
    private StoredFileRepository storedFileRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private CourseAccessService courseAccessService;

    @InjectMocks
    private FileService fileService;

    private User teacherUser;
    private CustomUserDetails teacherDetails;

    @BeforeEach
    void setUp() {
        teacherUser = User.builder()
                .id(1L)
                .email("teacher@test.com")
                .role(Role.TEACHER)
                .build();

        teacherDetails = new CustomUserDetails(teacherUser);

        // Устанавливаем значения из конфигурации через reflection
        ReflectionTestUtils.setField(fileService, "allowedMimeTypes",
                "image/jpeg,image/png,application/pdf");
        ReflectionTestUtils.setField(fileService, "maxFileSizeBytes", 52428800L);
    }

    @Test
    @DisplayName("Загрузка файла с допустимым MIME-типом должна быть успешной")
    void uploadFile_WithValidMimeType_ShouldSucceed() {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "test.jpg",
                "image/jpeg",
                new byte[]{(byte) 0xff, (byte) 0xd8, (byte) 0xff, 1}
        );

        when(userRepository.findById(1L)).thenReturn(Optional.of(teacherUser));
        when(storageService.storeFile(any(), anyString())).thenReturn("uuid.jpg");
        when(storedFileRepository.save(any(StoredFile.class))).thenAnswer(invocation -> {
            StoredFile storedFile = invocation.getArgument(0);
            storedFile.setId(100L);
            return storedFile;
        });

        FileUploadResponse response = fileService.uploadFile(file, null, teacherDetails);

        assertThat(response).isNotNull();
        assertThat(response.id()).isEqualTo(100L);
        assertThat(response.mimeType()).isEqualTo("image/jpeg");
        verify(storageService, times(1)).storeFile(eq(file), anyString());
    }

    @Test
    @DisplayName("Загрузка файла с недопустимым MIME-типом должна быть отклонена")
    void uploadFile_WithInvalidMimeType_ShouldThrowException() {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "test.exe",
                "application/x-executable",
                "malicious content".getBytes()
        );

        when(userRepository.findById(1L)).thenReturn(Optional.of(teacherUser));

        assertThatThrownBy(() -> fileService.uploadFile(file, null, teacherDetails))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Недопустимый тип файла");

        verify(storageService, never()).storeFile(any(), anyString());
    }

    @Test
    void uploadFile_RejectsSpoofedMimeType() {
        MockMultipartFile file = new MockMultipartFile("file", "fake.png", "image/png", "not an image".getBytes());
        when(userRepository.findById(1L)).thenReturn(Optional.of(teacherUser));
        assertThatThrownBy(() -> fileService.uploadFile(file, null, teacherDetails))
                .isInstanceOf(BusinessException.class).hasMessageContaining("Содержимое файла");
        verify(storageService, never()).storeFile(any(), anyString());
    }

    @Test
    void copiedFileIsRemovedWhenCourseTransactionRollsBack() {
        Course original = Course.builder().id(10L).author(teacherUser).build();
        Course copy = Course.builder().id(20L).author(teacherUser).build();
        StoredFile source = StoredFile.builder().id(30L).course(original).storedFilename("source")
                .originalFilename("image.png").mimeType("image/png").sizeBytes(10L).uploadedBy(teacherUser).build();
        when(storedFileRepository.findById(30L)).thenReturn(Optional.of(source));
        when(storedFileRepository.save(any())).thenAnswer(invocation -> {
            StoredFile saved = invocation.getArgument(0);
            saved.setId(40L);
            return saved;
        });
        TransactionSynchronizationManager.initSynchronization();
        try {
            assertThat(fileService.copyCourseFile(30L, original, copy, teacherUser)).isEqualTo(40L);
            var name = org.mockito.ArgumentCaptor.forClass(String.class);
            verify(storageService).copyFile(eq("source"), name.capture());
            TransactionSynchronizationManager.getSynchronizations().forEach(
                    sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
            verify(storageService).deleteFile(name.getValue());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("Загрузка файла превышающего максимальный размер должна быть отклонена")
    void uploadFile_ExceedingMaxSize_ShouldThrowException() {
        // Создаем файл размером больше лимита (50MB + 1 байт)
        byte[] largeContent = new byte[52428801];
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "large.jpg",
                "image/jpeg",
                largeContent
        );

        when(userRepository.findById(1L)).thenReturn(Optional.of(teacherUser));

        assertThatThrownBy(() -> fileService.uploadFile(file, null, teacherDetails))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Размер файла превышает допустимый лимит");

        verify(storageService, never()).storeFile(any(), anyString());
    }

    @Test
    @DisplayName("Загрузка файла в чужой курс должна быть запрещена")
    void uploadFile_ToOtherCourse_ShouldThrowForbidden() {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "test.jpg",
                "image/jpeg",
                new byte[]{(byte) 0xff, (byte) 0xd8, (byte) 0xff, 1}
        );

        User otherTeacher = User.builder()
                .id(2L)
                .email("other@test.com")
                .role(Role.TEACHER)
                .build();

        Course course = Course.builder()
                .id(100L)
                .title("Other Course")
                .author(otherTeacher)
                .status(CourseStatus.DRAFT)
                .build();

        when(userRepository.findById(1L)).thenReturn(Optional.of(teacherUser));
        when(courseRepository.findById(100L)).thenReturn(Optional.of(course));
        doThrow(new BusinessException("FORBIDDEN", "Нет прав на загрузку файлов в этот курс"))
                .when(courseAccessService).checkEditAccess(100L, teacherDetails);

        assertThatThrownBy(() -> fileService.uploadFile(file, 100L, teacherDetails))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Нет прав на загрузку файлов в этот курс");

        verify(storageService, never()).storeFile(any(), anyString());
    }

    @Test
    @DisplayName("Загрузка файла в свой курс должна быть успешной")
    void uploadFile_ToOwnCourse_ShouldSucceed() {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "test.jpg",
                "image/jpeg",
                new byte[]{(byte) 0xff, (byte) 0xd8, (byte) 0xff, 1}
        );

        Course course = Course.builder()
                .id(100L)
                .title("My Course")
                .author(teacherUser)
                .status(CourseStatus.DRAFT)
                .build();

        when(userRepository.findById(1L)).thenReturn(Optional.of(teacherUser));
        when(courseRepository.findById(100L)).thenReturn(Optional.of(course));
        when(storageService.storeFile(any(), anyString())).thenReturn("uuid.jpg");
        when(storedFileRepository.save(any(StoredFile.class))).thenAnswer(invocation -> {
            StoredFile storedFile = invocation.getArgument(0);
            storedFile.setId(100L);
            return storedFile;
        });

        FileUploadResponse response = fileService.uploadFile(file, 100L, teacherDetails);

        assertThat(response).isNotNull();
        verify(storageService, times(1)).storeFile(eq(file), anyString());
    }

    @Test
    @DisplayName("Файл для показа в уроке сохраняет исходный MIME-тип")
    void getFileForContent_WithOwner_ShouldReturnResourceMetadata() {
        StoredFile storedFile = StoredFile.builder()
                .id(100L)
                .originalFilename("lesson-image.png")
                .storedFilename("uuid.png")
                .mimeType("image/png")
                .sizeBytes(10L)
                .uploadedBy(teacherUser)
                .build();
        ByteArrayResource resource = new ByteArrayResource("content".getBytes());

        when(storedFileRepository.findById(100L)).thenReturn(Optional.of(storedFile));
        when(storageService.loadFileAsResource("uuid.png")).thenReturn(resource);

        FileContent result = fileService.getFileForContent(100L, teacherDetails);

        assertThat(result.resource()).isSameAs(resource);
        assertThat(result.originalFilename()).isEqualTo("lesson-image.png");
        assertThat(result.mimeType()).isEqualTo("image/png");
    }
}
