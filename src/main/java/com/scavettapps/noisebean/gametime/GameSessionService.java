/**
 * Copyright 2020 - Vincent Scavetta - All Rights Reserved
 */
package com.scavettapps.noisebean.gametime;

import com.scavettapps.noisebean.users.NoiseBeanUser;
import com.scavettapps.noisebean.users.NoiseBeanUserService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 *
 * @author Vincent Scavetta.
 */
@Service
@Slf4j
public class GameSessionService {

   private final GameSessionRepository gameSessionRepository;
   private final NoiseBeanUserService noiseBeanUserService;
   private final Instant bootTime = Instant.now();

   public GameSessionService(
         GameSessionRepository activeChatterRepository,
         NoiseBeanUserService noiseBeanUserService) {
      this.gameSessionRepository = activeChatterRepository;
      this.noiseBeanUserService = noiseBeanUserService;
   }

   public GameSession startNewSession(String userId, String gameName) {
      NoiseBeanUser user = this.noiseBeanUserService.getNoiseBeanUser(userId);
      GameSession newSession = GameSession.builder()
            .gameName(gameName)
            .userId(user)
            .build();

      return this.gameSessionRepository.save(newSession);
   }

   public GameSession startNewSession(String userId, String gameName, Instant startTime) {
      // If there is a existing session, end it and start a new one
      NoiseBeanUser user = this.noiseBeanUserService.getNoiseBeanUser(userId);
      this.gameSessionRepository.findByUserId_IdAndSessionEndedIsNull(user.getId())
            .ifPresent(session -> closeSession(session, Instant.now()));

      // Discord's start time can predate a session we already recorded (e.g. one closed by
      // closeStaleSessions while the user kept playing), so don't count that time twice.
      Instant lastEnded = this.gameSessionRepository
            .findFirstByUserId_IdAndGameNameAndSessionEndedIsNotNullOrderBySessionEndedDesc(user.getId(), gameName)
            .map(GameSession::getSessionEnded)
            .orElse(Instant.MIN);
      if (startTime.isBefore(lastEnded)) {
         startTime = lastEnded;
      }

      GameSession newSession = GameSession.builder()
            .gameName(gameName)
            .userId(user)
            .sessionStarted(startTime)
            .build();

      return this.gameSessionRepository.save(newSession);
   }

   public GameSession endSession(String userId, String gameName) throws GameSessionDoesNotExist {
      // Get the user object
      NoiseBeanUser user = this.noiseBeanUserService.getNoiseBeanUser(userId);
      GameSession session = this.gameSessionRepository.findByUserId_IdAndGameNameAndSessionEndedIsNull(
            user.getId(),
            gameName).orElseThrow(() -> new GameSessionDoesNotExist());

      GameSession closed = closeSession(session, Instant.now());

      log.info("Ending session of [{}] for [{}] min by [{}]",
            gameName,
            closed.getMinPlayed(),
            userId);

      return closed;
   }

   /**
    * Records that all open sessions are still active as of now. If the bot goes down, this is the
    * best known end time for any game that stops while it's offline.
    */
   @Scheduled(fixedRate = 1, timeUnit = TimeUnit.MINUTES)
   @PreDestroy
   public void markOpenSessionsSeen() {
      this.gameSessionRepository.markOpenSessionsSeen(Instant.now());
   }

   /**
    * Closes sessions left open from before this boot, using the last time they were seen as the
    * end time. If the user is still playing, a new session is recorded when the game ends (see
    * the retroactive path in GameSessionListener), starting where this one left off.
    */
   public void closeStaleSessions() {
      List<GameSession> stale = this.gameSessionRepository.findAllBySessionEndedIsNullAndSessionStartedBefore(bootTime);
      for (GameSession session : stale) {
         // Sessions from before lastSeen existed have no known end, so record them as zero length
         Instant end = session.getLastSeen() != null ? session.getLastSeen() : session.getSessionStarted();
         GameSession closed = closeSession(session, end);
         log.warn("Closed stale GameSession [{}] of [{}] for [{}] at [{}] ({} min)",
               closed.getGameSessionId(),
               closed.getGameName(),
               closed.getUserId().getId(),
               end,
               closed.getMinPlayed());
      }
   }

   private GameSession closeSession(GameSession session, Instant end) {
      session.setSessionEnded(end);
      session.setMinPlayed(ChronoUnit.MINUTES.between(session.getSessionStarted(), end));
      return this.gameSessionRepository.save(session);
   }

   public boolean doesSessionExist(String userId) {
      NoiseBeanUser user = this.noiseBeanUserService.getNoiseBeanUser(userId);
      return this.gameSessionRepository.findByUserId_IdAndSessionEndedIsNull(user.getId()).isPresent();
   }

   public boolean doesSessionExist(String userId, String gameName) {
      NoiseBeanUser user = this.noiseBeanUserService.getNoiseBeanUser(userId);
      return this.gameSessionRepository.findByUserId_IdAndGameNameAndSessionEndedIsNull(user.getId(), gameName).isPresent();
   }

   public GamePlayTime getPlaytime(String userId, String gameName) {
      NoiseBeanUser user = this.noiseBeanUserService.getNoiseBeanUser(userId);
      List<GameSession> sessions = this.gameSessionRepository.findAllByUserId_IdAndGameNameIgnoreCase(
            user.getId(),
            gameName);

      var gamePlayTime = new GamePlayTime(gameName);
      for (GameSession session : sessions) {
         gamePlayTime.addPlayTime(Math.max(0, session.calculateTimePlayed(ChronoUnit.MILLIS))); // open sessions return -1
      }

      return gamePlayTime;
   }

   public List<GamePlayTime> getPlayTimeList(String userId) {
      NoiseBeanUser user = this.noiseBeanUserService.getNoiseBeanUser(userId);
      List<GameSession> sessions = this.gameSessionRepository.findAllByUserId_Id(user.getId());

      var playtimes = buildGamePlayTimes(sessions);
      playtimes.sort(GamePlayTime.PlayTimeDesc);
      return playtimes;
   }

   public List<GamePlayTime> getPlayTimeList(String userId, Instant from, Instant to) {
      NoiseBeanUser user = this.noiseBeanUserService.getNoiseBeanUser(userId);
      List<GameSession> sessions = this.gameSessionRepository.findAllByUserId_IdAndSessionStartedAfterAndSessionStartedBefore(user.getId(), from, to);

      var playtimes = buildGamePlayTimes(sessions);
      playtimes.sort(GamePlayTime.PlayTimeDesc);
      return playtimes;
   }

   public List<GamePlayTime> getPlayTimeList(String userId, Instant since) {
      NoiseBeanUser user = this.noiseBeanUserService.getNoiseBeanUser(userId);
      List<GameSession> sessions = this.gameSessionRepository.findAllByUserId_IdAndSessionStartedAfter(user.getId(), since);

      var playtimes = buildGamePlayTimes(sessions);
      playtimes.sort(GamePlayTime.PlayTimeDesc);
      return playtimes;
   }

   public List<GamePlayTime> getPlayTimeList(String userId, int top) {
      NoiseBeanUser user = this.noiseBeanUserService.getNoiseBeanUser(userId);
      List<GameSession> sessions = this.gameSessionRepository.findAllByUserId_Id(user.getId());

      List<GamePlayTime> playtimes = buildGamePlayTimes(sessions);
      playtimes.sort(GamePlayTime.PlayTimeDesc);

      List<GamePlayTime> limitedList = new ArrayList<>();
      for (int i = 0; i < top && i < playtimes.size(); i++) {
         limitedList.add(playtimes.get(i));
      }
      return limitedList;
   }

   @NotNull
   private List<GamePlayTime> buildGamePlayTimes(List<GameSession> sessions) {
      List<GamePlayTime> gamePlayTimeList = new ArrayList<>();
      for (GameSession session : sessions) {
         var playtime = gamePlayTimeList.stream()
               .filter(existingPlaytime -> existingPlaytime.getGameName().equals(session.getGameName()))
               .findFirst()
               .orElseGet(() -> createAndSaveNewPlayTime(session.getGameName(), gamePlayTimeList));

         playtime.addPlayTime(Math.max(0, session.calculateTimePlayed(ChronoUnit.MILLIS))); // open sessions return -1
      }
      return gamePlayTimeList;
   }

   private GamePlayTime createAndSaveNewPlayTime(String gameName, List<GamePlayTime> list) {
      var newGameTime = new GamePlayTime(gameName);
      list.add(newGameTime);
      return newGameTime;
   }
}
