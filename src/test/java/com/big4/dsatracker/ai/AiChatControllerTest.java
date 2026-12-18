package com.big4.dsatracker.ai;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import reactor.core.publisher.Flux;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Controller slice test: the AI service is mocked, so no Gemini call and no API key needed.
// Security filters are skipped here; login protection is covered by AuthControllerTest.
@WebMvcTest(AiChatController.class)
@AutoConfigureMockMvc(addFilters = false)
class AiChatControllerTest {

    private static final String CHAT_ID = "3f2b8c1e-0c1a-4d7e-9a55-1b2c3d4e5f60";
    private static final String CONVERSATION = "interview-chat:anonymous:" + CHAT_ID;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private InterviewChatService chatService;

    private static String body(String message, String topic, String chatId) {
        return """
                {"message": "%s", "topic": "%s", "chatId": "%s"}
                """.formatted(message, topic, chatId);
    }

    @Test
    void ask_returnsAnswerFromService() throws Exception {
        when(chatService.ask(CONVERSATION, "java", "What is JVM?")).thenReturn("JVM runs bytecode.");

        mockMvc.perform(post("/api/ai/chat").contentType(MediaType.APPLICATION_JSON)
                        .content(body("What is JVM?", "java", CHAT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("JVM runs bytecode."));
    }

    @Test
    void stream_writesChunksAsPlainText() throws Exception {
        when(chatService.stream(CONVERSATION, "sql", "What is ACID?"))
                .thenReturn(Flux.just("ACID stands for ", "Atomicity, Consistency, Isolation, Durability."));

        MvcResult result = mockMvc.perform(post("/api/ai/chat/stream").contentType(MediaType.APPLICATION_JSON)
                        .content(body("What is ACID?", "sql", CHAT_ID)))
                .andExpect(request().asyncStarted())
                .andReturn();

        mockMvc.perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
                .andExpect(content().string("ACID stands for Atomicity, Consistency, Isolation, Durability."));
    }

    @Test
    void blankMessage_isRejected() throws Exception {
        mockMvc.perform(post("/api/ai/chat").contentType(MediaType.APPLICATION_JSON)
                        .content(body("  ", "java", CHAT_ID)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(chatService);
    }

    @Test
    void tooLongMessage_isRejected() throws Exception {
        mockMvc.perform(post("/api/ai/chat").contentType(MediaType.APPLICATION_JSON)
                        .content(body("a".repeat(2001), "java", CHAT_ID)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(chatService);
    }

    @Test
    void invalidChatId_isRejected() throws Exception {
        mockMvc.perform(post("/api/ai/chat").contentType(MediaType.APPLICATION_JSON)
                        .content(body("hi", "java", "bad id!")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(chatService);
    }

    @Test
    void aiFailure_returns503() throws Exception {
        when(chatService.ask(anyString(), anyString(), anyString()))
                .thenThrow(new AiServiceException("down", new RuntimeException("quota")));

        mockMvc.perform(post("/api/ai/chat").contentType(MediaType.APPLICATION_JSON)
                        .content(body("What is JVM?", "java", CHAT_ID)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void clear_forgetsConversation() throws Exception {
        mockMvc.perform(delete("/api/ai/chat").param("chatId", CHAT_ID))
                .andExpect(status().isNoContent());
        verify(chatService).clear(eq(CONVERSATION));
    }

    @Test
    void clear_withInvalidChatId_isRejected() throws Exception {
        mockMvc.perform(delete("/api/ai/chat").param("chatId", "x"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(chatService);
    }
}
