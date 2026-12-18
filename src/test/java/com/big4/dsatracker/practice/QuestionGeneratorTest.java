package com.big4.dsatracker.practice;

import com.big4.dsatracker.ai.AiServiceException;
import com.big4.dsatracker.practice.AnswerGraderTest.StubChatModel;
import com.big4.dsatracker.question.Question;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.core.io.ClassPathResource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Real ChatClient + prompt template + structured output against a stub ChatModel (no Gemini call).
class QuestionGeneratorTest {

    private final StubChatModel model = new StubChatModel();
    private final QuestionGenerator generator = new QuestionGenerator(ChatClient.builder(model),
            new ClassPathResource("prompts/question-generator.st"));

    private static final List<Question> NOTES = List.of(
            new Question(11, null, "Collections", null, "How does HashMap work?",
                    "Buckets, hashCode() and equals(); Map<String, Integer> m = new HashMap<>();", "text", null),
            new Question(12, null, "Concurrency", null, "What is volatile?", "Visibility, not atomicity", "text", null));

    private static QuestionGenerator.GenerationRequest request(int count, List<String> asked) {
        return new QuestionGenerator.GenerationRequest("Java", Difficulty.MEDIUM, count, NOTES, asked);
    }

    @Test
    void parsesGeneratedQuestions() {
        model.reply = """
                {"questions": [
                  {"sourceId": 11, "question": "What happens when two keys have the same hashCode in a HashMap?",
                   "category": "Collections", "referenceAnswer": "- Same bucket\\n- equals() decides\\n- Tree after 8"},
                  {"sourceId": 12, "question": "Why is count++ on a volatile int not thread-safe?",
                   "category": "Concurrency", "referenceAnswer": "- Read-modify-write\\n- Use AtomicInteger"}
                ]}
                """;

        List<QuestionGenerator.GeneratedQuestion> qs = generator.generate(request(2, List.of()));

        assertThat(qs).hasSize(2);
        assertThat(qs.get(0).sourceId()).isEqualTo(11);
        assertThat(qs.get(1).question()).contains("volatile");
        assertThat(qs.get(1).referenceAnswer()).contains("AtomicInteger");
    }

    @Test
    void promptCarriesTopicCountNotesAndAlreadyAskedQuestions() {
        model.reply = "{\"questions\": [{\"sourceId\": 11, \"question\": \"New q?\", \"category\": \"c\", \"referenceAnswer\": \"r\"}]}";

        generator.generate(request(1, List.of("Explain ConcurrentHashMap")));

        String system = model.text(MessageType.SYSTEM);
        assertThat(system).contains("Topic: Java", "Difficulty: MEDIUM", "Write exactly 1 questions")
                .doesNotContain("{count}", "{topic}");
        String user = model.text(MessageType.USER);
        assertThat(user).contains("[id 11] (Collections) How does HashMap work?",
                "Map<String, Integer> m = new HashMap<>();",            // braces in notes are safe
                "ALREADY ASKED", "- Explain ConcurrentHashMap");
    }

    @Test
    void dropsCopiesDuplicatesAndAlreadyAsked_fixesUnknownSource_andCapsCount() {
        model.reply = """
                {"questions": [
                  {"sourceId": 11, "question": "How does HashMap work?", "category": "c", "referenceAnswer": "copy of note"},
                  {"sourceId": 12, "question": "Explain ConcurrentHashMap!", "category": "c", "referenceAnswer": "asked before"},
                  {"sourceId": 99, "question": "When would you choose TreeMap over HashMap?", "category": "c", "referenceAnswer": "r"},
                  {"sourceId": 11, "question": "When would you choose TreeMap over HashMap", "category": "c", "referenceAnswer": "dup"},
                  {"sourceId": 12, "question": "  ", "category": "c", "referenceAnswer": "blank"},
                  {"sourceId": 12, "question": "What does happens-before mean?", "category": "c", "referenceAnswer": "r"},
                  {"sourceId": 12, "question": "One too many?", "category": "c", "referenceAnswer": "r"}
                ]}
                """;

        List<QuestionGenerator.GeneratedQuestion> qs = generator.generate(request(2, List.of("Explain ConcurrentHashMap")));

        assertThat(qs).extracting(QuestionGenerator.GeneratedQuestion::question)
                .containsExactly("When would you choose TreeMap over HashMap?", "What does happens-before mean?");
        assertThat(qs.get(0).sourceId()).isIn(11, 12);           // 99 is not a reference note
    }

    @Test
    void noUsableQuestions_orProviderFailure_becomesAiServiceException() {
        model.reply = "{\"questions\": []}";
        assertThatThrownBy(() -> generator.generate(request(3, List.of()))).isInstanceOf(AiServiceException.class);

        model.reply = "not json";
        assertThatThrownBy(() -> generator.generate(request(3, List.of()))).isInstanceOf(AiServiceException.class);

        model.failure = new RuntimeException("quota");
        assertThatThrownBy(() -> generator.generate(request(3, List.of()))).isInstanceOf(AiServiceException.class);
    }
}
