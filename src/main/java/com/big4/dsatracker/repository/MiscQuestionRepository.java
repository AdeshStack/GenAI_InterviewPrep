package com.big4.dsatracker.repository;

import com.big4.dsatracker.entity.MiscQuestion;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MiscQuestionRepository extends JpaRepository<MiscQuestion, Long> {

    // Used by Interview Practice to avoid saving the same question to Misc twice.
    boolean existsByTitleIgnoreCase(String title);
}
