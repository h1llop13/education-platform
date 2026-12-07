package com.education.tasks.repository;

import com.education.tasks.entity.Task;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TaskRepository extends JpaRepository<Task, Long> {

    long countByLessonId(Long lessonId);

    List<Task> findByLessonIdOrderByCreatedAtAsc(Long lessonId);

    Optional<Task> findByLessonBlockId(Long lessonBlockId);

    void deleteByLessonBlockId(Long lessonBlockId);
}
