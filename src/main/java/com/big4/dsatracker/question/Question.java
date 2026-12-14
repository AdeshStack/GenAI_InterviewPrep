package com.big4.dsatracker.question;

import com.fasterxml.jackson.annotation.JsonInclude;

// One interview question from a tracker's question bank
// (src/main/resources/questions/{tracker}.json). Fields that a tracker
// does not use are omitted from the JSON (e.g. DSA has no answer, only a link).
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Question(
        int id,              // stable id: progress rows (TrackerProgress.itemId) point to it
        Integer number,      // display number, when it differs from id (DBMS, Azure)
        String category,     // e.g. "Java Core & JVM", "Arrays"
        String level,        // Easy / Medium / Hard (DSA only for now)
        String title,        // the question itself
        String answer,       // reference answer
        String answerFormat, // "text" or "html"
        String link) {       // external link (LeetCode for DSA)

    public boolean hasAnswer() {
        return answer != null && !answer.isBlank();
    }
}
