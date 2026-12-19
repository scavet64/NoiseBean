package com.scavettapps.noisebean.wrapped;

import static org.assertj.core.api.Assertions.assertThat;

import com.scavettapps.noisebean.gametime.GameSession;
import com.scavettapps.noisebean.users.NoiseBeanUser;
import com.scavettapps.noisebean.voicesession.VoiceSession;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class WrappedCalculatorTest {

   private static final ZoneId ZONE = ZoneId.of("America/New_York");

   private static final NoiseBeanUser ALICE = user("1", "alice");
   private static final NoiseBeanUser BOB = user("2", "bob");
   private static final NoiseBeanUser CAROL = user("3", "carol");

   private final List<GameSession> games = new ArrayList<>();
   private final List<VoiceSession> voice = new ArrayList<>();

   @Test
   void sessionCrossingNewYearOnlyCountsThePartInsideTheYear() {
      game(ALICE, "Factorio", "2025-12-31T23:00", "2026-01-01T02:00");

      assertThat(member(ALICE).gamingTotal()).isEqualTo(Duration.ofHours(2));
   }

   private WrappedCalculator.MemberStats member(NoiseBeanUser user) {
      return result().members().get(user.getId());
   }

   private WrappedCalculator.Result result() {
      return WrappedCalculator.calculate(2026, ZONE, games, voice);
   }

   private void game(NoiseBeanUser user, String name, String start, String end) {
      games.add(GameSession.builder().userId(user).gameName(name)
            .sessionStarted(at(start)).sessionEnded(at(end)).build());
   }

   private void voice(NoiseBeanUser user, String channel, String start, String end) {
      voice.add(VoiceSession.builder().userId(user).channelName(channel)
            .sessionStarted(at(start)).sessionEnded(at(end)).build());
   }

   private static Instant at(String localDateTime) {
      return LocalDateTime.parse(localDateTime).atZone(ZONE).toInstant();
   }

   private static NoiseBeanUser user(String id, String name) {
      return NoiseBeanUser.builder().id(id).username(name).build();
   }
}
