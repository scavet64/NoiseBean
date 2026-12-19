package com.scavettapps.noisebean.wrapped;

import static org.assertj.core.api.Assertions.assertThat;

import com.scavettapps.noisebean.gametime.GameSession;
import com.scavettapps.noisebean.users.NoiseBeanUser;
import com.scavettapps.noisebean.voicesession.VoiceSession;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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

   @Test
   void ghostSessionIsCappedAtSixteenHours() {
      game(ALICE, "Factorio", "2026-03-03T08:00", "2026-03-04T04:00");

      var stats = member(ALICE);
      assertThat(stats.gamingTotal()).isEqualTo(Duration.ofHours(16));
      assertThat(stats.longestSession()).isEqualTo(
            new WrappedCalculator.Moment("Factorio", Duration.ofHours(16), LocalDate.of(2026, 3, 3)));
   }

   @Test
   void lateNightSessionCountsTowardTheLocalDayAndHour() {
      // 22:00-23:30 New York is already the next day in UTC
      game(ALICE, "Valorant", "2026-03-03T22:00", "2026-03-03T23:30");

      var stats = member(ALICE);
      assertThat(stats.busiestDay()).isEqualTo(LocalDate.of(2026, 3, 3));
      assertThat(stats.peakHour()).isEqualTo(22);
      assertThat(stats.busiestMonth()).isEqualTo(Month.MARCH);
   }

   @Test
   void nightOwlCountsOnlyMidnightToFiveAm() {
      game(ALICE, "Valorant", "2026-03-03T23:00", "2026-03-04T06:00");

      assertThat(member(ALICE).nightOwl()).isEqualTo(Duration.ofHours(5));
   }

   @Test
   void streakAndDroughtCountWholeLocalDays() {
      game(ALICE, "Factorio", "2026-03-01T20:00", "2026-03-01T21:00");
      game(ALICE, "Factorio", "2026-03-02T20:00", "2026-03-02T21:00");
      game(ALICE, "Factorio", "2026-03-03T20:00", "2026-03-03T21:00");
      game(ALICE, "Factorio", "2026-03-10T20:00", "2026-03-10T21:00");

      var stats = member(ALICE);
      assertThat(stats.longestStreakDays()).isEqualTo(3);
      assertThat(stats.longestDroughtDays()).isEqualTo(6);
   }

   @Test
   void sessionCountsAveragesAndGameBreakdown() {
      game(ALICE, "Factorio", "2026-01-05T20:00", "2026-01-05T23:00"); // Mon, 3h
      game(ALICE, "Valorant", "2026-01-10T20:00", "2026-01-10T21:00"); // Sat, 1h
      game(ALICE, "Factorio", "2026-02-02T20:00", "2026-02-02T22:00"); // Mon, 2h
      game(ALICE, "Valorant", "2026-02-07T20:00", "2026-02-07T22:00"); // Sat, 2h
      game(ALICE, "Valorant", "2026-02-08T20:00", "2026-02-08T21:00"); // Sun, 1h

      var stats = member(ALICE);
      assertThat(stats.name()).isEqualTo("alice");
      assertThat(stats.gamingSessions()).isEqualTo(5);
      assertThat(stats.gamingTotal()).isEqualTo(Duration.ofHours(9));
      assertThat(stats.averageSession()).isEqualTo(Duration.ofMinutes(108));
      assertThat(stats.medianSession()).isEqualTo(Duration.ofHours(2));
      assertThat(stats.distinctGames()).isEqualTo(2);
      assertThat(stats.topGames()).containsExactly(
            new WrappedCalculator.GameTime("Factorio", Duration.ofHours(5), 5.0 / 9),
            new WrappedCalculator.GameTime("Valorant", Duration.ofHours(4), 4.0 / 9));
      assertThat(stats.firstGame()).isEqualTo("Factorio");
      assertThat(stats.lastGame()).isEqualTo("Valorant");
      assertThat(stats.gameOfMonth()).containsExactly(
            Map.entry(Month.JANUARY, "Factorio"), Map.entry(Month.FEBRUARY, "Valorant"));
      assertThat(stats.weekendShare()).isEqualTo(4.0 / 9);
      assertThat(stats.shareOfYear()).isEqualTo(9.0 / (365 * 24));
   }

   @Test
   void voiceTotalsChannelAndLongestCall() {
      voice(ALICE, "General", "2026-04-01T20:00", "2026-04-01T23:00");
      voice(ALICE, "Gaming", "2026-04-02T20:00", "2026-04-02T21:00");
      voice(ALICE, "General", "2026-04-02T22:00", "2026-04-02T23:00");

      var stats = member(ALICE);
      assertThat(stats.voiceTotal()).isEqualTo(Duration.ofHours(5));
      assertThat(stats.voiceSessions()).isEqualTo(3);
      assertThat(stats.averageCall()).isEqualTo(Duration.ofMinutes(100));
      assertThat(stats.topChannel()).isEqualTo("General");
      assertThat(stats.longestCall()).isEqualTo(
            new WrappedCalculator.Moment("General", Duration.ofHours(3), LocalDate.of(2026, 4, 1)));
      assertThat(stats.voiceDays()).isEqualTo(2);
   }

   @Test
   void memberWithOnlyVoiceDataHasEmptyGamingStats() {
      voice(ALICE, "General", "2026-04-01T20:00", "2026-04-01T21:00");

      var stats = member(ALICE);
      assertThat(stats.gamingTotal()).isEqualTo(Duration.ZERO);
      assertThat(stats.longestSession()).isNull();
      assertThat(stats.topGames()).isEmpty();
   }

   @Test
   void overlapOnlyCountsTheSameChannel() {
      voice(ALICE, "General", "2026-04-01T20:00", "2026-04-01T22:00");
      voice(BOB, "General", "2026-04-01T21:00", "2026-04-01T23:00");
      voice(CAROL, "Gaming", "2026-04-01T20:00", "2026-04-01T22:00");

      assertThat(member(ALICE).overlapWith()).containsExactlyInAnyOrderEntriesOf(Map.of(
            BOB.getId(), Duration.ofHours(1),
            CAROL.getId(), Duration.ZERO));
   }

   @Test
   void aloneShareIsTimeWithNobodyElseInTheChannel() {
      voice(ALICE, "General", "2026-04-01T20:00", "2026-04-01T21:00");
      voice(BOB, "General", "2026-04-01T20:30", "2026-04-01T21:30");

      assertThat(member(ALICE).aloneShare()).isEqualTo(0.5);
   }

   @Test
   void partyStarterCountsEmptyChannelJoinsThatSomeoneElseJoins() {
      voice(ALICE, "General", "2026-04-01T20:00", "2026-04-01T22:00"); // started, Bob joins
      voice(BOB, "General", "2026-04-01T21:00", "2026-04-01T22:00");   // joined a busy channel
      voice(CAROL, "Gaming", "2026-04-01T20:00", "2026-04-01T21:00");  // empty, nobody came

      assertThat(member(ALICE).partyStarts()).isEqualTo(1);
      assertThat(member(BOB).partyStarts()).isZero();
      assertThat(member(CAROL).partyStarts()).isZero();
   }

   @Test
   void gamingInVoiceCountsOnlyTimeWithSomeoneElseInTheChannel() {
      game(ALICE, "Valorant", "2026-04-01T20:00", "2026-04-01T22:00");
      game(ALICE, "Factorio", "2026-04-02T20:00", "2026-04-02T22:00");
      voice(ALICE, "General", "2026-04-01T20:00", "2026-04-01T22:00");
      voice(BOB, "General", "2026-04-01T20:00", "2026-04-01T21:00");
      voice(ALICE, "General", "2026-04-02T20:00", "2026-04-02T22:00"); // alone: doesn't count

      var stats = member(ALICE);
      assertThat(stats.gamingInVoiceShare()).isEqualTo(0.25);
      assertThat(stats.mostSocialGame()).isEqualTo("Valorant");
   }

   @Test
   void tiedMembersShareARankAndTheNextPlaceIsSkipped() {
      game(ALICE, "Factorio", "2026-05-01T20:00", "2026-05-01T23:00");
      game(BOB, "Factorio", "2026-05-01T20:00", "2026-05-01T23:00");
      game(CAROL, "Factorio", "2026-05-01T20:00", "2026-05-01T21:00");

      var gaming = WrappedCalculator.RankedStat.GAMING_HOURS;
      assertThat(member(ALICE).ranks().get(gaming)).isEqualTo(new WrappedCalculator.Rank(1, 3, 0));
      assertThat(member(BOB).ranks().get(gaming)).isEqualTo(new WrappedCalculator.Rank(1, 3, 0));
      assertThat(member(CAROL).ranks().get(gaming)).isEqualTo(new WrappedCalculator.Rank(3, 3, 7200));
   }

   @Test
   void awardsListEveryTiedWinner() {
      game(ALICE, "Factorio", "2026-05-01T20:00", "2026-05-01T23:00");
      game(BOB, "Valorant", "2026-05-01T20:00", "2026-05-01T23:00");
      game(CAROL, "Factorio", "2026-05-01T20:00", "2026-05-01T21:00");

      assertThat(award("Most Hours").winners()).containsExactly("alice", "bob");
      assertThat(award("Most Hours").detail()).isEqualTo("3h 0m");
   }

   @Test
   void tiedWinnersWithDifferentDetailsAllShowTheirOwn() {
      game(ALICE, "Factorio", "2026-05-01T20:00", "2026-05-01T23:00");
      game(BOB, "Valorant", "2026-05-01T20:00", "2026-05-01T23:00");

      assertThat(award("Most Loyal").detail()).isEqualTo("100% Factorio · 100% Valorant");
   }

   @Test
   void overlappingDuplicateRowsAreNotCountedTwice() {
      voice(ALICE, "General", "2026-05-01T20:00", "2026-05-01T22:00");
      voice(BOB, "General", "2026-05-01T20:00", "2026-05-01T22:00");
      voice(BOB, "General", "2026-05-01T21:00", "2026-05-01T22:00");

      assertThat(member(ALICE).overlapWith().get(BOB.getId())).isEqualTo(Duration.ofHours(2));
   }

   @Test
   void awardsNobodyEarnedAreLeftOut() {
      game(ALICE, "Factorio", "2026-05-01T20:00", "2026-05-01T23:00");

      assertThat(result().server().awards()).extracting(WrappedCalculator.Award::title)
            .noneMatch(title -> title.endsWith("Party Starter") || title.endsWith("Most Voice"));
   }

   @Test
   void serverTotalsAddUpEveryone() {
      game(ALICE, "Factorio", "2026-05-01T20:00", "2026-05-01T23:00");
      game(BOB, "Factorio", "2026-05-01T20:00", "2026-05-01T22:00");
      game(BOB, "Valorant", "2026-06-02T20:00", "2026-06-02T21:00");
      voice(ALICE, "General", "2026-05-01T20:00", "2026-05-01T22:00");
      voice(BOB, "Gaming", "2026-05-01T20:00", "2026-05-01T21:00");

      var server = result().server();
      assertThat(server.gamingTotal()).isEqualTo(Duration.ofHours(6));
      assertThat(server.distinctGames()).isEqualTo(2);
      assertThat(server.topGames()).extracting(WrappedCalculator.GameTime::game)
            .containsExactly("Factorio", "Valorant");
      assertThat(server.gameOfMonth()).containsExactly(
            Map.entry(Month.MAY, "Factorio"), Map.entry(Month.JUNE, "Valorant"));
      assertThat(server.busiestDay()).isEqualTo(LocalDate.of(2026, 5, 1));
      assertThat(server.busiestDayTotal()).isEqualTo(Duration.ofHours(5));
      assertThat(server.voiceTotal()).isEqualTo(Duration.ofHours(3));
      assertThat(server.busiestChannel()).isEqualTo("General");
   }

   @Test
   void groupNightsNeedEveryMemberInTheSameChannelAtOnce() {
      // May 1: only Alice and Bob together
      voice(ALICE, "General", "2026-05-01T20:00", "2026-05-01T22:00");
      voice(BOB, "General", "2026-05-01T20:00", "2026-05-01T22:00");
      voice(CAROL, "Gaming", "2026-05-01T20:00", "2026-05-01T22:00");
      // May 2: all three overlap 21:00-22:00
      voice(ALICE, "General", "2026-05-02T20:00", "2026-05-02T23:00");
      voice(BOB, "General", "2026-05-02T20:30", "2026-05-02T22:00");
      voice(CAROL, "General", "2026-05-02T21:00", "2026-05-02T23:30");

      var server = result().server();
      assertThat(server.groupNights()).isEqualTo(1);
      assertThat(server.biggestGroupNight()).isEqualTo(LocalDate.of(2026, 5, 2));
      assertThat(server.biggestGroupNightLength()).isEqualTo(Duration.ofHours(1));
   }

   @Test
   void duosAreSortedMostTimeTogetherFirst() {
      voice(ALICE, "General", "2026-05-01T20:00", "2026-05-01T23:00");
      voice(BOB, "General", "2026-05-01T20:00", "2026-05-01T23:00");
      voice(CAROL, "General", "2026-05-01T22:00", "2026-05-01T23:00");

      assertThat(result().server().duos()).containsExactly(
            new WrappedCalculator.Duo("alice", "bob", Duration.ofHours(3)),
            new WrappedCalculator.Duo("alice", "carol", Duration.ofHours(1)),
            new WrappedCalculator.Duo("bob", "carol", Duration.ofHours(1)));
   }

   @Test
   void yearWithNoDataHasNoMembers() {
      game(ALICE, "Factorio", "2025-05-01T20:00", "2025-05-01T23:00");

      var result = result();
      assertThat(result.members()).isEmpty();
      assertThat(result.server().gamingTotal()).isEqualTo(Duration.ZERO);
      assertThat(result.server().awards()).isEmpty();
   }

   private WrappedCalculator.Award award(String title) {
      return result().server().awards().stream()
            .filter(a -> a.title().endsWith(title)).findFirst().orElseThrow();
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
