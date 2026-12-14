package com.big4.dsatracker.question;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.*;

// Loads every question bank from classpath:questions/*.json once at startup and keeps
// them in memory (they are read-only, a few hundred KB in total).
//
// This is the single source of truth for questions: the tracker pages render from it
// (GET /api/questions/{tracker}) and the AI features (interview practice, RAG) read it here.
// See docs/ai/08-question-bank-api.md.
@Service
public class QuestionBankService {

    private static final Logger log = LoggerFactory.getLogger(QuestionBankService.class);
    static final String LOCATION = "classpath:questions/*.json";

    private final Map<String, QuestionBank> banks;

    @Autowired
    public QuestionBankService(ObjectMapper objectMapper) {
        this(objectMapper, LOCATION);
    }

    // For tests: load banks from another location
    QuestionBankService(ObjectMapper objectMapper, String location) {
        this.banks = load(objectMapper, location);
    }

    private static Map<String, QuestionBank> load(ObjectMapper objectMapper, String location) {
        Resource[] resources;
        try {
            resources = new PathMatchingResourcePatternResolver().getResources(location);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot list question banks at " + location, e);
        }
        Map<String, QuestionBank> loaded = new TreeMap<>();
        for (Resource resource : resources) {
            QuestionBank bank = read(objectMapper, resource);
            validate(bank, resource);
            loaded.put(bank.tracker(), bank);
            log.info("Loaded question bank '{}' with {} questions", bank.tracker(), bank.questions().size());
        }
        return Collections.unmodifiableMap(loaded);
    }

    private static QuestionBank read(ObjectMapper objectMapper, Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            return objectMapper.readValue(in, QuestionBank.class);
        } catch (IOException e) {
            throw new IllegalStateException("Invalid question bank file " + resource.getFilename(), e);
        }
    }

    // Fail fast at startup: a broken bank would silently corrupt saved progress.
    private static void validate(QuestionBank bank, Resource resource) {
        String file = resource.getFilename();
        if (bank.tracker() == null || !(bank.tracker() + ".json").equals(file)) {
            throw new IllegalStateException("Question bank " + file + " must declare \"tracker\" matching its file name");
        }
        Set<Integer> ids = new HashSet<>();
        for (Question q : bank.questions()) {
            if (!ids.add(q.id())) {
                throw new IllegalStateException("Duplicate question id " + q.id() + " in " + file);
            }
            if (q.title() == null || q.title().isBlank()) {
                throw new IllegalStateException("Question " + q.id() + " in " + file + " has no title");
            }
        }
    }

    public Collection<QuestionBank> banks() {
        return banks.values();
    }

    public Optional<QuestionBank> bank(String tracker) {
        return Optional.ofNullable(banks.get(tracker));
    }

    public Optional<Question> question(String tracker, int id) {
        return bank(tracker).flatMap(b -> b.questions().stream().filter(q -> q.id() == id).findFirst());
    }

    // Reference answer as plain text, for prompts (AI grading / RAG). HTML answers are
    // stripped of tags and entities, so the model sees clean text.
    public static String answerAsPlainText(Question q) {
        if (!q.hasAnswer()) {
            return "";
        }
        if (!"html".equals(q.answerFormat())) {
            return q.answer().strip();
        }
        String text = q.answer()
                .replaceAll("(?i)<br\\s*/?>|</p>|</li>|</h\\d>|</pre>|</div>|</tr>", "\n")
                .replaceAll("(?i)<li[^>]*>", "- ")
                .replaceAll("<[^>]+>", "");
        return HtmlUtils.htmlUnescape(text)
                .replaceAll("[ \\t]+", " ")
                .replaceAll("\\s*\\n\\s*", "\n")
                .strip();
    }
}
