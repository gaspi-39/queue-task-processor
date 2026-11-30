package dev.gaspar.taskprocessor.task;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.gaspar.taskprocessor.task.dto.CreateTaskRequest;
import dev.gaspar.taskprocessor.task.dto.ScheduleTaskRequest;
import dev.gaspar.taskprocessor.task.dto.TaskResponse;
import jakarta.validation.Valid;

@RestController
public class TaskController {
    private final TaskService service;

    public TaskController(TaskService service) {
        this.service = service;
    }

    @PostMapping("/tasks")
    public ResponseEntity<TaskResponse> createTask(@Valid @RequestBody CreateTaskRequest req) {
        return ResponseEntity.accepted().body(service.createTask(req));
    }

    @PostMapping("/tasks/schedule")
    public ResponseEntity<TaskResponse> scheduleTask(@Valid @RequestBody ScheduleTaskRequest req) {
      return ResponseEntity.accepted().body(service.scheduleTask(req));
    }

    @GetMapping("/tasks")
    public ResponseEntity<Page<TaskResponse>> getTasks(
            @RequestParam(required = false) TaskStatus status,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok().body(service.getByStatus(status, pageable));
    }

    @GetMapping("/tasks/failed")
    public ResponseEntity<Page<TaskResponse>> getFailed(
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok().body(service.getByStatus(TaskStatus.FAILED, pageable));
    }

    @GetMapping("/tasks/{id}")
    public ResponseEntity<TaskResponse> getById(@PathVariable UUID id) {
        return ResponseEntity.ok().body(service.getById(id));
    }
}
