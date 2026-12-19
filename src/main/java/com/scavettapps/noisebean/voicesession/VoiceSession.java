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
import java.time.Instant;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 *
 * @author Vincent Scavetta.
 */
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Data
@Builder
public class VoiceSession {

   @Id
   @GeneratedValue(strategy = GenerationType.AUTO)
   private long voiceSessionId;

   @NotNull
   @ManyToOne
   private NoiseBeanUser userId;

   @NotNull
   private String channelName;

   @NotNull
   @Builder.Default
   private Instant sessionStarted = Instant.now();

   private Instant sessionEnded;

   /**
    * Last time the bot confirmed this session was still open. Used as the end time if the bot
    * goes offline before seeing the user leave.
    */
   private Instant lastSeen;

   @Builder.Default
   private long length = -1;

   @Builder.Default
   private Instant dateCreated = Instant.now();
}
