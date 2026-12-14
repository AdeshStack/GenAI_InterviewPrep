package com.big4.dsatracker.practice;

import com.big4.dsatracker.ai.AiServiceException;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.core.io.ClassPathResource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Runs the REAL ChatClient + structured output + prompt template against a stub ChatModel,
// so the whole Spring AI path is tested without calling Gemini (no key, no cost, deterministic).
class AnswerGraderTest {

    // A fake LLM: remembers the prompt it received and returns a canned reply.
    static class StubChatModel implements ChatModel {
        Prompt lastPrompt;
        String reply;
        RuntimeException failure;

        @Override
        public ChatResponse call(Prompt prompt) {
            lastPrompt = prompt;
            if (failure != null) throw failure;
            return new ChatResponse(List.of(new Generation(new AssistantMessage(reply))));
        }

        String text(MessageType type) {
            return lastPrompt.getInstructions().stream()
                    .filter(m -> m.getMessageType() == type)
                    .map(Message::getText)
                    .findFirst().orElseThrow();
        }
    }

    private final StubChatModel model = new StubChatModel();
    private final AnswerGrader grader = new AnswerGrader(ChatClient.builder(model),
            new ClassPathResource("prompts/answer-grader.st"), 80);

    private static AnswerGrader.GradingRequest request(String reference, boolean coding, String answer) {
        return new AnswerGrader.GradingRequest("Java", Difficulty.HIGH, "How does HashMap work?",
                "Collections", reference, coding, answer);
    }

    @Test
    void parsesTheModelsJsonIntoAnAnswerEvaluation() {
        model.reply = """
                {"score": 85, "verdict": "Correct and well explained",
                 "strengths": ["Explains hashing", "Mentions buckets"],
                 "missingPoints": ["Treeification after 8 entries"],
                 "feedback": "Good answer.", "idealAnswer": "HashMap uses an array of buckets..."}
                """;

        AnswerEvaluation e = grader.grade(request("Buckets + hashCode/equals", false, "It hashes keys into buckets"));

        assertThat(e.score()).isEqualTo(85);
        assertThat(e.strengths()).containsExactly("Explains hashing", "Mentions buckets");
        assertThat(e.missingPoints()).containsExactly("Treeification after 8 entries");
        assertThat(e.idealAnswer()).startsWith("HashMap uses");
    }

    @Test
    void systemPromptIsRenderedWithTopicDifficultyAndPassScore() {
        model.reply = "{\"score\": 50, \"verdict\": \"ok\", \"strengths\": [], \"missingPoints\": [], \"feedback\": \"f\", \"idealAnswer\": \"i\"}";

        grader.grade(request("ref", false, "answer"));

        String system = model.text(MessageType.SYSTEM);
        assertThat(system).contains("Topic: Java", "Difficulty: HIGH", Difficulty.HIGH.expectation(),
                "80 to 89", "A score of 80 or more");
        assertThat(system).doesNotContain("{topic}", "{passScore}");
    }

    @Test
    void userMessageCarriesReferenceAndAnswer_andCodeWithBracesIsNotTreatedAsATemplate() {
        model.reply = "{\"score\": 90, \"verdict\": \"ok\", \"strengths\": [], \"missingPoints\": [], \"feedback\": \"f\", \"idealAnswer\": \"i\"}";
        String code = "int sum(int[] a) { int s = 0; for (int x : a) { s += x; } return s; }";

        grader.grade(request("Reference {with braces}", false, code));

        String user = model.text(MessageType.USER);
        assertThat(user).contains("REFERENCE ANSWER", "Reference {with braces}", "<<<\n" + code + "\n>>>");
    }

    @Test
    void codingProblemsWithoutReferenceUseModelKnowledge() {
        String msg = AnswerGrader.userMessage(request(null, true, "two pointers"));
        assertThat(msg).contains("coding problem", "none available");
    }

    @Test
    void veryLongReferenceAnswersAreTruncated() {
        String msg = AnswerGrader.userMessage(request("x".repeat(AnswerGrader.MAX_REFERENCE_CHARS + 500), false, "a"));
        assertThat(msg).contains("[...]").hasSizeLessThan(AnswerGrader.MAX_REFERENCE_CHARS + 600);
    }

    @Test
    void providerFailureBecomesAiServiceException() {
        model.failure = new RuntimeException("quota exceeded");
        assertThatThrownBy(() -> grader.grade(request("ref", false, "answer")))
                .isInstanceOf(AiServiceException.class);
    }

    @Test
    void invalidJsonFromTheModelBecomesAiServiceException() {
        model.reply = "Sorry, I cannot grade this.";
        assertThatThrownBy(() -> grader.grade(request("ref", false, "answer")))
                .isInstanceOf(AiServiceException.class);
    }
}
