package com.education.competencies.repository;

import com.education.competencies.entity.Competency;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CompetencyRepository extends JpaRepository<Competency, Long> {

    List<Competency> findAllByOrderByCodeAsc();

    Optional<Competency> findByCode(String code);

    boolean existsByCode(String code);
}
