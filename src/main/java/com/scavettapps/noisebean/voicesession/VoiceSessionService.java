/**
 * Copyright 2020 Vincent Scavetta
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License
 * is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express
 * or implied. See the License for the specific language governing permissions and limitations under
 * the License.
 */
package com.scavettapps.noisebean.voicesession;

import com.scavettapps.noisebean.users.NoiseBeanUser;
import com.scavettapps.noisebean.users.NoiseBeanUserService;
import lombok.extern.slf4j.Slf4j;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import jakarta.annotation.PreDestroy;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 *
 * @author Vincent Scavetta.
 */
@Service
@Slf4j
public class VoiceSessionService {

   private final VoiceSessionRepository voiceSessionRepository;
   private final Instant bootTime = Instant.now();

   public VoiceSessionService(
         VoiceSessionRepository voiceSessionRepository,
         NoiseBeanUserService noiseBeanUserService) {
      this.voiceSessionRepository = voiceSessionRepository;
   }

   public VoiceSession startNewSession(NoiseBeanUser noiseBeanUser, String channelName) {
      VoiceSession newSession = VoiceSession.builder()
            .channelName(channelName)
            .userId(noiseBeanUser)
            .build();

      log.info("Starting VoiceSession for user [{} - {}] in channel [{}]",
            noiseBeanUser.getId(),
            noiseBeanUser.getUsername(),
            channelName);
      return this.voiceSessionRepository.save(newSession);
   }

   public VoiceSession endSession(NoiseBeanUser noiseBeanUser) throws VoiceSessionDoesNotExist {
      VoiceSession session = this.voiceSessionRepository.findByUserId_IdAndSessionEndedIsNull(
            noiseBeanUser.getId())
            .orElseThrow(() -> new VoiceSessionDoesNotExist());

      VoiceSession closed = closeSession(session, Instant.now());

      log.info("Ending VoiceSession for user [{} - {}] in channel [{}] for [{}] min",
            noiseBeanUser.getId(),
            noiseBeanUser.getUsername(),
            closed.getChannelName(),
            closed.getLength());

      return closed;
   }

   /**
    * Records that all open sessions are still active as of now. If the bot goes down, this is the
    * best known end time for anyone who leaves voice while it's offline.
    */
   @Scheduled(fixedRate = 1, timeUnit = TimeUnit.MINUTES)
   @PreDestroy
   public void markOpenSessionsSeen() {
      this.voiceSessionRepository.markOpenSessionsSeen(Instant.now());
   }

   /**
    * Closes sessions left open from before this boot, using the last time they were seen as the
    * end time. Sessions for users who are still in voice are left open.
    *
    * @param userIdsInVoice IDs of users currently connected to a voice channel
    */
   public void closeStaleSessions(Set<String> userIdsInVoice) {
      List<VoiceSession> stale = this.voiceSessionRepository.findAllBySessionEndedIsNullAndSessionStartedBefore(bootTime);
      for (VoiceSession session : stale) {
         if (userIdsInVoice.contains(session.getUserId().getId())) {
            continue;
         }
         // Sessions from before lastSeen existed have no known end, so record them as zero length
         Instant end = session.getLastSeen() != null ? session.getLastSeen() : session.getSessionStarted();
         VoiceSession closed = closeSession(session, end);
         log.warn("Closed stale VoiceSession [{}] in [{}] for [{}] at [{}] ({} min)",
               closed.getVoiceSessionId(),
               closed.getChannelName(),
               closed.getUserId().getId(),
               end,
               closed.getLength());
      }
   }

   private VoiceSession closeSession(VoiceSession session, Instant end) {
      session.setSessionEnded(end);
      session.setLength(ChronoUnit.MINUTES.between(session.getSessionStarted(), end));
      return this.voiceSessionRepository.save(session);
   }

   public boolean doesSessionExist(NoiseBeanUser noiseBeanUser) {
      return this.voiceSessionRepository.findByUserId_IdAndSessionEndedIsNull(noiseBeanUser.getId()).isPresent();
   }
}
