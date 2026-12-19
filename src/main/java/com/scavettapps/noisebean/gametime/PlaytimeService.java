package com.scavettapps.noisebean.gametime;

import org.springframework.stereotype.Service;

@Service
public class PlaytimeService {

   private final GameSessionService gameSessionService;

   public PlaytimeService(
         GameSessionService gameSessionService) {
      this.gameSessionService = gameSessionService;
   }

}
