package com.big4.dsatracker.practice;

import com.big4.dsatracker.ai.AiServiceException;
import com.big4.dsatracker.question.Question;
import com.big4.dsatracker.question.QuestionBankService;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.util.*;

// Writes NEW interview questions with Gemini for an Interview Practice test.
//
// RAG for generation: a set of the user's own study notes (questions + answers from the
// question bank) is RETRIEVED and put in the prompt, so the AI writes questions on what the
// user is actually preparing, plus an answer key that agrees with those notes. The questions
// asked recently are also sent so the AI does not repeat them. See docs/ai/12-ai-generated-questions.md.
@Service
public class QuestionGenerator {

    private static final Logger log = LoggerFactory.getLogger(QuestionGenerator.class);

    static final int MAX_NOTE_CHARS = 450;       // per reference note, keeps the prompt bounded
    static final int MAX_AVOID = 60;             // recent questions sent as "already asked"

    public record GenerationRequest(String topicLabel, Difficulty difficulty, int count,
                                    List<Question> referenceNotes, List<String> alreadyAsked) {}

    public record GeneratedQuestion(
            @JsonPropertyDescription("Id of the reference note this question was inspired by")
            int sourceId,
            @JsonPropertyDescription("The new interview question, one or two sentences")
            String question,
            @JsonPropertyDescription("Short category name, for example Collections or Spring Boot")
            String category,
            @JsonPropertyDescription("Answer key: 4 to 10 short bullet points with the key facts")
            String referenceAnswer) {}

    public record GeneratedQuestions(List<GeneratedQuestion> questions) {}

    private final ChatClient chatClient;
    private final Resource systemPrompt;

    public QuestionGenerator(ChatClient.Builder builder,
                             @Value("classpath:/prompts/question-generator.st") Resource systemPrompt) {
        this.chatClient = builder.build();      // no memory: every test is generated independently
        this.systemPrompt = systemPrompt;
    }

    public List<GeneratedQuestion> generate(GenerationRequest request) {
        GeneratedQuestions result;
        try {
            result = chatClient.prompt()
                    .system(s -> s.text(systemPrompt).params(Map.of(
                            "topic", request.topicLabel(),
                            "difficulty", request.difficulty().name(),
                            "expectation", request.difficulty().expectation(),
                            "count", request.count())))
                    .user(userMessage(request))
                    // higher temperature than grading: we WANT variety between tests
                    .options(ChatOptions.builder().temperature(0.9).build())
                    .call()
                    .entity(GeneratedQuestions.class);
        } catch (RuntimeException e) {
            log.warn("Question generation failed for {}: {}", request.topicLabel(), e.getMessage());
            throw new AiServiceException("AI question generation unavailable", e);
        }
        List<GeneratedQuestion> clean = clean(result, request);
        if (clean.isEmpty()) {
            throw new AiServiceException("The AI returned no usable questions", null);
        }
        return clean;
    }

    // Built as a plain string (not a template): notes contain code with { } braces.
    static String userMessage(GenerationRequest r) {
        StringBuilder sb = new StringBuilder("REFERENCE NOTES (the candidate's study notes):\n\n");
        for (Question q : r.referenceNotes()) {
            sb.append("[id ").append(q.id()).append(']');
            if (q.category() != null && !q.category().isBlank()) {
                sb.append(" (").append(q.category()).append(')');
            }
            sb.append(' ').append(q.title()).append('\n');
            String note = QuestionBankService.answerAsPlainText(q);
            if (!note.isBlank()) {
                sb.append("Notes: ").append(note.length() > MAX_NOTE_CHARS
                        ? note.substring(0, MAX_NOTE_CHARS) + " [...]" : note).append('\n');
            }
            sb.append('\n');
        }
        List<String> avoid = r.alreadyAsked().stream().limit(MAX_AVOID).toList();
        if (!avoid.isEmpty()) {
            sb.append("ALREADY ASKED (do not repeat or rephrase):\n");
            avoid.forEach(t -> sb.append("- ").append(t).append('\n'));
            sb.append('\n');
        }
        sb.append("Write ").append(r.count()).append(" new questions now.");
        return sb.toString();
    }

    // Never trust the model's output blindly: drop blanks, duplicates, copies of a reference
    // question or of an already-asked one, fix an unknown sourceId, and cap the count.
    static List<GeneratedQuestion> clean(GeneratedQuestions result, GenerationRequest r) {
        if (result == null || result.questions() == null) {
            return List.of();
        }
        Set<String> seen = new HashSet<>();
        r.referenceNotes().forEach(q -> seen.add(normalize(q.title())));
        r.alreadyAsked().forEach(t -> seen.add(normalize(t)));
        Set<Integer> sourceIds = new HashSet<>();
        r.referenceNotes().forEach(q -> sourceIds.add(q.id()));

        List<GeneratedQuestion> out = new ArrayList<>();
        for (GeneratedQuestion g : result.questions()) {
            if (g == null || g.question() == null || g.question().isBlank() || !seen.add(normalize(g.question()))) {
                continue;
            }
            int source = sourceIds.contains(g.sourceId()) ? g.sourceId()
                    : r.referenceNotes().get(out.size() % r.referenceNotes().size()).id();
            out.add(new GeneratedQuestion(source, g.question().strip(),
                    g.category() == null ? null : g.category().strip(),
                    g.referenceAnswer() == null ? "" : g.referenceAnswer().strip()));
            if (out.size() == r.count()) {
                break;
            }
        }
        return out;
    }

    static String normalize(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").strip();
    }
}
