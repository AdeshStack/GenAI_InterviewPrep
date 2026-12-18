package com.big4.dsatracker.practice;

import com.big4.dsatracker.ai.AiServiceException;
import com.big4.dsatracker.practice.PracticeDtos.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// HTTP contract of the practice API; the service is mocked (no DB, no AI).
@WebMvcTest(PracticeController.class)
@AutoConfigureMockMvc(addFilters = false)
class PracticeControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PracticeService practiceService;

    private static SessionView emptySession() {
        return new SessionView(1, "Alice", "java", "Java", Difficulty.MEDIUM, LocalDate.of(2026, 12, 14), null,
                false, 80, new Summary(0, 0, 0, 0, 0, 0, 0, "F", List.of()), List.of());
    }

    @Test
    void start_returns201() throws Exception {
        when(practiceService.start(eq("anonymous"), any())).thenReturn(emptySession());

        mockMvc.perform(post("/api/practice/sessions").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tracker":"java","difficulty":"MEDIUM","candidateName":"Alice","count":10}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.topicLabel").value("Java"))
                .andExpect(jsonPath("$.passScore").value(80));
    }

    @Test
    void start_validatesInput() throws Exception {
        String[] bad = {
                "{\"tracker\":\"java\",\"difficulty\":\"MEDIUM\",\"candidateName\":\"\"}",          // no name
                "{\"tracker\":\"java\",\"difficulty\":\"MEDIUM\",\"candidateName\":\"A\",\"count\":50}", // too many
                "{\"tracker\":\"java\",\"difficulty\":\"EXTREME\",\"candidateName\":\"A\"}",          // bad enum
                "{\"tracker\":\"../etc\",\"difficulty\":\"LOW\",\"candidateName\":\"A\"}"             // bad tracker
        };
        for (String body : bad) {
            mockMvc.perform(post("/api/practice/sessions").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(practiceService);
    }

    @Test
    void answer_whenAiIsDown_returns503() throws Exception {
        when(practiceService.answer(anyString(), anyLong(), anyInt(), anyString()))
                .thenThrow(new AiServiceException("down", new RuntimeException()));

        mockMvc.perform(post("/api/practice/sessions/1/answers/1").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answer\":\"HashMap uses buckets\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void answer_tooLong_isRejected() throws Exception {
        mockMvc.perform(post("/api/practice/sessions/1/answers/1").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answer\":\"" + "a".repeat(4001) + "\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(practiceService);
    }

    @Test
    void saveToMisc_requiresAtLeastOnePosition() throws Exception {
        mockMvc.perform(post("/api/practice/sessions/1/save-to-misc").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"positions\":[]}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(practiceService);
    }
}
