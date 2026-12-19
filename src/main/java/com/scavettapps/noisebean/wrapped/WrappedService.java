package com.scavettapps.noisebean.wrapped;

import com.scavettapps.noisebean.gametime.GameSessionRepository;
import com.scavettapps.noisebean.voicesession.VoiceSessionRepository;
import com.scavettapps.noisebean.wrapped.WrappedCalculator.Result;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.stereotype.Service;

@Service
public class WrappedService {

   public static final ZoneId ZONE = ZoneId.of("America/New_York");

   private final GameSessionRepository gameSessionRepository;
   private final VoiceSessionRepository voiceSessionRepository;

   public WrappedService(GameSessionRepository gameSessionRepository, VoiceSessionRepository voiceSessionRepository) {
      this.gameSessionRepository = gameSessionRepository;
      this.voiceSessionRepository = voiceSessionRepository;
   }

   public Result wrapped(int year) {
      Instant yearStart = LocalDate.of(year, 1, 1).atStartOfDay(ZONE).toInstant();
      Instant yearEnd = LocalDate.of(year + 1, 1, 1).atStartOfDay(ZONE).toInstant();
      return WrappedCalculator.calculate(year, ZONE,
            gameSessionRepository.findAllBySessionStartedBeforeAndSessionEndedAfter(yearEnd, yearStart),
            voiceSessionRepository.findAllBySessionStartedBeforeAndSessionEndedAfter(yearEnd, yearStart));
   }
}
