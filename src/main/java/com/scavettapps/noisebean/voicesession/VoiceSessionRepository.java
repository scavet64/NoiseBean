/**
 * Copyright 2020 Vincent Scavetta
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.scavettapps.noisebean.voicesession;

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
public interface VoiceSessionRepository extends JpaRepository<VoiceSession, Long> {
   
   Optional<VoiceSession> findByUserId_IdAndSessionEndedIsNull(String userId);

   List<VoiceSession> findAllBySessionEndedIsNullAndSessionStartedBefore(Instant instant);

   List<VoiceSession> findAllBySessionStartedBeforeAndSessionEndedAfter(Instant yearEnd, Instant yearStart);

   @Transactional
   @Modifying
   @Query("UPDATE VoiceSession s SET s.lastSeen = :now WHERE s.sessionEnded IS NULL")
   int markOpenSessionsSeen(@Param("now") Instant now);
}
