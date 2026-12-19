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
import java.util.Arrays;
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
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;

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
      rank(members.values(), RankedStat.GAMING_HOURS, m -> m.gamingTotal().getSeconds());
      rank(members.values(), RankedStat.VOICE_HOURS, m -> m.voiceTotal().getSeconds());
      rank(members.values(), RankedStat.LONGEST_SESSION,
            m -> m.longestSession() == null ? 0 : m.longestSession().length().getSeconds());
      rank(members.values(), RankedStat.DISTINCT_GAMES, MemberStats::distinctGames);

      List<Span> allGames = gameSpans.values().stream().flatMap(List::stream).toList();
      List<Span> allVoice = voiceSpans.values().stream().flatMap(List::stream).toList();
      return new Result(members, serverStats(calc, members, allGames, allVoice, voiceByChannel));
   }

   /** Fills each member's (mutable) ranks map. Ties share a place; the next place skips ahead. */
   private static void rank(Collection<MemberStats> members, RankedStat stat, ToLongFunction<MemberStats> value) {
      for (MemberStats m : members) {
         long mine = value.applyAsLong(m);
         long[] above = members.stream().mapToLong(value).filter(v -> v > mine).toArray();
         long gap = Arrays.stream(above).min().orElse(mine) - mine;
         m.ranks().put(stat, new Rank(above.length + 1, members.size(), gap));
      }
   }

   private record AwardRule(String title, ToDoubleFunction<MemberStats> value, Function<MemberStats, String> detail) {
   }

   private static final List<AwardRule> AWARDS = List.of(
         new AwardRule("🎮 Most Hours", m -> m.gamingTotal().getSeconds(), m -> format(m.gamingTotal())),
         new AwardRule("🎙️ Most Voice", m -> m.voiceTotal().getSeconds(), m -> format(m.voiceTotal())),
         new AwardRule("🦉 Night Owl", m -> m.nightOwl().getSeconds(),
               m -> format(m.nightOwl()) + " between midnight and 5am"),
         new AwardRule("🏃 Marathoner", m -> m.longestSession() == null ? 0 : m.longestSession().length().getSeconds(),
               m -> format(m.longestSession().length()) + " of " + m.longestSession().label()),
         new AwardRule("🧭 Explorer", MemberStats::distinctGames, m -> m.distinctGames() + " games"),
         new AwardRule("💍 Most Loyal", m -> m.topGames().isEmpty() ? 0 : m.topGames().get(0).share(),
               m -> percent(m.topGames().get(0).share()) + " " + m.topGames().get(0).game()),
         new AwardRule("🎉 Party Starter", MemberStats::partyStarts, m -> m.partyStarts() + " parties started"),
         new AwardRule("🤝 Social Butterfly", MemberStats::gamingInVoiceShare,
               m -> percent(m.gamingInVoiceShare()) + " of gaming in voice"));

   public static String percent(double share) {
      return Math.round(share * 100) + "%";
   }

   private static List<Award> awards(Collection<MemberStats> members) {
      List<Award> awards = new ArrayList<>();
      for (AwardRule rule : AWARDS) {
         double best = members.stream().mapToDouble(rule.value()).max().orElse(0);
         if (best <= 0) {
            continue; // nobody earned it
         }
         List<MemberStats> winners = members.stream().filter(m -> rule.value().applyAsDouble(m) == best).toList();
         awards.add(new Award(rule.title(), winners.stream().map(MemberStats::name).toList(),
               winners.stream().map(rule.detail()).distinct().collect(Collectors.joining(" · "))));
      }
      return awards;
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
            others.stream().collect(Collectors.groupingBy(Span::userId)).forEach(
                  (other, theirs) -> overlap.merge(other, seconds(coverage(v, theirs)), Long::sum));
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

   private static ServerStats serverStats(Calc calc, Map<String, MemberStats> members, List<Span> games,
         List<Span> voice, Map<String, List<Span>> voiceByChannel) {
      long gamingTotal = 0;
      Map<String, Long> byGame = new HashMap<>();
      Map<LocalDate, Long> byDay = new HashMap<>();
      Map<Month, Map<String, Long>> gameByMonth = new EnumMap<>(Month.class);
      for (Span s : games) {
         gamingTotal += s.length().getSeconds();
         byGame.merge(s.label(), s.length().getSeconds(), Long::sum);
         calc.slice(s.start(), s.end(), (hour, part) -> {
            byDay.merge(hour.toLocalDate(), part, Long::sum);
            gameByMonth.computeIfAbsent(hour.getMonth(), m -> new HashMap<>()).merge(s.label(), part, Long::sum);
         });
      }
      Map<Month, String> gameOfMonth = new EnumMap<>(Month.class);
      gameByMonth.forEach((month, perGame) -> gameOfMonth.put(month, top(perGame)));
      LocalDate busiestDay = top(byDay);

      Map<String, Long> byChannel = new HashMap<>();
      voice.forEach(s -> byChannel.merge(s.label(), s.length().getSeconds(), Long::sum));

      // Group nights: every member with data in one channel at the same time
      Map<LocalDate, Long> together = new HashMap<>();
      if (members.size() >= 2) {
         Span year = new Span("", "", calc.yearStart(), calc.yearEnd());
         voiceByChannel.values().forEach(spans -> {
            List<Span> all = null;
            for (String id : members.keySet()) {
               List<Span> mine = coverage(year, spans.stream().filter(s -> s.userId().equals(id)).toList());
               all = all == null ? mine : intersect(all, mine);
            }
            all.forEach(s -> calc.slice(s.start(), s.end(),
                  (hour, part) -> together.merge(hour.toLocalDate(), part, Long::sum)));
         });
      }
      LocalDate biggestNight = top(together);

      List<MemberStats> list = new ArrayList<>(members.values());
      List<Duo> duos = new ArrayList<>();
      for (int i = 0; i < list.size(); i++) {
         for (int j = i + 1; j < list.size(); j++) {
            duos.add(new Duo(list.get(i).name(), list.get(j).name(),
                  list.get(i).overlapWith().get(list.get(j).userId())));
         }
      }
      duos.sort(Comparator.comparing(Duo::together).reversed()); // stable, so ties keep member order

      return new ServerStats(
            Duration.ofSeconds(gamingTotal),
            byGame.size(),
            topGames(byGame, gamingTotal),
            gameOfMonth,
            busiestDay,
            busiestDay == null ? null : Duration.ofSeconds(byDay.get(busiestDay)),
            Duration.ofSeconds(byChannel.values().stream().mapToLong(Long::longValue).sum()),
            top(byChannel),
            together.size(),
            biggestNight,
            biggestNight == null ? null : Duration.ofSeconds(together.get(biggestNight)),
            duos,
            awards(members.values()));
   }

   /** Overlap of two merged, sorted span lists. */
   private static List<Span> intersect(List<Span> a, List<Span> b) {
      List<Span> out = new ArrayList<>();
      int i = 0;
      int j = 0;
      while (i < a.size() && j < b.size()) {
         Instant start = max(a.get(i).start(), b.get(j).start());
         Instant end = min(a.get(i).end(), b.get(j).end());
         if (end.isAfter(start)) {
            out.add(new Span("", "", start, end));
         }
         if (a.get(i).end().isBefore(b.get(j).end())) {
            i++;
         } else {
            j++;
         }
      }
      return out;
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

   /**
    * members is keyed by NoiseBean user id and holds everyone with at least one session in the year. server is
    * never null; with no data its totals are zero and its lists empty.
    */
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
    * topChannel, longestCall, mostSocialGame) are null when the member has no game or voice data. name is never
    * null. overlapWith is keyed by the other member's user id. gameOfMonth and ranks iterate in calendar and enum
    * order.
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
