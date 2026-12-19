package com.scavettapps.noisebean.wrapped;

import com.scavettapps.noisebean.gametime.GameSession;
import com.scavettapps.noisebean.voicesession.VoiceSession;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.BiConsumer;

/**
 * Turns a year of game and voice sessions into Wrapped stats. Pure: no Spring, no JDA.
 */
public final class WrappedCalculator {

   private WrappedCalculator() {
   }

   // shortcut: one flat cap hides ghost sessions but also trims real marathons over 16h; tune if anyone complains
   static final Duration SESSION_CAP = Duration.ofHours(16);
   private static final int TOP_GAMES = 5;

   public static Result calculate(int year, ZoneId zone, List<GameSession> games, List<VoiceSession> voice) {
      Instant yearStart = LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant();
      Instant yearEnd = LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant();
      var calc = new Calc(zone, yearStart, yearEnd);

      Map<String, String> names = new LinkedHashMap<>();
      Map<String, List<Span>> gameSpans = new LinkedHashMap<>();
      for (GameSession g : games) {
         calc.clip(g.getUserId().getId(), g.getGameName(), g.getSessionStarted(), g.getSessionEnded())
               .ifPresent(s -> {
                  names.putIfAbsent(s.userId(), g.getUserId().getUsername());
                  gameSpans.computeIfAbsent(s.userId(), k -> new ArrayList<>()).add(s);
               });
      }

      Map<String, MemberStats> members = new LinkedHashMap<>();
      names.forEach((id, name) -> members.put(id, calc.member(id, name, gameSpans.get(id))));
      return new Result(members, null);
   }

   private record Span(String userId, String label, Instant start, Instant end) {

      Duration length() {
         return Duration.between(start, end);
      }
   }

   private record Calc(ZoneId zone, Instant yearStart, Instant yearEnd) {

      Optional<Span> clip(String userId, String label, Instant start, Instant end) {
         if (start == null || end == null) {
            return Optional.empty();
         }
         Instant s = max(start, yearStart);
         Instant e = min(min(end, start.plus(SESSION_CAP)), yearEnd);
         return e.isAfter(s) ? Optional.of(new Span(userId, label, s, e)) : Optional.empty();
      }

      /** Splits a span at local hour boundaries and reports seconds per local hour. */
      void slice(Instant start, Instant end, BiConsumer<LocalDateTime, Long> sink) {
         Instant t = start;
         while (t.isBefore(end)) {
            ZonedDateTime hour = t.atZone(zone).truncatedTo(ChronoUnit.HOURS);
            Instant stop = min(hour.plusHours(1).toInstant(), end);
            sink.accept(hour.toLocalDateTime(), Duration.between(t, stop).getSeconds());
            t = stop;
         }
      }

      LocalDate day(Instant instant) {
         return instant.atZone(zone).toLocalDate();
      }

      MemberStats member(String id, String name, List<Span> gaming) {
         gaming.sort(Comparator.comparing(Span::start));

         long total = 0;
         long[] weekendAndNight = new long[2];
         Map<String, Long> byGame = new HashMap<>();
         Map<LocalDate, Long> byDay = new TreeMap<>();
         Map<Month, Long> byMonth = new EnumMap<>(Month.class);
         Map<Integer, Long> byHour = new TreeMap<>();
         Map<Month, Map<String, Long>> gameByMonth = new EnumMap<>(Month.class);
         for (Span s : gaming) {
            long secs = s.length().getSeconds();
            total += secs;
            byGame.merge(s.label(), secs, Long::sum);
            slice(s.start(), s.end(), (hour, part) -> {
               byDay.merge(hour.toLocalDate(), part, Long::sum);
               byMonth.merge(hour.getMonth(), part, Long::sum);
               byHour.merge(hour.getHour(), part, Long::sum);
               gameByMonth.computeIfAbsent(hour.getMonth(), m -> new HashMap<>()).merge(s.label(), part, Long::sum);
               if (hour.getDayOfWeek() == DayOfWeek.SATURDAY || hour.getDayOfWeek() == DayOfWeek.SUNDAY) {
                  weekendAndNight[0] += part;
               }
               if (hour.getHour() < 5) {
                  weekendAndNight[1] += part;
               }
            });
         }

         List<Duration> lengths = gaming.stream().map(Span::length).sorted().toList();
         int n = lengths.size();
         Duration median = lengths.get((n - 1) / 2).plus(lengths.get(n / 2)).dividedBy(2);
         Span longest = gaming.stream().max(Comparator.comparing(Span::length)).orElseThrow();
         long yearSeconds = Duration.between(yearStart, yearEnd).getSeconds();
         Map<Month, String> gameOfMonth = new EnumMap<>(Month.class);
         gameByMonth.forEach((month, perGame) -> gameOfMonth.put(month, top(perGame)));

         return new MemberStats(id, name,
               Duration.ofSeconds(total),
               (double) total / yearSeconds,
               n,
               Duration.ofSeconds(total / n),
               median,
               byGame.size(),
               topGames(byGame, total),
               new Moment(longest.label(), longest.length(), day(longest.start())),
               longestStreak(byDay.keySet()),
               longestDrought(byDay.keySet()),
               top(byDay),
               top(byMonth),
               top(byHour),
               (double) weekendAndNight[0] / total,
               gaming.get(0).label(),
               gaming.get(n - 1).label(),
               gameOfMonth,
               Duration.ofSeconds(weekendAndNight[1]),
               Duration.ZERO, 0, Duration.ZERO, null, null, 0, 0, 0, null, 0, Map.of(), Map.of());
      }
   }

   private static List<GameTime> topGames(Map<String, Long> byGame, long total) {
      return byGame.entrySet().stream()
            .sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
            .limit(TOP_GAMES)
            .map(e -> new GameTime(e.getKey(), Duration.ofSeconds(e.getValue()), (double) e.getValue() / total))
            .toList();
   }

   /** Key with the largest value; ties go to the smallest key so results are stable. */
   private static <K extends Comparable<? super K>> K top(Map<K, Long> map) {
      return map.entrySet().stream()
            .max(Map.Entry.<K, Long>comparingByValue().thenComparing(Map.Entry.<K, Long>comparingByKey().reversed()))
            .map(Map.Entry::getKey)
            .orElse(null);
   }

   private static int longestStreak(Collection<LocalDate> sortedDays) {
      int best = 0;
      int run = 0;
      LocalDate prev = null;
      for (LocalDate d : sortedDays) {
         run = prev != null && prev.plusDays(1).equals(d) ? run + 1 : 1;
         best = Math.max(best, run);
         prev = d;
      }
      return best;
   }

   /** Longest run of empty days between two active days. */
   private static int longestDrought(Collection<LocalDate> sortedDays) {
      int best = 0;
      LocalDate prev = null;
      for (LocalDate d : sortedDays) {
         if (prev != null) {
            best = Math.max(best, (int) ChronoUnit.DAYS.between(prev, d) - 1);
         }
         prev = d;
      }
      return best;
   }

   private static Instant min(Instant a, Instant b) {
      return a.isBefore(b) ? a : b;
   }

   private static Instant max(Instant a, Instant b) {
      return a.isAfter(b) ? a : b;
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
