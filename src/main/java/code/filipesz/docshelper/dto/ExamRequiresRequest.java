package code.filipesz.docshelper.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record ExamRequiresRequest(
        @NotNull(message = "Wybierz liczbę zadań.")
        @Min(value = 1, message = "Liczba zadań musi wynosić co najmniej 1.")
        @Max(value = ExamRequiresRequest.MAX_TASKS,
                message = "Liczba zadań nie może przekraczać " + ExamRequiresRequest.MAX_TASKS + ".")
        Integer tasksCount,
        String instructions
) {
    public static final int MAX_TASKS = 12;
}
