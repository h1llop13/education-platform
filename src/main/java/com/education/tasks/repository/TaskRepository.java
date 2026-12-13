package com.education.tasks.repository;

import com.education.tasks.entity.Task;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;

public interface TaskRepository extends JpaRepository<Task, Long> {

    boolean existsByLesson_Course_IdAndTaskType(Long courseId, com.education.tasks.entity.TaskType type);

    long countByLessonId(Long lessonId);

    List<Task> findByLessonIdOrderByCreatedAtAsc(Long lessonId);

    Optional<Task> findByLessonBlockId(Long lessonBlockId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Task t where t.id = :id")
    Optional<Task> findForUpdateById(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Task t where t.lessonBlock.id = :blockId")
    Optional<Task> findForUpdateByLessonBlockId(@Param("blockId") Long blockId);

    void deleteByLessonBlockId(Long lessonBlockId);
}
