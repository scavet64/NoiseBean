package com.scavettapps.noisebean.wrapped;

import com.scavettapps.noisebean.gametime.GameSession;
import com.scavettapps.noisebean.voicesession.VoiceSession;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Month;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns a year of game and voice sessions into Wrapped stats. Pure: no Spring, no JDA.
 */
public final class WrappedCalculator {

   private WrappedCalculator() {
   }

   public static Result calculate(int year, ZoneId zone, List<GameSession> games, List<VoiceSession> voice) {
      Instant yearStart = LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant();
      Instant yearEnd = LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant();

      Map<String, MemberStats> members = new LinkedHashMap<>();
      Map<String, Duration> totals = new LinkedHashMap<>();
      for (GameSession g : games) {
         Instant start = g.getSessionStarted().isBefore(yearStart) ? yearStart : g.getSessionStarted();
         Instant end = g.getSessionEnded().isAfter(yearEnd) ? yearEnd : g.getSessionEnded();
         totals.merge(g.getUserId().getId(), Duration.between(start, end), Duration::plus);
      }
      totals.forEach((id, total) -> members.put(id, new MemberStats(id, null, total, 0, 0, Duration.ZERO,
            Duration.ZERO, 0, List.of(), null, 0, 0, null, null, null, 0, null, null, Map.of(), Duration.ZERO,
            Duration.ZERO, 0, Duration.ZERO, null, null, 0, 0, 0, null, 0, Map.of(), Map.of())));
      return new Result(members, null);
   }

   /** "9h 42m", or "42m" under an hour. */
   public static String format(Duration d) {
      long h = d.toHours();
      long m = d.toMinutesPart();
      return h > 0 ? h + "h " + m + "m" : m + "m";
   }

   /** members is keyed by NoiseBean user id and holds everyone with at least one session in the year. */
   public record Result(Map<String, MemberStats> members, ServerStats server) {
   }

   /** share is 0..1 of the owner's (member or server) total gaming time. */
   public record GameTime(String game, Duration time, double share) {
   }

   /** A single standout session: label is the game or the channel. */
   public record Moment(String label, Duration length, LocalDate date) {
   }

   /** place is 1-based and shared on ties. gapToNext is in the stat's unit (seconds, or games) to the next place up; 0 for first. */
   public record Rank(int place, int of, long gapToNext) {
   }

   public enum RankedStat {
      GAMING_HOURS, VOICE_HOURS, LONGEST_SESSION, DISTINCT_GAMES
   }

   /**
    * Shares are 0..1. Nullable fields (longestSession, busiestDay, busiestMonth, peakHour, firstGame, lastGame,
    * topChannel, longestCall, mostSocialGame) are null when the member has no game or voice data. overlapWith is
    * keyed by the other member's user id.
    */
   public record MemberStats(
         String userId,
         String name,
         // gaming
         Duration gamingTotal,
         double shareOfYear,
         int gamingSessions,
         Duration averageSession,
         Duration medianSession,
         int distinctGames,
         List<GameTime> topGames,
         Moment longestSession,
         int longestStreakDays,
         int longestDroughtDays,
         LocalDate busiestDay,
         Month busiestMonth,
         Integer peakHour,
         double weekendShare,
         String firstGame,
         String lastGame,
         Map<Month, String> gameOfMonth,
         Duration nightOwl,
         // voice
         Duration voiceTotal,
         int voiceSessions,
         Duration averageCall,
         String topChannel,
         Moment longestCall,
         int voiceDays,
         double aloneShare,
         // crossover
         double gamingInVoiceShare,
         String mostSocialGame,
         int partyStarts,
         Map<String, Duration> overlapWith,
         Map<RankedStat, Rank> ranks) {
   }

   public record Duo(String nameA, String nameB, Duration together) {
   }

   /** winners holds every tied member's name. detail is display text such as "9h 42m in Factorio". */
   public record Award(String title, List<String> winners, String detail) {
   }

   /** duos is sorted most time together first. Nullable fields are null when there's no data for them. */
   public record ServerStats(
         Duration gamingTotal,
         int distinctGames,
         List<GameTime> topGames,
         Map<Month, String> gameOfMonth,
         LocalDate busiestDay,
         Duration busiestDayTotal,
         Duration voiceTotal,
         String busiestChannel,
         int groupNights,
         LocalDate biggestGroupNight,
         Duration biggestGroupNightLength,
         List<Duo> duos,
         List<Award> awards) {
   }
}
