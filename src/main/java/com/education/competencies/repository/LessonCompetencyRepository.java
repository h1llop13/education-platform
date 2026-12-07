package com.education.competencies.repository;

import com.education.competencies.entity.LessonCompetency;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LessonCompetencyRepository extends JpaRepository<LessonCompetency, Long> {

    List<LessonCompetency> findByLessonIdOrderByCompetencyCodeAsc(Long lessonId);

    boolean existsByLessonIdAndCompetencyId(Long lessonId, Long competencyId);

    boolean existsByCompetencyId(Long competencyId);

    long deleteByLessonIdAndCompetencyId(Long lessonId, Long competencyId);
}
