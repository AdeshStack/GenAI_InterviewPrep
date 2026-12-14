package com.big4.dsatracker.practice;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PracticeSessionRepository extends JpaRepository<PracticeSession, Long> {

    // Always look sessions up together with their owner, so one user can never open another's.
    Optional<PracticeSession> findByIdAndUsername(Long id, String username);

    List<PracticeSession> findTop50ByUsernameOrderByCreatedAtDesc(String username);
}
