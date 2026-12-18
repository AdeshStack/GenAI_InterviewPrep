package com.big4.dsatracker.ai;

import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AiConfig {

    // Sliding-window memory: only the last N messages of each conversation are re-sent
    // to the model, which keeps token cost and latency bounded.
    // ChatMemoryRepository is auto-configured by Spring AI (in-memory by default).
    @Bean
    public ChatMemory chatMemory(ChatMemoryRepository repository,//ChatMemory lets the AI remember earlier messages in a conversation. It's what makes follow-up questions work in your chat window.
                                 @Value("${app.ai.chat.memory-size:20}") int memorySize) {
        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(repository)
                .maxMessages(memorySize)
                .build();
    }
}
