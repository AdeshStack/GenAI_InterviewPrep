package com.big4.dsatracker.practice;

import jakarta.validation.constraints.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

// Request/response bodies of the practice API. Entities are never returned directly:
// these records control exactly what the browser sees (e.g. no reference answers up front).
public final class PracticeDtos {

    private PracticeDtos() {
    }

    // ---------- requests ----------

    public record StartRequest(
            @NotBlank @Pattern(regexp = "[a-z-]{2,40}") String tracker,
            @NotNull Difficulty difficulty,
            @NotBlank @Size(max = 60) String candidateName,
            LocalDate practiceDate,                 // null = today
            @Min(3) @Max(15) Integer count) {       // null = default (10)
    }

    public record AnswerRequest(@Size(max = 4000) String answer) {      // blank = skip
    }

    public record OverrideRequest(boolean correct) {
    }

    public record SaveToMiscRequest(@NotEmpty @Size(max = 15) List<@NotNull Integer> positions) {
    }

    // ---------- responses ----------

    public record ItemView(int position, int questionId, String title, String category,
                           boolean aiGenerated, String inspiredBy,
                           boolean answered, boolean skipped, String userAnswer,
                           Integer score, boolean correct, boolean overridden,
                           String verdict, String feedback, List<String> strengths, List<String> missingPoints,
                           String idealAnswer, boolean savedToMisc) {

        static ItemView of(PracticeAnswer a) {
            return new ItemView(a.getPosition(), a.getQuestionId(), a.getTitle(), a.getCategory(),
                    a.isAiGenerated(), a.getInspiredBy(),
                    a.isAnswered(), a.isSkipped(), a.getUserAnswer(),
                    a.getScore(), a.isCorrect(), a.isOverridden(),
                    a.getVerdict(), a.getFeedback(),
                    PracticeAnswer.split(a.getStrengths()), PracticeAnswer.split(a.getMissingPoints()),
                    a.getIdealAnswer(), a.isSavedToMisc());
        }
    }

    public record Summary(int total, int answered, int correct, int incorrect, int skipped,
                          int percent, int averageScore, String grade, List<String> weakAreas) {
    }

    public record SessionView(long id, String candidateName, String tracker, String topicLabel,
                              Difficulty difficulty, LocalDate practiceDate, Instant createdAt,
                              boolean completed, int passScore, Summary summary, List<ItemView> items) {
    }

    public record HistoryItem(long id, String candidateName, String topicLabel, Difficulty difficulty,
                              LocalDate practiceDate, Instant createdAt, boolean completed,
                              Integer percent, String grade, int total) {
    }

    public record SaveToMiscResult(int saved, int alreadyInMisc) {
    }
}
