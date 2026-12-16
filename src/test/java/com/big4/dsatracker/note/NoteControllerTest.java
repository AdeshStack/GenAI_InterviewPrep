package com.big4.dsatracker.note;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(NoteController.class)
@AutoConfigureMockMvc(addFilters = false)
class NoteControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private NoteService noteService;

    @Test
    void list_returnsNotes() throws Exception {
        when(noteService.list("anonymous", "java"))
                .thenReturn(List.of(new NoteService.NoteView(5, "my note", Instant.parse("2026-12-16T10:00:00Z"))));

        mockMvc.perform(get("/api/notes/java"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].questionId").value(5))
                .andExpect(jsonPath("$[0].text").value("my note"));
    }

    @Test
    void save_returns200WithTheNote_or204WhenEmptied() throws Exception {
        when(noteService.save("anonymous", "java", 5, "short answer"))
                .thenReturn(Optional.of(new NoteService.NoteView(5, "short answer", Instant.now())));
        when(noteService.save("anonymous", "java", 5, "")).thenReturn(Optional.empty());

        mockMvc.perform(put("/api/notes/java/5").contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"short answer\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value("short answer"));
        mockMvc.perform(put("/api/notes/java/5").contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"\"}"))
                .andExpect(status().isNoContent());
    }

    @Test
    void tooLongNote_orBadTracker_is400() throws Exception {
        mockMvc.perform(put("/api/notes/java/5").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"" + "a".repeat(5001) + "\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/notes/BAD_tracker"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(noteService);
    }

    @Test
    void delete_returns204() throws Exception {
        mockMvc.perform(delete("/api/notes/java/5")).andExpect(status().isNoContent());
        verify(noteService).delete("anonymous", "java", 5);
    }
}
