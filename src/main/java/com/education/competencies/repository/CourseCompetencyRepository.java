package com.education.competencies.repository;

import com.education.competencies.entity.CourseCompetency;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CourseCompetencyRepository extends JpaRepository<CourseCompetency, Long> {

    List<CourseCompetency> findByCourseIdOrderByCompetencyCodeAsc(Long courseId);

    boolean existsByCourseIdAndCompetencyId(Long courseId, Long competencyId);

    boolean existsByCompetencyId(Long competencyId);

    long deleteByCourseIdAndCompetencyId(Long courseId, Long competencyId);
}
