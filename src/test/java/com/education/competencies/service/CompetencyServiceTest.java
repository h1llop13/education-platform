package com.education.competencies.service;

import com.education.common.exception.BusinessException;
import com.education.competencies.dto.CompetencyCreateRequest;
import com.education.competencies.entity.Competency;
import com.education.competencies.entity.CompetencyType;
import com.education.competencies.repository.CompetencyRepository;
import com.education.competencies.repository.CourseCompetencyRepository;
import com.education.competencies.repository.LessonCompetencyRepository;
import com.education.courses.entity.Course;
import com.education.courses.repository.CourseRepository;
import com.education.courses.repository.LessonRepository;
import com.education.courses.service.CourseAccessService;
import com.education.users.entity.Role;
import com.education.users.entity.User;
import com.education.users.security.CustomUserDetails;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("CompetencyService Unit Tests")
class CompetencyServiceTest {

    @Mock
    private CompetencyRepository competencyRepository;

    @Mock
    private CourseCompetencyRepository courseCompetencyRepository;

    @Mock
    private LessonCompetencyRepository lessonCompetencyRepository;

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private LessonRepository lessonRepository;

    @Mock
    private CourseAccessService courseAccessService;

    @InjectMocks
    private CompetencyService competencyService;

    private User admin;
    private User teacher;
    private User student;
    private CustomUserDetails adminDetails;
    private CustomUserDetails teacherDetails;
    private CustomUserDetails studentDetails;

    @BeforeEach
    void setUp() {
        admin = User.builder().id(1L).role(Role.ADMIN).build();
        teacher = User.builder().id(2L).role(Role.TEACHER).build();
        student = User.builder().id(3L).role(Role.STUDENT).build();
        adminDetails = new CustomUserDetails(admin);
        teacherDetails = new CustomUserDetails(teacher);
        studentDetails = new CustomUserDetails(student);
    }

    @Test
    @DisplayName("Администратор может добавить компетенцию с нормализованным кодом")
    void create_ByAdmin_ShouldNormalizeCodeAndSave() {
        CompetencyCreateRequest request = new CompetencyCreateRequest(
                " ок 01 ", "Коммуникация", "Описание", CompetencyType.OK, "ФГОС СПО"
        );
        when(competencyRepository.existsByCode("ОК 01")).thenReturn(false);
        when(competencyRepository.save(any(Competency.class))).thenAnswer(invocation -> {
            Competency competency = invocation.getArgument(0);
            competency.setId(10L);
            return competency;
        });

        var response = competencyService.create(request, adminDetails);

        ArgumentCaptor<Competency> captor = ArgumentCaptor.forClass(Competency.class);
        verify(competencyRepository).save(captor.capture());
        assertThat(captor.getValue().getCode()).isEqualTo("ОК 01");
        assertThat(response.id()).isEqualTo(10L);
        assertThat(response.type()).isEqualTo(CompetencyType.OK);
    }

    @Test
    @DisplayName("Студент не может изменять справочник компетенций")
    void create_ByStudent_ShouldThrowForbidden() {
        CompetencyCreateRequest request = new CompetencyCreateRequest(
                "ПК 01", "Разработка", null, CompetencyType.PK, null
        );

        assertThatThrownBy(() -> competencyService.create(request, studentDetails))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Только администратор");

        verify(competencyRepository, never()).save(any());
    }

    @Test
    @DisplayName("Автор может привязать компетенцию к своему курсу")
    void assignToCourse_ByAuthor_ShouldSaveLink() {
        Course course = Course.builder().id(20L).author(teacher).build();
        Competency competency = Competency.builder()
                .id(30L)
                .code("ПК 01")
                .name("Разработка программных модулей")
                .type(CompetencyType.PK)
                .build();
        when(courseRepository.findById(20L)).thenReturn(Optional.of(course));
        when(competencyRepository.findById(30L)).thenReturn(Optional.of(competency));
        when(courseCompetencyRepository.existsByCourseIdAndCompetencyId(20L, 30L)).thenReturn(false);

        var response = competencyService.assignToCourse(20L, 30L, teacherDetails);

        verify(courseCompetencyRepository).save(any());
        assertThat(response.code()).isEqualTo("ПК 01");
    }

    @Test
    @DisplayName("Преподаватель не может привязать компетенцию к чужому курсу")
    void assignToCourse_ByNonAuthor_ShouldThrowForbidden() {
        Course course = Course.builder().id(20L).author(teacher).build();
        when(courseRepository.findById(20L)).thenReturn(Optional.of(course));

        assertThatThrownBy(() -> competencyService.assignToCourse(20L, 30L, studentDetails))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("нет прав");

        verify(competencyRepository, never()).findById(30L);
        verify(courseCompetencyRepository, never()).save(any());
    }

    @Test
    @DisplayName("Нельзя удалить компетенцию, пока она привязана к курсу")
    void delete_AssignedCompetency_ShouldThrowConflict() {
        Competency competency = Competency.builder().id(30L).build();
        when(competencyRepository.findById(30L)).thenReturn(Optional.of(competency));
        when(courseCompetencyRepository.existsByCompetencyId(30L)).thenReturn(true);

        assertThatThrownBy(() -> competencyService.delete(30L, adminDetails))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Нельзя удалить компетенцию");

        verify(competencyRepository, never()).delete(any());
    }
}
