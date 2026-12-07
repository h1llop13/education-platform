package com.education.competencies.service;

import com.education.common.exception.BusinessException;
import com.education.competencies.dto.CompetencyCreateRequest;
import com.education.competencies.dto.CompetencyResponse;
import com.education.competencies.dto.CompetencyUpdateRequest;
import com.education.competencies.entity.Competency;
import com.education.competencies.entity.CourseCompetency;
import com.education.competencies.entity.LessonCompetency;
import com.education.competencies.repository.CompetencyRepository;
import com.education.competencies.repository.CourseCompetencyRepository;
import com.education.competencies.repository.LessonCompetencyRepository;
import com.education.courses.entity.Course;
import com.education.courses.entity.Lesson;
import com.education.courses.repository.CourseRepository;
import com.education.courses.repository.LessonRepository;
import com.education.courses.service.CourseAccessService;
import com.education.users.entity.Role;
import com.education.users.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class CompetencyService {

    private final CompetencyRepository competencyRepository;
    private final CourseCompetencyRepository courseCompetencyRepository;
    private final LessonCompetencyRepository lessonCompetencyRepository;
    private final CourseRepository courseRepository;
    private final LessonRepository lessonRepository;
    private final CourseAccessService courseAccessService;

    @Transactional(readOnly = true)
    public List<CompetencyResponse> getCatalog() {
        return competencyRepository.findAllByOrderByCodeAsc().stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public CompetencyResponse create(CompetencyCreateRequest request, CustomUserDetails userDetails) {
        requireAdmin(userDetails);
        String code = normalizeCode(request.code());
        if (competencyRepository.existsByCode(code)) {
            throw new BusinessException("COMPETENCY_CODE_ALREADY_EXISTS", "Компетенция с таким кодом уже существует");
        }

        Competency competency = Competency.builder()
                .code(code)
                .name(request.name().trim())
                .description(trimToNull(request.description()))
                .type(request.type())
                .sourceVersion(trimToNull(request.sourceVersion()))
                .build();
        return toResponse(competencyRepository.save(competency));
    }

    @Transactional
    public CompetencyResponse update(Long competencyId, CompetencyUpdateRequest request, CustomUserDetails userDetails) {
        requireAdmin(userDetails);
        Competency competency = getCompetency(competencyId);
        String code = normalizeCode(request.code());
        if (!competency.getCode().equals(code) && competencyRepository.existsByCode(code)) {
            throw new BusinessException("COMPETENCY_CODE_ALREADY_EXISTS", "Компетенция с таким кодом уже существует");
        }

        competency.setCode(code);
        competency.setName(request.name().trim());
        competency.setDescription(trimToNull(request.description()));
        competency.setType(request.type());
        competency.setSourceVersion(trimToNull(request.sourceVersion()));
        return toResponse(competencyRepository.save(competency));
    }

    @Transactional
    public void delete(Long competencyId, CustomUserDetails userDetails) {
        requireAdmin(userDetails);
        Competency competency = getCompetency(competencyId);
        if (courseCompetencyRepository.existsByCompetencyId(competencyId)
                || lessonCompetencyRepository.existsByCompetencyId(competencyId)) {
            throw new BusinessException("COMPETENCY_IN_USE", "Нельзя удалить компетенцию, привязанную к курсу или уроку");
        }
        competencyRepository.delete(competency);
    }

    @Transactional(readOnly = true)
    public List<CompetencyResponse> getCourseCompetencies(Long courseId, CustomUserDetails userDetails) {
        courseAccessService.checkAccess(courseId, userDetails);
        return courseCompetencyRepository.findByCourseIdOrderByCompetencyCodeAsc(courseId).stream()
                .map(link -> toResponse(link.getCompetency()))
                .toList();
    }

    @Transactional
    public CompetencyResponse assignToCourse(Long courseId, Long competencyId, CustomUserDetails userDetails) {
        Course course = getCourse(courseId);
        requireCourseOwnership(course, userDetails);
        Competency competency = getCompetency(competencyId);
        if (courseCompetencyRepository.existsByCourseIdAndCompetencyId(courseId, competencyId)) {
            throw new BusinessException("COMPETENCY_ALREADY_ASSIGNED", "Компетенция уже привязана к курсу");
        }

        courseCompetencyRepository.save(CourseCompetency.builder()
                .course(course)
                .competency(competency)
                .build());
        return toResponse(competency);
    }

    @Transactional
    public void removeFromCourse(Long courseId, Long competencyId, CustomUserDetails userDetails) {
        requireCourseOwnership(getCourse(courseId), userDetails);
        if (courseCompetencyRepository.deleteByCourseIdAndCompetencyId(courseId, competencyId) == 0) {
            throw new BusinessException("COMPETENCY_ASSIGNMENT_NOT_FOUND", "Привязка компетенции к курсу не найдена");
        }
    }

    @Transactional(readOnly = true)
    public List<CompetencyResponse> getLessonCompetencies(Long lessonId, CustomUserDetails userDetails) {
        Lesson lesson = getLesson(lessonId);
        courseAccessService.checkAccess(lesson.getCourse().getId(), userDetails);
        if (!Boolean.TRUE.equals(lesson.getIsPublished()) && !isCourseOwnerOrAdmin(lesson.getCourse(), userDetails)) {
            throw new BusinessException("ACCESS_DENIED", "Доступ к уроку запрещён");
        }
        return lessonCompetencyRepository.findByLessonIdOrderByCompetencyCodeAsc(lessonId).stream()
                .map(link -> toResponse(link.getCompetency()))
                .toList();
    }

    @Transactional
    public CompetencyResponse assignToLesson(Long lessonId, Long competencyId, CustomUserDetails userDetails) {
        Lesson lesson = getLesson(lessonId);
        requireCourseOwnership(lesson.getCourse(), userDetails);
        Competency competency = getCompetency(competencyId);
        if (lessonCompetencyRepository.existsByLessonIdAndCompetencyId(lessonId, competencyId)) {
            throw new BusinessException("COMPETENCY_ALREADY_ASSIGNED", "Компетенция уже привязана к уроку");
        }

        lessonCompetencyRepository.save(LessonCompetency.builder()
                .lesson(lesson)
                .competency(competency)
                .build());
        return toResponse(competency);
    }

    @Transactional
    public void removeFromLesson(Long lessonId, Long competencyId, CustomUserDetails userDetails) {
        Lesson lesson = getLesson(lessonId);
        requireCourseOwnership(lesson.getCourse(), userDetails);
        if (lessonCompetencyRepository.deleteByLessonIdAndCompetencyId(lessonId, competencyId) == 0) {
            throw new BusinessException("COMPETENCY_ASSIGNMENT_NOT_FOUND", "Привязка компетенции к уроку не найдена");
        }
    }

    private Competency getCompetency(Long competencyId) {
        return competencyRepository.findById(competencyId)
                .orElseThrow(() -> new BusinessException("COMPETENCY_NOT_FOUND", "Компетенция не найдена"));
    }

    private Course getCourse(Long courseId) {
        return courseRepository.findById(courseId)
                .orElseThrow(() -> new BusinessException("COURSE_NOT_FOUND", "Курс не найден"));
    }

    private Lesson getLesson(Long lessonId) {
        return lessonRepository.findById(lessonId)
                .orElseThrow(() -> new BusinessException("LESSON_NOT_FOUND", "Урок не найден"));
    }

    private void requireAdmin(CustomUserDetails userDetails) {
        if (!Role.ADMIN.name().equals(userDetails.getRole())) {
            throw new BusinessException("FORBIDDEN", "Только администратор может управлять справочником компетенций");
        }
    }

    private void requireCourseOwnership(Course course, CustomUserDetails userDetails) {
        if (!isCourseOwnerOrAdmin(course, userDetails)) {
            throw new BusinessException("FORBIDDEN", "У вас нет прав на изменение компетенций этого курса");
        }
    }

    private boolean isCourseOwnerOrAdmin(Course course, CustomUserDetails userDetails) {
        return course.getAuthor().getId().equals(userDetails.getId())
                || Role.ADMIN.name().equals(userDetails.getRole());
    }

    private String normalizeCode(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
    }

    private String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private CompetencyResponse toResponse(Competency competency) {
        return new CompetencyResponse(
                competency.getId(),
                competency.getCode(),
                competency.getName(),
                competency.getDescription(),
                competency.getType(),
                competency.getSourceVersion()
        );
    }
}
