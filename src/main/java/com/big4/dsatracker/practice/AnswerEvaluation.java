package com.big4.dsatracker.practice;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import java.util.List;

// What the AI grader returns for one answer. Spring AI's structured output
// (.call().entity(AnswerEvaluation.class)) turns this record into a JSON schema that is
// sent to the model, then maps the model's JSON reply back into this record.
// The descriptions below become part of that schema, so they guide the model.
public record AnswerEvaluation(
        @JsonPropertyDescription("Score from 0 to 100 for how well the answer would satisfy an interviewer at this difficulty")
        int score,

        @JsonPropertyDescription("One short verdict, at most 8 words, e.g. 'Correct and well explained' or 'Partially correct'")
        String verdict,

        @JsonPropertyDescription("What the candidate got right, 0 to 3 short points")
        List<String> strengths,

        @JsonPropertyDescription("Important points that are missing or wrong, 0 to 4 short points")
        List<String> missingPoints,

        @JsonPropertyDescription("2 to 3 sentences of direct, encouraging feedback addressed to the candidate as 'you'")
        String feedback,

        @JsonPropertyDescription("A model interview answer at this difficulty, under 150 words, plain text")
        String idealAnswer) {
}
