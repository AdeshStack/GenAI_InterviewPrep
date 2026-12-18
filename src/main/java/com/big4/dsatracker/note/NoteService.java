package com.big4.dsatracker.note;

import com.big4.dsatracker.question.QuestionBankService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Service
@Transactional
public class NoteService {

    public record NoteView(int questionId, String text, Instant updatedAt) {
        static NoteView of(QuestionNote n) {
            return new NoteView(n.getQuestionId(), n.getText(), n.getUpdatedAt());
        }
    }

    private final QuestionNoteRepository repository;
    private final QuestionBankService questionBankService;

    public NoteService(QuestionNoteRepository repository, QuestionBankService questionBankService) {
        this.repository = repository;
        this.questionBankService = questionBankService;
    }

    @Transactional(readOnly = true)
    public List<NoteView> list(String username, String tracker) {
        requireTracker(tracker);
        return repository.findByUsernameAndTrackerOrderByQuestionIdAsc(username, tracker)
                .stream().map(NoteView::of).toList();
    }

    // Creates or updates the note. Saving an empty note deletes it (returns empty).
    public Optional<NoteView> save(String username, String tracker, int questionId, String text) {
        requireQuestion(tracker, questionId);
        String clean = text == null ? "" : text.strip();
        Optional<QuestionNote> existing = repository.findByUsernameAndTrackerAndQuestionId(username, tracker, questionId);
        if (clean.isEmpty()) {
            existing.ifPresent(repository::delete);
            return Optional.empty();
        }
        QuestionNote note = existing.orElseGet(() -> new QuestionNote(username, tracker, questionId, clean));
        note.updateText(clean);
        return Optional.of(NoteView.of(repository.save(note)));
    }

    public void delete(String username, String tracker, int questionId) {
        requireTracker(tracker);
        repository.findByUsernameAndTrackerAndQuestionId(username, tracker, questionId).ifPresent(repository::delete);
    }

    private void requireTracker(String tracker) {
        if (questionBankService.bank(tracker).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown tracker: " + tracker);
        }
    }

    // Notes may only be attached to questions that really exist in the bank.
    private void requireQuestion(String tracker, int questionId) {
        requireTracker(tracker);
        if (questionBankService.question(tracker, questionId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown question " + questionId + " in " + tracker);
        }
    }
}
