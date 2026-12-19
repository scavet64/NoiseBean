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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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
      Map<String, List<Span>> gameSpans = new HashMap<>();
      Map<String, List<Span>> voiceSpans = new HashMap<>();
      for (GameSession g : games) {
         calc.clip(g.getUserId().getId(), g.getGameName(), g.getSessionStarted(), g.getSessionEnded())
               .ifPresent(s -> {
                  names.putIfAbsent(s.userId(), g.getUserId().getUsername());
                  gameSpans.computeIfAbsent(s.userId(), k -> new ArrayList<>()).add(s);
               });
      }
      for (VoiceSession v : voice) {
         calc.clip(v.getUserId().getId(), v.getChannelName(), v.getSessionStarted(), v.getSessionEnded())
               .ifPresent(s -> {
                  names.putIfAbsent(s.userId(), v.getUserId().getUsername());
                  voiceSpans.computeIfAbsent(s.userId(), k -> new ArrayList<>()).add(s);
               });
      }

      Map<String, List<Span>> voiceByChannel = new HashMap<>();
      voiceSpans.values().forEach(list -> list.forEach(
            s -> voiceByChannel.computeIfAbsent(s.label(), k -> new ArrayList<>()).add(s)));

      Map<String, MemberStats> members = new LinkedHashMap<>();
      names.forEach((id, name) -> members.put(id, calc.member(id, name,
            gameSpans.getOrDefault(id, new ArrayList<>()),
            voiceSpans.getOrDefault(id, new ArrayList<>()),
            voiceByChannel, names.keySet())));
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

      MemberStats member(String id, String name, List<Span> gaming, List<Span> voice,
            Map<String, List<Span>> voiceByChannel, Collection<String> memberIds) {
         gaming.sort(Comparator.comparing(Span::start));
         voice.sort(Comparator.comparing(Span::start));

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
         Duration median = n == 0 ? Duration.ZERO
               : lengths.get((n - 1) / 2).plus(lengths.get(n / 2)).dividedBy(2);
         Span longest = gaming.stream().max(Comparator.comparing(Span::length)).orElse(null);
         long yearSeconds = Duration.between(yearStart, yearEnd).getSeconds();
         Map<Month, String> gameOfMonth = new EnumMap<>(Month.class);
         gameByMonth.forEach((month, perGame) -> gameOfMonth.put(month, top(perGame)));

         // voice
         long voiceTotal = 0;
         long alone = 0;
         int partyStarts = 0;
         Map<String, Long> byChannel = new HashMap<>();
         Set<LocalDate> voiceDays = new HashSet<>();
         List<Span> social = new ArrayList<>(); // my voice time with at least one other member in the channel
         Map<String, Long> overlap = new LinkedHashMap<>();
         memberIds.stream().filter(other -> !other.equals(id)).forEach(other -> overlap.put(other, 0L));
         for (Span v : voice) {
            long secs = v.length().getSeconds();
            voiceTotal += secs;
            byChannel.merge(v.label(), secs, Long::sum);
            slice(v.start(), v.end(), (hour, part) -> voiceDays.add(hour.toLocalDate()));

            List<Span> others = voiceByChannel.get(v.label()).stream()
                  .filter(o -> !o.userId().equals(id)).toList();
            List<Span> withOthers = coverage(v, others);
            social.addAll(withOthers);
            alone += secs - seconds(withOthers);
            for (Span o : others) {
               overlap.merge(o.userId(), seconds(coverage(v, List.of(o))), Long::sum);
            }
            boolean channelWasEmpty = others.stream()
                  .noneMatch(o -> !o.start().isAfter(v.start()) && o.end().isAfter(v.start()));
            boolean someoneJoined = others.stream()
                  .anyMatch(o -> o.start().isAfter(v.start()) && o.start().isBefore(v.end()));
            if (channelWasEmpty && someoneJoined) {
               partyStarts++;
            }
         }
         Span longestCall = voice.stream().max(Comparator.comparing(Span::length)).orElse(null);

         // crossover
         long gamingInVoice = 0;
         Map<String, Long> socialByGame = new HashMap<>();
         for (Span g : gaming) {
            long secs = seconds(coverage(g, social));
            gamingInVoice += secs;
            if (secs > 0) {
               socialByGame.merge(g.label(), secs, Long::sum);
            }
         }
         Map<String, Duration> overlapWith = new LinkedHashMap<>();
         overlap.forEach((other, secs) -> overlapWith.put(other, Duration.ofSeconds(secs)));

         return new MemberStats(id, name,
               Duration.ofSeconds(total),
               (double) total / yearSeconds,
               n,
               n == 0 ? Duration.ZERO : Duration.ofSeconds(total / n),
               median,
               byGame.size(),
               topGames(byGame, total),
               longest == null ? null : new Moment(longest.label(), longest.length(), day(longest.start())),
               longestStreak(byDay.keySet()),
               longestDrought(byDay.keySet()),
               top(byDay),
               top(byMonth),
               top(byHour),
               share(weekendAndNight[0], total),
               n == 0 ? null : gaming.get(0).label(),
               n == 0 ? null : gaming.get(n - 1).label(),
               gameOfMonth,
               Duration.ofSeconds(weekendAndNight[1]),
               Duration.ofSeconds(voiceTotal),
               voice.size(),
               voice.isEmpty() ? Duration.ZERO : Duration.ofSeconds(voiceTotal / voice.size()),
               top(byChannel),
               longestCall == null ? null
                     : new Moment(longestCall.label(), longestCall.length(), day(longestCall.start())),
               voiceDays.size(),
               share(alone, voiceTotal),
               share(gamingInVoice, total),
               top(socialByGame),
               partyStarts,
               overlapWith,
               new EnumMap<>(RankedStat.class));
      }
   }

   /** The parts of target that any of the spans cover, merged and in order. */
   private static List<Span> coverage(Span target, List<Span> spans) {
      List<Span> clipped = spans.stream()
            .filter(s -> s.start().isBefore(target.end()) && s.end().isAfter(target.start()))
            .map(s -> new Span(target.userId(), target.label(), max(s.start(), target.start()), min(s.end(), target.end())))
            .sorted(Comparator.comparing(Span::start))
            .toList();
      List<Span> merged = new ArrayList<>();
      for (Span s : clipped) {
         Span last = merged.isEmpty() ? null : merged.get(merged.size() - 1);
         if (last != null && !s.start().isAfter(last.end())) {
            merged.set(merged.size() - 1, new Span(last.userId(), last.label(), last.start(), max(last.end(), s.end())));
         } else {
            merged.add(s);
         }
      }
      return merged;
   }

   private static long seconds(List<Span> spans) {
      return spans.stream().mapToLong(s -> s.length().getSeconds()).sum();
   }

   private static double share(long part, long whole) {
      return whole == 0 ? 0 : (double) part / whole;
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
