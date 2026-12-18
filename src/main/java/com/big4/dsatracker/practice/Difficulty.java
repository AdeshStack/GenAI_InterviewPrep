package com.big4.dsatracker.practice;

// Difficulty chosen on the setup screen. It does two things:
//  1. DSA questions have a level, so they are filtered by it (Easy / Medium / Hard).
//  2. The AI grader is told how deep an answer must be for this level, so the same
//     answer can pass at LOW but fail at HIGH. See prompts/answer-grader.st.
public enum Difficulty {

    LOW("Easy", "Entry level. A correct definition and the main idea are enough to pass."),
    MEDIUM("Medium", "Intermediate. Expect the key concepts, a practical example and common trade-offs."),
    HIGH("Hard", "Advanced. Expect depth: internals, edge cases, trade-offs, performance and real-world experience.");

    private final String dsaLevel;
    private final String expectation;

    Difficulty(String dsaLevel, String expectation) {
        this.dsaLevel = dsaLevel;
        this.expectation = expectation;
    }

    public String dsaLevel() {
        return dsaLevel;
    }

    public String expectation() {
        return expectation;
    }
}
