package com.big4.dsatracker.practice;

import com.big4.dsatracker.entity.MiscQuestion;
import com.big4.dsatracker.practice.PracticeDtos.*;
import com.big4.dsatracker.question.Question;
import com.big4.dsatracker.question.QuestionBankService;
import com.big4.dsatracker.repository.MiscQuestionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// Business rules of Interview Practice. Repositories and the AI grader are mocked;
// the question banks are the real JSON files.
class PracticeServiceTest {

    private static final QuestionBankService BANKS = new QuestionBankService(new ObjectMapper());

    private PracticeSessionRepository sessions;
    private PracticeAnswerRepository answers;
    private MiscQuestionRepository misc;
    private AnswerGrader grader;
    private QuestionGenerator generator;
    private QuestionGenerator.GenerationRequest lastGeneration;
    private PracticeService service;
    private PracticeSession stored;

    @BeforeEach
    void setUp() {
        sessions = mock(PracticeSessionRepository.class);
        answers = mock(PracticeAnswerRepository.class);
        misc = mock(MiscQuestionRepository.class);
        grader = mock(AnswerGrader.class);
        generator = mock(QuestionGenerator.class);
        service = new PracticeService(BANKS, sessions, answers, misc, grader, generator, 80, new Random(42));

        // Fake AI: one new question per reference note, in order, with its own answer key.
        when(generator.generate(any())).thenAnswer(inv -> {
            lastGeneration = inv.getArgument(0);
            return lastGeneration.referenceNotes().stream().limit(lastGeneration.count())
                    .map(q -> new QuestionGenerator.GeneratedQuestion(q.id(), "AI question about " + q.title(),
                            q.category(), "key points for " + q.id()))
                    .toList();
        });
        when(answers.findRecentTitles(any(), any(), any())).thenReturn(List.of("Old question 1", "Old question 2"));

        when(answers.findAskedQuestionIds(any(), any())).thenReturn(Set.of());
        when(sessions.save(any())).thenAnswer(inv -> {
            stored = inv.getArgument(0);
            ReflectionTestUtils.setField(stored, "id", 7L);
            return stored;
        });
        when(sessions.findByIdAndUsername(7L, "alice")).thenAnswer(inv -> Optional.ofNullable(stored));
    }

    private SessionView start(String tracker, Difficulty d, int count) {
        return service.start("alice", new StartRequest(tracker, d, "Alice", LocalDate.of(2026, 12, 14), count));
    }

    private static AnswerEvaluation eval(int score) {
        return new AnswerEvaluation(score, "verdict", List.of("good point"), List.of("missed point"),
                "feedback", "ideal answer");
    }

    // ---------------------------------------------------------------- question selection

    @Test
    void start_picksRequestedNumberOfDistinctQuestionsFromTheTopic() {
        SessionView v = start("java", Difficulty.MEDIUM, 10);

        assertThat(v.items()).hasSize(10);
        assertThat(v.items().stream().map(ItemView::questionId).distinct()).hasSize(10);
        assertThat(v.topicLabel()).isEqualTo("Java");
        assertThat(v.items()).allMatch(i -> !i.answered());
        assertThat(v.items().stream().map(ItemView::position)).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
    }

    @Test
    void dsa_followsTheChosenDifficultyLevel() {
        assertThat(levelsOf(start("dsa", Difficulty.LOW, 5))).containsOnly("Easy");
        assertThat(levelsOf(start("dsa", Difficulty.MEDIUM, 5))).containsOnly("Medium");
    }

    @Test
    void dsa_missingLevel_usesTheClosestLevel_notTheWholeBank() {
        boolean hasHard = BANKS.bank("dsa").orElseThrow().questions().stream().anyMatch(q -> "Hard".equals(q.level()));
        // Today the bank has no Hard problems, so HIGH must give Medium ones (never Easy).
        assertThat(levelsOf(start("dsa", Difficulty.HIGH, 5))).containsOnly(hasHard ? "Hard" : "Medium");
    }

    @Test
    void banksWithoutLevels_useEveryQuestion() {
        var bank = new com.big4.dsatracker.question.QuestionBank("x", "X", questions(5));
        assertThat(PracticeService.candidatesFor(bank, Difficulty.HIGH)).hasSize(5);
    }

    private static Set<String> levelsOf(SessionView v) {
        Set<String> levels = new HashSet<>();
        v.items().forEach(i -> levels.add(BANKS.question("dsa", i.questionId()).orElseThrow().level()));
        return levels;
    }

    @Test
    void pickQuestions_prefersQuestionsNeverAskedBefore() {
        List<Question> all = questions(20);
        Set<Integer> asked = new HashSet<>(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10));

        List<Question> picked = PracticeService.pickQuestions(all, asked, 10, new Random(1));

        assertThat(picked).hasSize(10).allMatch(q -> !asked.contains(q.id()));
    }

    @Test
    void pickQuestions_whenFreshOnesRunOut_topsUpWithAlreadyAskedOnes() {
        List<Question> all = questions(12);
        Set<Integer> asked = new HashSet<>(IntStream.rangeClosed(1, 9).boxed().toList());   // only 10,11,12 fresh

        List<Question> picked = PracticeService.pickQuestions(all, asked, 10, new Random(1));

        assertThat(picked).hasSize(10);
        assertThat(picked.subList(0, 3)).extracting(Question::id).containsExactlyInAnyOrder(10, 11, 12);
        assertThat(picked.stream().map(Question::id).distinct()).hasSize(10);
    }

    @Test
    void pickQuestions_neverReturnsMoreThanTheBankHas() {
        assertThat(PracticeService.pickQuestions(questions(4), Set.of(), 10, new Random(1))).hasSize(4);
    }

    // ---------------------------------------------------------------- answering

    @Test
    void answer_atOrAbovePassScore_isCorrect_belowIsIncorrect() {
        start("java", Difficulty.MEDIUM, 3);
        when(grader.grade(any())).thenReturn(eval(80), eval(79));

        assertThat(service.answer("alice", 7L, 1, "my answer").correct()).isTrue();
        assertThat(service.answer("alice", 7L, 2, "my answer").correct()).isFalse();
    }

    @Test
    void start_questionsAreWrittenByTheAi_fromReferenceNotes_avoidingRecentOnes() {
        SessionView v = start("java", Difficulty.HIGH, 4);

        assertThat(lastGeneration.count()).isEqualTo(4);
        assertThat(lastGeneration.difficulty()).isEqualTo(Difficulty.HIGH);
        assertThat(lastGeneration.referenceNotes()).hasSize(4 + PracticeService.REFERENCE_EXTRA);
        assertThat(lastGeneration.alreadyAsked()).containsExactly("Old question 1", "Old question 2");
        assertThat(v.items()).allMatch(ItemView::aiGenerated)
                .allMatch(i -> i.title().startsWith("AI question about "))
                .allMatch(i -> i.inspiredBy() != null && i.title().endsWith(i.inspiredBy()));
    }

    @Test
    void start_whenAiIsDown_noSessionIsCreated() {
        doThrow(new com.big4.dsatracker.ai.AiServiceException("down", null)).when(generator).generate(any());
        assertThatThrownBy(() -> start("java", Difficulty.MEDIUM, 5))
                .isInstanceOf(com.big4.dsatracker.ai.AiServiceException.class);
        verify(sessions, never()).save(any());
    }

    @Test
    void answer_gradesAgainstTheAiAnswerKeyAndTheStudyNote() {
        start("java", Difficulty.LOW, 3);
        when(grader.grade(any())).thenReturn(eval(90));
        PracticeAnswer first = stored.answerAt(1).orElseThrow();
        var note = BANKS.question("java", first.getQuestionId()).orElseThrow();
        String expectedReference = "Answer key:\nkey points for " + note.id() + "\n\nRelated study note (" + note.title()
                + "):\n" + QuestionBankService.answerAsPlainText(note);

        service.answer("alice", 7L, 1, "  spoken answer  ");

        ArgumentCaptor<AnswerGrader.GradingRequest> captor = ArgumentCaptor.forClass(AnswerGrader.GradingRequest.class);
        verify(grader).grade(captor.capture());
        assertThat(captor.getValue().referenceAnswer()).isEqualTo(expectedReference).isNotBlank();
        assertThat(captor.getValue().candidateAnswer()).isEqualTo("spoken answer");
        assertThat(captor.getValue().difficulty()).isEqualTo(Difficulty.LOW);
        assertThat(captor.getValue().codingProblem()).isFalse();
    }

    @Test
    void answer_blank_isSkippedWithoutCallingTheAi() {
        start("java", Difficulty.MEDIUM, 3);

        ItemView v = service.answer("alice", 7L, 1, "   ");

        assertThat(v.skipped()).isTrue();
        assertThat(v.correct()).isFalse();
        verifyNoInteractions(grader);
    }

    @Test
    void sessionsOfOtherUsersAreNotFound() {
        start("java", Difficulty.MEDIUM, 3);
        assertThatThrownBy(() -> service.answer("mallory", 7L, 1, "x"))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("404");
    }

    @Test
    void finishedTestsCannotBeAnsweredAgain() {
        start("java", Difficulty.MEDIUM, 3);
        service.complete("alice", 7L);
        assertThatThrownBy(() -> service.answer("alice", 7L, 1, "x"))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
    }

    // ---------------------------------------------------------------- report

    @Test
    void complete_marksUnansweredAsSkipped_andComputesPercentAndGrade() {
        start("java", Difficulty.MEDIUM, 4);
        when(grader.grade(any())).thenReturn(eval(95), eval(85), eval(40));
        service.answer("alice", 7L, 1, "a");
        service.answer("alice", 7L, 2, "b");
        service.answer("alice", 7L, 3, "c");    // question 4 left unanswered

        SessionView report = service.complete("alice", 7L);

        Summary s = report.summary();
        assertThat(report.completed()).isTrue();
        assertThat(s.total()).isEqualTo(4);
        assertThat(s.correct()).isEqualTo(2);
        assertThat(s.incorrect()).isEqualTo(1);
        assertThat(s.skipped()).isEqualTo(1);
        assertThat(s.percent()).isEqualTo(50);
        assertThat(s.grade()).isEqualTo("D");
        assertThat(s.averageScore()).isEqualTo(55);    // (95 + 85 + 40 + 0) / 4
        assertThat(s.weakAreas()).isNotEmpty();
    }

    @Test
    void override_updatesTheFinishedReport() {
        start("java", Difficulty.MEDIUM, 2);
        when(grader.grade(any())).thenReturn(eval(60), eval(90));
        service.answer("alice", 7L, 1, "a");
        service.answer("alice", 7L, 2, "b");
        assertThat(service.complete("alice", 7L).summary().percent()).isEqualTo(50);

        ItemView overridden = service.override("alice", 7L, 1, true);

        assertThat(overridden.correct()).isTrue();
        assertThat(overridden.overridden()).isTrue();
        assertThat(service.get("alice", 7L).summary().percent()).isEqualTo(100);
        assertThat(stored.getGrade()).isEqualTo("A");
    }

    @Test
    void gradeBoundaries() {
        assertThat(PracticeService.grade(90)).isEqualTo("A");
        assertThat(PracticeService.grade(89)).isEqualTo("B");
        assertThat(PracticeService.grade(75)).isEqualTo("B");
        assertThat(PracticeService.grade(60)).isEqualTo("C");
        assertThat(PracticeService.grade(40)).isEqualTo("D");
        assertThat(PracticeService.grade(39)).isEqualTo("F");
    }

    // ---------------------------------------------------------------- save to Misc

    @Test
    void saveToMisc_createsFlaggedRevisionQuestions_andSkipsDuplicates() {
        start("java", Difficulty.MEDIUM, 3);
        when(grader.grade(any())).thenReturn(eval(30), eval(20));
        service.answer("alice", 7L, 1, "wrong answer");
        service.answer("alice", 7L, 2, "another wrong one");
        String secondTitle = stored.answerAt(2).orElseThrow().getTitle();
        when(misc.existsByTitleIgnoreCase(any())).thenAnswer(inv -> secondTitle.equals(inv.getArgument(0)));

        SaveToMiscResult r = service.saveToMisc("alice", 7L, List.of(1, 2));

        assertThat(r.saved()).isEqualTo(1);
        assertThat(r.alreadyInMisc()).isEqualTo(1);
        ArgumentCaptor<MiscQuestion> captor = ArgumentCaptor.forClass(MiscQuestion.class);
        verify(misc).save(captor.capture());
        MiscQuestion saved = captor.getValue();
        assertThat(saved.getTitle()).isEqualTo(stored.answerAt(1).orElseThrow().getTitle());
        assertThat(saved.getFlagged()).isEqualTo(1);
        assertThat(saved.getAnswer()).contains("Ideal answer:", "ideal answer", "What I missed:", "- missed point",
                "My answer:", "wrong answer", "From Interview Practice: Java, medium, 2026-12-14, score 30%");

        // saving again does nothing new
        SaveToMiscResult again = service.saveToMisc("alice", 7L, List.of(1, 2));
        assertThat(again.saved()).isZero();
        assertThat(again.alreadyInMisc()).isEqualTo(2);
        verify(misc, times(1)).save(any());
    }

    private static List<Question> questions(int n) {
        return IntStream.rangeClosed(1, n)
                .mapToObj(i -> new Question(i, null, null, null, "Q" + i, "A" + i, "text", null))
                .toList();
    }
}
