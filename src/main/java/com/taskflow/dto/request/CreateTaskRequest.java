package com.taskflow.dto.request;

import com.taskflow.entity.Priority;
import com.taskflow.entity.TaskStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

@Data
public class CreateTaskRequest {

    @NotBlank(message = "Title is required")
    @Size(min = 2, max = 200, message = "Title must be between 2 and 200 characters")
    private String title;

    @Size(max = 2000, message = "Description cannot exceed 2000 characters")
    private String description;

    private Priority priority;   // optional — defaults to MEDIUM via @PrePersist

    private TaskStatus status;   // optional — defaults to TODO via @PrePersist

    private LocalDate dueDate;   // optional

    private Long assignedToId;   // optional — null means unassigned
}
