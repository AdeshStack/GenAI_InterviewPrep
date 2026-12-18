package com.big4.dsatracker.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.LinkedHashMap;
import java.util.Map;

// All Spring AI logic for the floating "Interview AI Coach" chat window.
// See docs/ai/02-chatclient-and-system-prompt.md, 03-chat-memory.md and 04-streaming-responses.md.
@Service
public class InterviewChatService {

    private static final Logger log = LoggerFactory.getLogger(InterviewChatService.class);

    static final String STREAM_ERROR_MESSAGE =
            "\n\n> ⚠️ The AI service is unavailable right now. Please try again in a moment.";

    // Allowed topics (id -> label shown to the model). Anything else falls back to "general",
    // so a client can never inject arbitrary text into the system prompt through this field.
    static final Map<String, String> TOPICS = new LinkedHashMap<>();

    static {
        TOPICS.put("general", "General backend interview preparation");
        TOPICS.put("java", "Core Java (OOP, collections, multithreading, JVM, Java 8+ features)");
        TOPICS.put("spring-boot", "Spring Boot, Spring Security, Spring Data JPA and microservices");
        TOPICS.put("sql", "SQL, DBMS concepts, indexing, transactions and query optimisation");
        TOPICS.put("azure", "Microsoft Azure cloud services, deployment and DevOps");
        TOPICS.put("dsa", "Data structures and algorithms");
        TOPICS.put("docker", "Docker, Kubernetes and CI/CD pipelines");
        TOPICS.put("system-design", "System design for backend services");
    }

    private final ChatClient chatClient;
    private final ChatMemory chatMemory;
    private final Resource systemPrompt;

    public InterviewChatService(ChatClient.Builder builder, ChatMemory chatMemory,
                                @Value("classpath:/prompts/interview-coach.st") Resource systemPrompt) {
        this.chatMemory = chatMemory;
        this.systemPrompt = systemPrompt;
        // The memory advisor loads this conversation's earlier messages before every call
        // and saves the new question + answer afterwards.
        this.chatClient = builder
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                .build();
    }

    // Blocking call: waits for the full answer.
    public String ask(String conversationId, String topic, String message) {
        try {
            return request(conversationId, topic, message).call().content();
        } catch (RuntimeException e) {
            log.warn("AI chat call failed for conversation {}: {}", conversationId, e.getMessage());
            throw new AiServiceException("AI service unavailable", e);
        }
    }

    // Streaming call: emits the answer piece by piece as the model generates it.
    public Flux<String> stream(String conversationId, String topic, String message) {
        return request(conversationId, topic, message)
                .stream()
                .content()
                .onErrorResume(e -> {
                    log.warn("AI chat stream failed for conversation {}: {}", conversationId, e.getMessage());
                    return Flux.just(STREAM_ERROR_MESSAGE);
                });
    }

    // Forget everything the model remembers for this conversation ("New chat" button).
    public void clear(String conversationId) {
        chatMemory.clear(conversationId);
    }

    static String topicLabel(String topic) {
        return TOPICS.getOrDefault(topic == null ? "general" : topic, TOPICS.get("general"));
    }

    // Each user gets their own conversation per chat window, so users never see each other's history.
    static String conversationId(String username, String chatId) {
        return "interview-chat:" + username + ":" + chatId;
    }

    private ChatClient.ChatClientRequestSpec request(String conversationId, String topic, String message) {
        return chatClient.prompt()
                .system(s -> s.text(systemPrompt).param("topic", topicLabel(topic)))
                .user(message)
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId));
    }
}
