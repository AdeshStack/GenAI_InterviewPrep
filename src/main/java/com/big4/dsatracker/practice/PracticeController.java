package com.big4.dsatracker.practice;

import com.big4.dsatracker.practice.PracticeDtos.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;

// Interview Practice API (login required). Every call is scoped to the logged-in user.
//   POST /api/practice/sessions                                  start a test
//   GET  /api/practice/sessions                                  my past tests
//   GET  /api/practice/sessions/{id}                             test / report
//   POST /api/practice/sessions/{id}/answers/{position}          submit (AI grades) or skip
//   POST /api/practice/sessions/{id}/answers/{position}/override "I was right" / "mark incorrect"
//   POST /api/practice/sessions/{id}/complete                    finish, build report
//   POST /api/practice/sessions/{id}/save-to-misc                copy questions to Misc
@RestController
@RequestMapping("/api/practice/sessions")
public class PracticeController {

    private final PracticeService practiceService;

    public PracticeController(PracticeService practiceService) {
        this.practiceService = practiceService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SessionView start(@Valid @RequestBody StartRequest request, @AuthenticationPrincipal UserDetails user) {
        return practiceService.start(username(user), request);
    }

    @GetMapping
    public List<HistoryItem> history(@AuthenticationPrincipal UserDetails user) {
        return practiceService.history(username(user));
    }

    @GetMapping("/{id}")
    public SessionView get(@PathVariable long id, @AuthenticationPrincipal UserDetails user) {
        return practiceService.get(username(user), id);
    }

    @PostMapping("/{id}/answers/{position}")
    public ItemView answer(@PathVariable long id, @PathVariable int position,
                           @Valid @RequestBody AnswerRequest request, @AuthenticationPrincipal UserDetails user) {
        return practiceService.answer(username(user), id, position, request.answer());
    }

    @PostMapping("/{id}/answers/{position}/override")
    public ItemView override(@PathVariable long id, @PathVariable int position,
                             @RequestBody OverrideRequest request, @AuthenticationPrincipal UserDetails user) {
        return practiceService.override(username(user), id, position, request.correct());
    }

    @PostMapping("/{id}/complete")
    public SessionView complete(@PathVariable long id, @AuthenticationPrincipal UserDetails user) {
        return practiceService.complete(username(user), id);
    }

    @PostMapping("/{id}/save-to-misc")
    public SaveToMiscResult saveToMisc(@PathVariable long id, @Valid @RequestBody SaveToMiscRequest request,
                                       @AuthenticationPrincipal UserDetails user) {
        return practiceService.saveToMisc(username(user), id, request.positions());
    }

    private static String username(UserDetails user) {
        // user is null only in slice tests that skip the security filters
        return user == null ? "anonymous" : user.getUsername();
    }
}
