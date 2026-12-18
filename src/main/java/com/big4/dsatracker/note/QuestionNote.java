package com.big4.dsatracker.note;

import jakarta.persistence.*;

import java.time.Instant;

// A personal note on one question of one tracker page. Unlike tracker progress, notes
// belong to a user: one row per (username, tracker, question).
@Entity
@Table(name = "question_note",
        uniqueConstraints = @UniqueConstraint(columnNames = {"username", "tracker", "question_id"}),
        indexes = @Index(columnList = "username, tracker"))
public class QuestionNote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50)
    private String username;

    @Column(nullable = false, length = 40)
    private String tracker;

    @Column(name = "question_id", nullable = false)
    private Integer questionId;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String text;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    protected QuestionNote() {
    }

    public QuestionNote(String username, String tracker, Integer questionId, String text) {
        this.username = username;
        this.tracker = tracker;
        this.questionId = questionId;
        this.text = text;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public void updateText(String text) {
        this.text = text;
        this.updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getUsername() { return username; }
    public String getTracker() { return tracker; }
    public Integer getQuestionId() { return questionId; }
    public String getText() { return text; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
