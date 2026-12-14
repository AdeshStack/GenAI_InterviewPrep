package com.big4.dsatracker.question;

import java.util.List;

// All questions of one tracker, e.g. tracker = "java", label = "Java".
public record QuestionBank(String tracker, String label, List<Question> questions) {

    public QuestionBank {
        questions = List.copyOf(questions);
    }
}
