package com.big4.dsatracker.ai;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.util.Map;

// REST API for the floating chat window. All endpoints require login (see SecurityConfig).
//   POST   /api/ai/chat          full answer as JSON         {"answer": "..."}
//   POST   /api/ai/chat/stream   answer streamed as plain text (used by the chat window)
//   DELETE /api/ai/chat?chatId=  forget the conversation ("New chat")
// Validation: Spring MVC (6.1+) validates @Valid bodies and constrained @RequestParam values itself
// and returns 400. Do not add @Validated to the class: that switches to AOP validation, which returns 500.
@RestController
@RequestMapping("/api/ai/chat")
public class AiChatController {

    private final InterviewChatService chatService;

    public AiChatController(InterviewChatService chatService) {
        this.chatService = chatService;
    }

    @PostMapping
    public Map<String, String> ask(@Valid @RequestBody ChatRequest request,
                                   @AuthenticationPrincipal UserDetails user) {
        String answer = chatService.ask(conversationId(user, request.chatId()), request.topic(), request.message());
        return Map.of("answer", answer);
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_PLAIN_VALUE + ";charset=UTF-8")
    public Flux<String> stream(@Valid @RequestBody ChatRequest request,
                               @AuthenticationPrincipal UserDetails user) {
        return chatService.stream(conversationId(user, request.chatId()), request.topic(), request.message());
    }

    @DeleteMapping
    public ResponseEntity<Void> clear(@RequestParam @Pattern(regexp = "[A-Za-z0-9-]{8,64}") String chatId,
                                      @AuthenticationPrincipal UserDetails user) {
        chatService.clear(conversationId(user, chatId));
        return ResponseEntity.noContent().build();
    }

    private String conversationId(UserDetails user, String chatId) {
        // user is null only in slice tests that skip the security filters
        String username = user == null ? "anonymous" : user.getUsername();
        return InterviewChatService.conversationId(username, chatId);
    }
}
