package com.big4.dsatracker.note;

import com.big4.dsatracker.note.NoteService.NoteView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;

// Personal notes per question, used by the Note button on every tracker page (static/notes/notes.js).
@RestController
@RequestMapping("/api/notes/{tracker}")
public class NoteController {

    public record NoteRequest(@Size(max = 5000, message = "Notes can be at most 5000 characters") String text) {
    }

    private static final String TRACKER = "[a-z][a-z-]{0,39}";

    private final NoteService noteService;

    public NoteController(NoteService noteService) {
        this.noteService = noteService;
    }

    @GetMapping
    public List<NoteView> list(@PathVariable @Pattern(regexp = TRACKER) String tracker,
                               @AuthenticationPrincipal UserDetails user) {
        return noteService.list(username(user), tracker);
    }

    // 200 with the saved note, or 204 when an empty text removed the note.
    @PutMapping("/{questionId}")
    public ResponseEntity<NoteView> save(@PathVariable @Pattern(regexp = TRACKER) String tracker,
                                         @PathVariable int questionId,
                                         @Valid @RequestBody NoteRequest request,
                                         @AuthenticationPrincipal UserDetails user) {
        return noteService.save(username(user), tracker, questionId, request.text())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @DeleteMapping("/{questionId}")
    public ResponseEntity<Void> delete(@PathVariable @Pattern(regexp = TRACKER) String tracker,
                                       @PathVariable int questionId,
                                       @AuthenticationPrincipal UserDetails user) {
        noteService.delete(username(user), tracker, questionId);
        return ResponseEntity.noContent().build();
    }

    private static String username(UserDetails user) {
        return user == null ? "anonymous" : user.getUsername();
    }
}
