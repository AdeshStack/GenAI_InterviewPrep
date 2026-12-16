package com.big4.dsatracker.practice;

import com.big4.dsatracker.entity.MiscQuestion;
import com.big4.dsatracker.practice.PracticeDtos.*;
import com.big4.dsatracker.question.Question;
import com.big4.dsatracker.question.QuestionBank;
import com.big4.dsatracker.question.QuestionBankService;
import com.big4.dsatracker.repository.MiscQuestionRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

// Interview Practice: start a test, grade answers with AI, finish with a report,
// and save incorrect questions to Misc. See docs/ai/09-interview-practice.md.
@Service
@Transactional
public class PracticeService {

    static final int DEFAULT_COUNT = 10;

    private final QuestionBankService questionBankService;
    private final PracticeSessionRepository sessionRepository;
    private final PracticeAnswerRepository answerRepository;
    private final MiscQuestionRepository miscRepository;
    private final AnswerGrader grader;
    private final QuestionGenerator generator;
    private final int passScore;
    private final Random random;

    @Autowired   // two constructors: tell Spring which one to use
    public PracticeService(QuestionBankService questionBankService, PracticeSessionRepository sessionRepository,
                           PracticeAnswerRepository answerRepository, MiscQuestionRepository miscRepository,
                           AnswerGrader grader, QuestionGenerator generator,
                           @Value("${app.practice.pass-score:80}") int passScore) {
        this(questionBankService, sessionRepository, answerRepository, miscRepository, grader, generator, passScore,
                new SecureRandom());
    }

    // For tests: inject a seeded Random so question picking is repeatable
    PracticeService(QuestionBankService questionBankService, PracticeSessionRepository sessionRepository,
                    PracticeAnswerRepository answerRepository, MiscQuestionRepository miscRepository,
                    AnswerGrader grader, QuestionGenerator generator, int passScore, Random random) {
        this.questionBankService = questionBankService;
        this.sessionRepository = sessionRepository;
        this.answerRepository = answerRepository;
        this.miscRepository = miscRepository;
        this.grader = grader;
        this.generator = generator;
        this.passScore = passScore;
        this.random = random;
    }

    // ---------------------------------------------------------------- start

    public SessionView start(String username, StartRequest request) {
        QuestionBank bank = questionBankService.bank(request.tracker())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown topic: " + request.tracker()));
        int count = request.count() == null ? DEFAULT_COUNT : request.count();

        // Every question is written by the AI. Retrieval step: pick reference notes from the bank
        // (matching the difficulty, preferring notes not used for this user before) and send them,
        // plus the recently asked questions, to the generator.
        List<Question> candidates = candidatesFor(bank, request.difficulty());
        Set<Integer> alreadyUsed = answerRepository.findAskedQuestionIds(username, bank.tracker());
        List<Question> notes = pickQuestions(candidates, alreadyUsed, Math.min(count + REFERENCE_EXTRA, MAX_REFERENCES), random);
        List<String> recent = answerRepository.findRecentTitles(username, bank.tracker(),
                PageRequest.of(0, QuestionGenerator.MAX_AVOID));

        List<QuestionGenerator.GeneratedQuestion> generated = generator.generate(new QuestionGenerator.GenerationRequest(
                bank.label(), request.difficulty(), count, notes, recent));

        Map<Integer, Question> byId = notes.stream().collect(Collectors.toMap(Question::id, q -> q));
        PracticeSession session = new PracticeSession(username, request.candidateName().strip(), bank.tracker(),
                bank.label(), request.difficulty(),
                request.practiceDate() == null ? LocalDate.now() : request.practiceDate());
        for (int i = 0; i < generated.size(); i++) {
            QuestionGenerator.GeneratedQuestion g = generated.get(i);
            Question source = byId.get(g.sourceId());
            String category = g.category() != null && !g.category().isBlank() ? g.category()
                    : source == null ? null : source.category();
            session.addAnswer(PracticeAnswer.aiQuestion(i + 1, bank.tracker(), g.sourceId(),
                    source == null ? null : source.title(), g.question(), category, g.referenceAnswer()));
        }
        return view(sessionRepository.save(session));
    }

    static final int REFERENCE_EXTRA = 5;        // a few more notes than questions, for variety
    static final int MAX_REFERENCES = 20;

    // DSA problems have a level, so they follow the chosen difficulty. If the bank has no problem
    // at that exact level (e.g. no "Hard" ones yet), the closest available level is used, so
    // "High" never falls back to easy problems. Banks without levels (AI labelling comes in
    // Phase 3) use every question; for them difficulty changes how strictly answers are graded.
    static List<Question> candidatesFor(QuestionBank bank, Difficulty difficulty) {
        Map<Difficulty, List<Question>> byLevel = new EnumMap<>(Difficulty.class);
        for (Question q : bank.questions()) {
            for (Difficulty d : Difficulty.values()) {
                if (d.dsaLevel().equalsIgnoreCase(q.level())) {
                    byLevel.computeIfAbsent(d, k -> new ArrayList<>()).add(q);
                }
            }
        }
        if (byLevel.isEmpty()) {
            return bank.questions();
        }
        return byLevel.keySet().stream()
                .min(Comparator.<Difficulty>comparingInt(d -> Math.abs(d.ordinal() - difficulty.ordinal()))
                        .thenComparingInt(Difficulty::ordinal))     // tie: prefer the easier level
                .map(byLevel::get)
                .orElse(bank.questions());
    }

    // "Each test should be different": prefer questions this user has never been asked on
    // this topic, in random order. When fewer fresh ones remain than needed, top up with
    // already-asked ones (the cycle starts again).
    static List<Question> pickQuestions(List<Question> candidates, Set<Integer> alreadyAsked, int count, Random random) {
        List<Question> fresh = new ArrayList<>();
        List<Question> seen = new ArrayList<>();
        for (Question q : candidates) {
            (alreadyAsked.contains(q.id()) ? seen : fresh).add(q);
        }
        Collections.shuffle(fresh, random);
        Collections.shuffle(seen, random);
        List<Question> picked = new ArrayList<>(fresh.subList(0, Math.min(count, fresh.size())));
        for (int i = 0; picked.size() < count && i < seen.size(); i++) {
            picked.add(seen.get(i));
        }
        return picked;
    }

    // ---------------------------------------------------------------- answer

    public ItemView answer(String username, long sessionId, int position, String answerText) {
        PracticeSession session = ownedSession(username, sessionId);
        requireInProgress(session);
        PracticeAnswer answer = answerAt(session, position);

        if (answerText == null || answerText.isBlank()) {
            answer.markSkipped();          // no AI call for skipped questions
            return ItemView.of(answer);
        }

        // Retrieval for grading: the question's own answer key (AI questions) plus the user's study note
        // it came from, so the grade is grounded in the user's material.
        Optional<Question> question = questionBankService.question(answer.getTracker(), answer.getQuestionId());
        String note = question.map(QuestionBankService::answerAsPlainText).orElse("");
        String reference = referenceFor(answer, question.map(Question::title).orElse(null), note);
        boolean coding = question.map(q -> q.link() != null && q.link().contains("leetcode")).orElse(false);

        AnswerEvaluation evaluation = grader.grade(new AnswerGrader.GradingRequest(
                session.getTopicLabel(), session.getDifficulty(), answer.getTitle(), answer.getCategory(),
                reference, coding, answerText.strip()));
        answer.applyEvaluation(answerText.strip(), evaluation, passScore);
        return ItemView.of(answer);
    }

    static String referenceFor(PracticeAnswer answer, String noteTitle, String note) {
        if (!answer.isAiGenerated()) {
            return note;                       // older tests: the question came straight from the bank
        }
        StringBuilder sb = new StringBuilder();
        if (answer.getReferenceAnswer() != null && !answer.getReferenceAnswer().isBlank()) {
            sb.append("Answer key:\n").append(answer.getReferenceAnswer().strip());
        }
        if (!note.isBlank()) {
            if (!sb.isEmpty()) sb.append("\n\n");
            sb.append("Related study note (").append(noteTitle).append("):\n").append(note);
        }
        return sb.toString();
    }

    // "I was right" / "Mark incorrect": the user has the final say over the AI's verdict.
    public ItemView override(String username, long sessionId, int position, boolean correct) {
        PracticeSession session = ownedSession(username, sessionId);
        PracticeAnswer answer = answerAt(session, position);
        if (!answer.isAnswered() || answer.isSkipped()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only graded answers can be overridden");
        }
        answer.override(correct);
        if (session.isCompleted()) {
            Summary s = summary(session);
            session.complete(s.percent(), s.grade());
        }
        return ItemView.of(answer);
    }

    // ---------------------------------------------------------------- finish & report

    public SessionView complete(String username, long sessionId) {
        PracticeSession session = ownedSession(username, sessionId);
        if (!session.isCompleted()) {
            session.getAnswers().stream().filter(a -> !a.isAnswered()).forEach(PracticeAnswer::markSkipped);
            Summary s = summary(session);
            session.complete(s.percent(), s.grade());
        }
        return view(session);
    }

    @Transactional(readOnly = true)
    public SessionView get(String username, long sessionId) {
        return view(ownedSession(username, sessionId));
    }

    @Transactional(readOnly = true)
    public List<HistoryItem> history(String username) {
        return sessionRepository.findTop50ByUsernameOrderByCreatedAtDesc(username).stream()
                .map(s -> new HistoryItem(s.getId(), s.getCandidateName(), s.getTopicLabel(), s.getDifficulty(),
                        s.getPracticeDate(), s.getCreatedAt(), s.isCompleted(), s.getPercent(), s.getGrade(),
                        s.getAnswers().size()))
                .toList();
    }

    // ---------------------------------------------------------------- save to Misc

    public SaveToMiscResult saveToMisc(String username, long sessionId, List<Integer> positions) {
        PracticeSession session = ownedSession(username, sessionId);
        int saved = 0, already = 0;
        for (Integer position : new LinkedHashSet<>(positions)) {
            PracticeAnswer a = answerAt(session, position);
            if (a.isSavedToMisc()) {
                already++;
                continue;
            }
            String title = a.getTitle().length() > 500 ? a.getTitle().substring(0, 500) : a.getTitle();
            if (miscRepository.existsByTitleIgnoreCase(title)) {
                already++;
            } else {
                MiscQuestion misc = new MiscQuestion();
                misc.setTitle(title);
                misc.setAnswer(miscAnswer(session, a));
                misc.setFlagged(1);        // flagged = "needs revision" in the Misc tab
                miscRepository.save(misc);
                saved++;
            }
            a.markSavedToMisc();
        }
        return new SaveToMiscResult(saved, already);
    }

    static String miscAnswer(PracticeSession s, PracticeAnswer a) {
        StringBuilder sb = new StringBuilder();
        if (a.getIdealAnswer() != null && !a.getIdealAnswer().isBlank()) {
            sb.append("Ideal answer:\n").append(a.getIdealAnswer().strip()).append("\n\n");
        }
        List<String> missing = PracticeAnswer.split(a.getMissingPoints());
        if (!missing.isEmpty()) {
            sb.append("What I missed:\n");
            missing.forEach(m -> sb.append("- ").append(m).append('\n'));
            sb.append('\n');
        }
        if (a.getUserAnswer() != null && !a.getUserAnswer().isBlank()) {
            sb.append("My answer:\n").append(a.getUserAnswer().strip()).append("\n\n");
        }
        sb.append("(From Interview Practice: ").append(s.getTopicLabel())
          .append(", ").append(s.getDifficulty().name().toLowerCase())
          .append(", ").append(s.getPracticeDate())
          .append(a.isSkipped() ? ", skipped" : ", score " + a.getScore() + "%")
          .append(')');
        return sb.toString();
    }

    // ---------------------------------------------------------------- helpers

    Summary summary(PracticeSession session) {
        List<PracticeAnswer> answers = session.getAnswers();
        int total = answers.size();
        int answered = (int) answers.stream().filter(PracticeAnswer::isAnswered).count();
        int correct = (int) answers.stream().filter(PracticeAnswer::isCorrect).count();
        int skipped = (int) answers.stream().filter(PracticeAnswer::isSkipped).count();
        int incorrect = answered - correct - skipped;
        int percent = total == 0 ? 0 : Math.round(correct * 100f / total);
        int average = (int) Math.round(answers.stream().filter(PracticeAnswer::isAnswered)
                .mapToInt(a -> a.getScore() == null ? 0 : a.getScore()).average().orElse(0));
        return new Summary(total, answered, correct, incorrect, skipped, percent, average, grade(percent),
                weakAreas(session));
    }

    static String grade(int percent) {
        if (percent >= 90) return "A";
        if (percent >= 75) return "B";
        if (percent >= 60) return "C";
        if (percent >= 40) return "D";
        return "F";
    }

    // Categories with the most incorrect or skipped answers, worst first.
    static List<String> weakAreas(PracticeSession session) {
        Map<String, Long> misses = session.getAnswers().stream()
                .filter(a -> a.isAnswered() && !a.isCorrect())
                .map(a -> a.getCategory() == null || a.getCategory().isBlank() ? session.getTopicLabel() : a.getCategory())
                .collect(Collectors.groupingBy(Function.identity(), LinkedHashMap::new, Collectors.counting()));
        return misses.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .limit(3)
                .map(Map.Entry::getKey)
                .toList();
    }

    private SessionView view(PracticeSession s) {
        return new SessionView(s.getId(), s.getCandidateName(), s.getTracker(), s.getTopicLabel(), s.getDifficulty(),
                s.getPracticeDate(), s.getCreatedAt(), s.isCompleted(), passScore, summary(s),
                s.getAnswers().stream().map(ItemView::of).toList());
    }

    private PracticeSession ownedSession(String username, long sessionId) {
        return sessionRepository.findByIdAndUsername(sessionId, username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Practice session not found"));
    }

    private static PracticeAnswer answerAt(PracticeSession session, int position) {
        return session.answerAt(position)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No question " + position));
    }

    private static void requireInProgress(PracticeSession session) {
        if (session.isCompleted()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This test is already finished");
        }
    }
}
