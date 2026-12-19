package com.scavettapps.noisebean.wrapped;

import static com.scavettapps.noisebean.wrapped.WrappedCalculator.format;

import com.scavettapps.noisebean.wrapped.WrappedCalculator.GameTime;
import com.scavettapps.noisebean.wrapped.WrappedCalculator.MemberStats;
import com.scavettapps.noisebean.wrapped.WrappedCalculator.Moment;
import com.scavettapps.noisebean.wrapped.WrappedCalculator.RankedStat;
import com.scavettapps.noisebean.wrapped.WrappedCalculator.Result;
import com.scavettapps.noisebean.wrapped.WrappedCalculator.ServerStats;
import jakarta.annotation.Nonnull;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Month;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.InteractionHook;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import org.springframework.stereotype.Component;

@Component
public class WrappedSlashListener extends ListenerAdapter {

   private static final int COLOR = 0x1db954;
   private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d", Locale.US);
   private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("h a", Locale.US);

   private final WrappedService wrappedService;

   public WrappedSlashListener(WrappedService wrappedService) {
      this.wrappedService = wrappedService;
   }

   @Override
   public void onSlashCommandInteraction(@Nonnull SlashCommandInteractionEvent event) {
      if (!event.getName().equals("wrapped")) {
         return; // make sure we handle the right command
      }

      int year = event.getOption("year", ZonedDateTime.now(WrappedService.ZONE).getYear(), OptionMapping::getAsInt);
      User user = event.getOption("user", event.getUser(), OptionMapping::getAsUser);
      boolean server = "server".equals(event.getSubcommandName());

      event.deferReply().queue();
      InteractionHook hook = event.getHook();
      try {
         Result result = wrappedService.wrapped(year);
         if (server) {
            if (result.members().isEmpty() || result.server() == null) {
               hook.sendMessage("No Wrapped data for the server in " + year).queue();
            } else {
               hook.sendMessageEmbeds(serverEmbeds(result, year)).queue();
            }
         } else {
            MemberStats m = result.members().get(user.getId());
            if (m == null) {
               hook.sendMessage("No Wrapped data for " + user.getName() + " in " + year).queue();
            } else {
               hook.sendMessageEmbeds(memberEmbeds(result, m, year)).queue();
            }
         }
      } catch (RuntimeException ex) {
         hook.sendMessage("Couldn't build Wrapped for " + year + " :^(").queue();
         throw ex;
      }
   }

   private List<MessageEmbed> memberEmbeds(Result result, MemberStats m, int year) {
      List<String> gaming = new ArrayList<>();
      gaming.add("**Total:** " + format(m.gamingTotal()) + " (" + percent(m.shareOfYear()) + " of the year)");
      gaming.add("**Sessions:** " + m.gamingSessions() + " · avg " + format(m.averageSession())
            + " · median " + format(m.medianSession()));
      gaming.add("**Distinct games:** " + m.distinctGames());
      if (m.longestSession() != null) {
         gaming.add("**Longest session:** " + moment(m.longestSession()));
      }
      gaming.add("**Longest streak:** " + m.longestStreakDays() + " days · **longest break:** "
            + m.longestDroughtDays() + " days");
      if (m.busiestDay() != null) {
         gaming.add("**Busiest day:** " + m.busiestDay().format(DATE));
      }
      if (m.busiestMonth() != null) {
         gaming.add("**Busiest month:** " + month(m.busiestMonth()));
      }
      if (m.peakHour() != null) {
         gaming.add("**Peak hour:** " + LocalTime.of(m.peakHour(), 0).format(HOUR));
      }
      gaming.add("**Weekends:** " + percent(m.weekendShare()) + " of your gaming");
      gaming.add("**Night owl (midnight to 5am):** " + format(m.nightOwl()));
      if (m.firstGame() != null) {
         gaming.add("**First game:** " + m.firstGame());
      }
      if (m.lastGame() != null) {
         gaming.add("**Last game:** " + m.lastGame());
      }
      EmbedBuilder gamingEmbed = embed(name(result, m.userId()) + "'s " + year + " Wrapped: Gaming", gaming);
      field(gamingEmbed, "Top games", topGames(m.topGames()));
      field(gamingEmbed, "Game of the month", gameOfMonth(m.gameOfMonth()));

      List<String> voice = new ArrayList<>();
      voice.add("**Total:** " + format(m.voiceTotal()) + " over " + m.voiceDays() + " days");
      voice.add("**Calls:** " + m.voiceSessions() + " · avg " + format(m.averageCall()));
      if (m.topChannel() != null) {
         voice.add("**Favorite channel:** " + m.topChannel());
      }
      if (m.longestCall() != null) {
         voice.add("**Longest call:** " + moment(m.longestCall()));
      }
      voice.add("**Alone in voice:** " + percent(m.aloneShare()) + " of the time");
      voice.add("**Gaming with company:** " + percent(m.gamingInVoiceShare()) + " of your gaming");
      if (m.mostSocialGame() != null) {
         voice.add("**Most social game:** " + m.mostSocialGame());
      }
      voice.add("**Parties started:** " + m.partyStarts());

      List<String> ranks = new ArrayList<>();
      m.ranks().forEach((stat, rank) -> {
         String gap = rank.place() == 1 ? ""
               : " (" + (stat == RankedStat.DISTINCT_GAMES ? rank.gapToNext() + " games"
                     : format(Duration.ofSeconds(rank.gapToNext()))) + " behind)";
         ranks.add("**" + rankLabel(stat) + ":** #" + rank.place() + " of " + rank.of() + gap);
      });
      List<String> buddies = new ArrayList<>();
      m.overlapWith().entrySet().stream()
            .sorted(Map.Entry.<String, Duration>comparingByValue().reversed())
            .forEach(e -> buddies.add(name(result, e.getKey()) + ": " + format(e.getValue())));
      if (!buddies.isEmpty()) {
         ranks.add("**Best buddy:** " + buddies.get(0));
      }
      EmbedBuilder ranksEmbed = embed("Rankings & Buddies", ranks);
      field(ranksEmbed, "Time together in voice", buddies);

      return List.of(gamingEmbed.build(), embed("Voice", voice).build(), ranksEmbed.build());
   }

   private List<MessageEmbed> serverEmbeds(Result result, int year) {
      ServerStats s = result.server();
      List<String> gaming = new ArrayList<>();
      gaming.add("**Total:** " + format(s.gamingTotal()));
      gaming.add("**Distinct games:** " + s.distinctGames());
      if (s.busiestDay() != null) {
         gaming.add("**Busiest day:** " + s.busiestDay().format(DATE) + " (" + format(s.busiestDayTotal()) + ")");
      }
      EmbedBuilder gamingEmbed = embed("Server " + year + " Wrapped: Gaming", gaming);
      field(gamingEmbed, "Top games", topGames(s.topGames()));
      field(gamingEmbed, "Game of the month", gameOfMonth(s.gameOfMonth()));

      List<String> voice = new ArrayList<>();
      voice.add("**Total:** " + format(s.voiceTotal()));
      if (s.busiestChannel() != null) {
         voice.add("**Busiest channel:** " + s.busiestChannel());
      }
      voice.add("**Group nights:** " + s.groupNights());
      if (s.biggestGroupNight() != null) {
         voice.add("**Biggest group night:** " + s.biggestGroupNight().format(DATE) + " ("
               + format(s.biggestGroupNightLength()) + ")");
      }

      List<String> duoLines = new ArrayList<>();
      if (!s.duos().isEmpty()) {
         var best = s.duos().get(0);
         var rarest = s.duos().get(s.duos().size() - 1);
         duoLines.add("**Best duo:** " + best.nameA() + " & " + best.nameB() + " (" + format(best.together()) + ")");
         duoLines.add("**Rarest duo:** " + rarest.nameA() + " & " + rarest.nameB() + " (" + format(rarest.together()) + ")");
      }
      EmbedBuilder duosEmbed = embed("Duos & Awards", duoLines);
      field(duosEmbed, "Time together", s.duos().stream()
            .map(d -> d.nameA() + " & " + d.nameB() + ": " + format(d.together())).toList());
      field(duosEmbed, "Awards", s.awards().stream()
            .map(a -> "**" + a.title() + ":** " + String.join(", ", a.winners()) + " (" + a.detail() + ")").toList());

      return List.of(gamingEmbed.build(), embed("Voice", voice).build(), duosEmbed.build());
   }

   private static EmbedBuilder embed(String title, List<String> lines) {
      return new EmbedBuilder()
            .setTitle(title)
            .setDescription(cap(String.join("\n", lines), MessageEmbed.DESCRIPTION_MAX_LENGTH))
            .setColor(COLOR);
   }

   private static void field(EmbedBuilder embed, String name, List<String> lines) {
      if (!lines.isEmpty()) {
         embed.addField(name, cap(String.join("\n", lines), MessageEmbed.VALUE_MAX_LENGTH), false);
      }
   }

   private static String cap(String s, int max) {
      return s.length() <= max ? s : s.substring(0, max - 1) + "…";
   }

   private static List<String> topGames(List<GameTime> games) {
      List<String> lines = new ArrayList<>();
      for (int i = 0; i < games.size(); i++) {
         GameTime g = games.get(i);
         lines.add((i + 1) + ". **" + g.game() + "** " + format(g.time()) + " (" + percent(g.share()) + ")");
      }
      return lines;
   }

   private static List<String> gameOfMonth(Map<Month, String> byMonth) {
      return byMonth.entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
            .map(e -> e.getKey().getDisplayName(TextStyle.SHORT, Locale.US) + ": " + e.getValue())
            .toList();
   }

   private static String moment(Moment m) {
      return m.label() + ", " + format(m.length()) + " on " + m.date().format(DATE);
   }

   private static String month(Month m) {
      return m.getDisplayName(TextStyle.FULL, Locale.US);
   }

   private static String percent(double share) {
      return Math.round(share * 100) + "%";
   }

   private static String rankLabel(RankedStat stat) {
      return switch (stat) {
         case GAMING_HOURS -> "Gaming hours";
         case VOICE_HOURS -> "Voice hours";
         case LONGEST_SESSION -> "Longest session";
         case DISTINCT_GAMES -> "Distinct games";
      };
   }

   private static String name(Result result, String userId) {
      MemberStats other = result.members().get(userId);
      return other == null || other.name() == null ? userId : other.name();
   }
}
