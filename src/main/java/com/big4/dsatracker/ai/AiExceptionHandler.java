package com.big4.dsatracker.ai;

import com.big4.dsatracker.practice.PracticeController;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

// Converts AI provider failures (chat window, interview practice grading) into a clean JSON 503
// instead of a 500 stack trace.
@RestControllerAdvice(assignableTypes = {AiChatController.class, PracticeController.class})
public class AiExceptionHandler {

    @ExceptionHandler(AiServiceException.class)
    public ResponseEntity<Map<String, String>> handleAiFailure(AiServiceException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("error", "The AI service is unavailable right now. Please try again."));
    }
}
