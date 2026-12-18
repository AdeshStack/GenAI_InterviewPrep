package com.big4.dsatracker.note;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface QuestionNoteRepository extends JpaRepository<QuestionNote, Long> {

    List<QuestionNote> findByUsernameAndTrackerOrderByQuestionIdAsc(String username, String tracker);

    Optional<QuestionNote> findByUsernameAndTrackerAndQuestionId(String username, String tracker, Integer questionId);
}
