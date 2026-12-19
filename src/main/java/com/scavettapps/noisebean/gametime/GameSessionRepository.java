/**
 * Copyright 2020 - Vincent Scavetta - All Rights Reserved
 */
package com.scavettapps.noisebean.gametime;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/**
 *
 * @author Vincent Scavetta.
 */
public interface GameSessionRepository extends JpaRepository<GameSession, Long> {

   Optional<GameSession> findByUserId_IdAndGameName(String userId, String gameName);

   List<GameSession> findAllByUserId_Id(String userId);

   List<GameSession> findAllByUserId_IdAndSessionStartedAfter(String userId, Instant instant);

   List<GameSession> findAllByUserId_IdAndSessionStartedAfterAndSessionStartedBefore(String userId, Instant from, Instant to);

   List<GameSession> findAllByGameName(String gameName);

   List<GameSession> findAllByUserId_IdAndGameNameIgnoreCase(String userId, String gameName);

   Optional<GameSession> findByUserId_IdAndSessionEndedIsNull(String userId);

   Optional<GameSession> findByUserId_IdAndGameNameAndSessionEndedIsNull(String userId, String gameName);

   Optional<GameSession> findFirstByUserId_IdAndGameNameAndSessionEndedIsNotNullOrderBySessionEndedDesc(String userId, String gameName);

   List<GameSession> findAllBySessionEndedIsNullAndSessionStartedBefore(Instant instant);

   List<GameSession> findAllBySessionStartedBeforeAndSessionEndedAfter(Instant yearEnd, Instant yearStart);

   @Transactional
   @Modifying
   @Query("UPDATE GameSession s SET s.lastSeen = :now WHERE s.sessionEnded IS NULL")
   int markOpenSessionsSeen(@Param("now") Instant now);
}
