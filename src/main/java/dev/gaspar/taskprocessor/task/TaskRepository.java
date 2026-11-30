package dev.gaspar.taskprocessor.task;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaskRepository extends JpaRepository<Task, UUID> {

  Page<Task> findByStatus(TaskStatus status, Pageable page);
  Page<Task> findAll(Pageable page);
  List<Task> findByStatus(TaskStatus status);

}
