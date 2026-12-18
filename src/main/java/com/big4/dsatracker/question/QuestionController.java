package com.big4.dsatracker.question;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

// Read-only question bank API (login required, like every /api/** endpoint).
//   GET /api/questions                 list of trackers with question counts
//   GET /api/questions/{tracker}       the whole bank (used by the tracker pages)
//   GET /api/questions/{tracker}/{id}  one question
@RestController
@RequestMapping("/api/questions")
public class QuestionController {

    public record BankSummary(String tracker, String label, int count) {}

    private final QuestionBankService questionBankService;

    public QuestionController(QuestionBankService questionBankService) {
        this.questionBankService = questionBankService;
    }

    @GetMapping
    public List<BankSummary> banks() {
        return questionBankService.banks().stream()
                .map(b -> new BankSummary(b.tracker(), b.label(), b.questions().size()))
                .toList();
    }

    @GetMapping("/{tracker}")
    public QuestionBank bank(@PathVariable String tracker) {
        return questionBankService.bank(tracker)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown tracker: " + tracker));
    }

    @GetMapping("/{tracker}/{id}")
    public Question question(@PathVariable String tracker, @PathVariable int id) {
        return questionBankService.question(tracker, id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Question not found"));
    }
}
