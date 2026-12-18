package com.big4.dsatracker.practice;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Set;

public interface PracticeAnswerRepository extends JpaRepository<PracticeAnswer, Long> {

    // Questions this user has already been asked on this topic, so new tests pick different ones.
    @Query("select distinct a.questionId from PracticeAnswer a "
            + "where a.session.username = :username and a.tracker = :tracker")
    Set<Integer> findAskedQuestionIds(@Param("username") String username, @Param("tracker") String tracker);

    // Most recent question texts asked to this user on this topic, sent to the AI as "do not repeat".
    @Query("select a.title from PracticeAnswer a "
            + "where a.session.username = :username and a.tracker = :tracker "
            + "order by a.session.createdAt desc, a.position asc")
    List<String> findRecentTitles(@Param("username") String username, @Param("tracker") String tracker, Pageable page);
}
