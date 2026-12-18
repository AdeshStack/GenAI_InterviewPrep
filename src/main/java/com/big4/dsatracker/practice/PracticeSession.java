package com.big4.dsatracker.practice;

import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

// One practice test: who took it, on what topic/difficulty, and its questions (answers).
@Entity
@Table(name = "practice_session", indexes = @Index(name = "idx_practice_session_user", columnList = "username"))
public class PracticeSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50)
    private String username;          // owner (from the JWT); only they can see this session

    @Column(nullable = false, length = 60)
    private String candidateName;     // name shown on the report

    @Column(nullable = false, length = 40)
    private String tracker;           // question bank, e.g. "java"

    @Column(nullable = false, length = 60)
    private String topicLabel;        // e.g. "Java"

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Difficulty difficulty;

    @Column(nullable = false)
    private LocalDate practiceDate;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    private Instant completedAt;

    private Integer percent;          // % of questions correct, set on completion

    @Column(length = 2)
    private String grade;             // A..F, set on completion

    @OneToMany(mappedBy = "session", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC")
    private List<PracticeAnswer> answers = new ArrayList<>();

    protected PracticeSession() {
    }

    public PracticeSession(String username, String candidateName, String tracker, String topicLabel,
                           Difficulty difficulty, LocalDate practiceDate) {
        this.username = username;
        this.candidateName = candidateName;
        this.tracker = tracker;
        this.topicLabel = topicLabel;
        this.difficulty = difficulty;
        this.practiceDate = practiceDate;
    }

    public void addAnswer(PracticeAnswer answer) {
        answer.setSession(this);
        answers.add(answer);
    }

    public Optional<PracticeAnswer> answerAt(int position) {
        return answers.stream().filter(a -> a.getPosition() == position).findFirst();
    }

    public boolean isCompleted() {
        return completedAt != null;
    }

    public void complete(int percent, String grade) {
        this.percent = percent;
        this.grade = grade;
        this.completedAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getUsername() { return username; }
    public String getCandidateName() { return candidateName; }
    public String getTracker() { return tracker; }
    public String getTopicLabel() { return topicLabel; }
    public Difficulty getDifficulty() { return difficulty; }
    public LocalDate getPracticeDate() { return practiceDate; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getCompletedAt() { return completedAt; }
    public Integer getPercent() { return percent; }
    public String getGrade() { return grade; }
    public List<PracticeAnswer> getAnswers() { return answers; }
}
