package com.big4.dsatracker.practice;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.List;

// One question inside a practice session, plus the candidate's answer and the AI's evaluation.
// The question title/category are copied here so old reports still read correctly even if
// the question bank changes later.
@Entity
@Table(name = "practice_answer")
public class PracticeAnswer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id")
    private PracticeSession session;

    @Column(nullable = false)
    private int position;             // 1..N within the session

    @Column(nullable = false, length = 40)
    private String tracker;

    @Column(nullable = false)
    private int questionId;           // id in questions/{tracker}.json (for AI questions: the note it was inspired by)

    private boolean aiGenerated;      // true when Gemini wrote the question (Interview Practice default)

    @Column(columnDefinition = "TEXT")
    private String referenceAnswer;   // AI-written answer key, used when grading AI questions

    @Column(length = 1000)
    private String inspiredBy;        // title of the study note the AI question was based on

    @Column(nullable = false, length = 1000)
    private String title;

    @Column(length = 120)
    private String category;

    @Column(columnDefinition = "TEXT")
    private String userAnswer;

    private boolean answered;
    private boolean skipped;
    private Integer score;            // 0..100 from the AI grader
    private boolean correct;          // score >= pass score, or overridden by the user
    private boolean overridden;       // user clicked "I was right" / "Mark incorrect"
    private boolean savedToMisc;

    @Column(length = 200)
    private String verdict;

    @Column(columnDefinition = "TEXT")
    private String feedback;

    @Column(columnDefinition = "TEXT")
    private String strengths;         // newline-separated

    @Column(columnDefinition = "TEXT")
    private String missingPoints;     // newline-separated

    @Column(columnDefinition = "TEXT")
    private String idealAnswer;

    private Instant answeredAt;

    protected PracticeAnswer() {
    }

    public PracticeAnswer(int position, String tracker, int questionId, String title, String category) {
        this.position = position;
        this.tracker = tracker;
        this.questionId = questionId;
        this.title = title.length() > 1000 ? title.substring(0, 1000) : title;
        this.category = category == null || category.length() <= 120 ? category : category.substring(0, 120);
    }

    // A question written by the AI, inspired by one of the user's notes.
    static PracticeAnswer aiQuestion(int position, String tracker, int sourceId, String inspiredBy,
                                     String question, String category, String referenceAnswer) {
        PracticeAnswer a = new PracticeAnswer(position, tracker, sourceId, question, category);
        a.aiGenerated = true;
        a.referenceAnswer = referenceAnswer;
        a.inspiredBy = inspiredBy == null || inspiredBy.length() <= 1000 ? inspiredBy : inspiredBy.substring(0, 1000);
        return a;
    }

    void setSession(PracticeSession session) {
        this.session = session;
    }

    public void applyEvaluation(String answerText, AnswerEvaluation evaluation, int passScore) {
        this.userAnswer = answerText;
        this.answered = true;
        this.skipped = false;
        this.score = Math.max(0, Math.min(100, evaluation.score()));
        this.correct = this.score >= passScore;   // the pass rule lives in code, not in the prompt
        this.overridden = false;
        this.verdict = truncate(evaluation.verdict(), 200);
        this.feedback = evaluation.feedback();
        this.strengths = join(evaluation.strengths());
        this.missingPoints = join(evaluation.missingPoints());
        this.idealAnswer = evaluation.idealAnswer();
        this.answeredAt = Instant.now();
    }

    public void markSkipped() {
        this.userAnswer = null;
        this.answered = true;
        this.skipped = true;
        this.score = 0;
        this.correct = false;
        this.overridden = false;
        this.verdict = "Skipped";
        this.feedback = null;
        this.strengths = null;
        this.missingPoints = null;
        this.idealAnswer = null;
        this.answeredAt = Instant.now();
    }

    public void override(boolean correct) {
        this.correct = correct;
        this.overridden = true;
    }

    public void markSavedToMisc() {
        this.savedToMisc = true;
    }

    static List<String> split(String joined) {
        return joined == null || joined.isBlank() ? List.of() : List.of(joined.split("\n"));
    }

    private static String join(List<String> items) {
        if (items == null) return null;
        return String.join("\n", items.stream()
                .filter(s -> s != null && !s.isBlank())
                .map(s -> s.replace('\n', ' ').strip())
                .toList());
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    public Long getId() { return id; }
    public PracticeSession getSession() { return session; }
    public int getPosition() { return position; }
    public String getTracker() { return tracker; }
    public int getQuestionId() { return questionId; }
    public String getTitle() { return title; }
    public String getCategory() { return category; }
    public boolean isAiGenerated() { return aiGenerated; }
    public String getReferenceAnswer() { return referenceAnswer; }
    public String getInspiredBy() { return inspiredBy; }
    public String getUserAnswer() { return userAnswer; }
    public boolean isAnswered() { return answered; }
    public boolean isSkipped() { return skipped; }
    public Integer getScore() { return score; }
    public boolean isCorrect() { return correct; }
    public boolean isOverridden() { return overridden; }
    public boolean isSavedToMisc() { return savedToMisc; }
    public String getVerdict() { return verdict; }
    public String getFeedback() { return feedback; }
    public String getStrengths() { return strengths; }
    public String getMissingPoints() { return missingPoints; }
    public String getIdealAnswer() { return idealAnswer; }
    public Instant getAnsweredAt() { return answeredAt; }
}
