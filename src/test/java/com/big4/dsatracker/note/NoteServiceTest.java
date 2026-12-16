package com.big4.dsatracker.note;

import com.big4.dsatracker.question.QuestionBankService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class NoteServiceTest {

    private static final QuestionBankService BANKS = new QuestionBankService(new ObjectMapper());

    private QuestionNoteRepository repository;
    private NoteService service;
    private int javaId;

    @BeforeEach
    void setUp() {
        repository = mock(QuestionNoteRepository.class);
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        service = new NoteService(repository, BANKS);
        javaId = BANKS.bank("java").orElseThrow().questions().get(0).id();
    }

    @Test
    void save_createsANewNote_withTrimmedText() {
        when(repository.findByUsernameAndTrackerAndQuestionId("alice", "java", javaId)).thenReturn(Optional.empty());

        NoteService.NoteView v = service.save("alice", "java", javaId, "  HashMap = buckets  ").orElseThrow();

        assertThat(v.text()).isEqualTo("HashMap = buckets");
        assertThat(v.questionId()).isEqualTo(javaId);
        assertThat(v.updatedAt()).isNotNull();
    }

    @Test
    void save_updatesTheExistingNote() {
        QuestionNote existing = new QuestionNote("alice", "java", javaId, "old");
        when(repository.findByUsernameAndTrackerAndQuestionId("alice", "java", javaId)).thenReturn(Optional.of(existing));

        service.save("alice", "java", javaId, "new text");

        assertThat(existing.getText()).isEqualTo("new text");
        verify(repository).save(existing);
    }

    @Test
    void save_withBlankText_deletesTheNote() {
        QuestionNote existing = new QuestionNote("alice", "java", javaId, "old");
        when(repository.findByUsernameAndTrackerAndQuestionId("alice", "java", javaId)).thenReturn(Optional.of(existing));

        assertThat(service.save("alice", "java", javaId, "   ")).isEmpty();

        verify(repository).delete(existing);
        verify(repository, never()).save(any());
    }

    @Test
    void notesAreScopedToTheUser() {
        when(repository.findByUsernameAndTrackerOrderByQuestionIdAsc("bob", "java"))
                .thenReturn(List.of(new QuestionNote("bob", "java", javaId, "bob's note")));

        assertThat(service.list("bob", "java")).extracting(NoteService.NoteView::text).containsExactly("bob's note");
        verify(repository).findByUsernameAndTrackerOrderByQuestionIdAsc("bob", "java");
    }

    @Test
    void unknownTrackerOrQuestion_is404() {
        assertThatThrownBy(() -> service.list("alice", "cobol"))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("404");
        assertThatThrownBy(() -> service.save("alice", "java", 999_999, "x"))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("404");
        verify(repository, never()).save(any());
    }

    @Test
    void everyTrackerPageCanHoldNotes() {
        for (String tracker : List.of("dsa", "dbms", "azure", "java", "docker", "system-design")) {
            int id = BANKS.bank(tracker).orElseThrow().questions().get(0).id();
            assertThat(service.save("alice", tracker, id, "note")).as(tracker).isPresent();
        }
    }
}
