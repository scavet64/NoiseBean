package com.scavettapps.noisebean.gametime;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoField;
import java.util.ArrayList;
import java.util.List;
import jakarta.annotation.Nonnull;
import org.springframework.stereotype.Component;
import java.util.stream.IntStream;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;

@Component
public class PlayTimeSlashListener extends ListenerAdapter {

   public static final String PLAYTIME_SINCE_FROM_OPTION = "from";
   public static final String PLAYTIME_SINCE_TO_OPTION = "to";

   private static final String ALL_PLAYTIME_TITLE_FORMAT = "All Playtimes for @%s";
   private static final String PLAYTIME_SINCE_TITLE_FORMAT = "Playtimes for %s since %s";
   private static final String PLAYTIME_BETWEEN_TITLE_FORMAT = "Playtimes for %s between %s and %s";

   private static final int PAGE_SIZE = 25;

   /**
    * Page buttons carry everything needed to rebuild the list:
    * playtime-page:{page}:{userId}:{fromEpochSecond}:{toEpochSecond}, with from/to empty when unset.
    */
   private static final String PAGE_BUTTON_PREFIX = "playtime-page:";

   // Button IDs used before the state was stored in the ID. Old messages may still have them.
   private static final String LEGACY_NEXT_BUTTON_NAME = "next";
   private static final String LEGACY_PREVIOUS_BUTTON_NAME = "previous";

   private final DateTimeFormatter datetimeFormatter = new DateTimeFormatterBuilder()
         .appendPattern("M/d/yyyy")
         .parseDefaulting(ChronoField.NANO_OF_DAY, 0)
         .toFormatter()
         .withZone(ZoneOffset.UTC);

   private final GameSessionService gameSessionService;

   public PlayTimeSlashListener(
         GameSessionService gameSessionService) {
      this.gameSessionService = gameSessionService;
   }

   @Override
   public void onSlashCommandInteraction(@Nonnull SlashCommandInteractionEvent event) {
      if (!event.getName().equals("playtime")) {
         return; // make sure we handle the right command
      }

      var subcommand = event.getSubcommandName();
      User userToLookup;
      if (event.getOption("user") != null) {
         userToLookup = event.getOption("user").getAsUser();
      } else {
         userToLookup = event.getUser();
      }
      switch (subcommand) {
         case "all":
            processGetAllPlaytimes(event, userToLookup);
            break;
         case "since":
            String from = event.getOption(PLAYTIME_SINCE_FROM_OPTION).getAsString();
            String to = null;
            if (event.getOption(PLAYTIME_SINCE_TO_OPTION) != null) {
               to = event.getOption(PLAYTIME_SINCE_TO_OPTION).getAsString();
            }
            processGetPlaytimesSinceDate(event, userToLookup, from, to);
            break;
         default:
            break;
      }
   }

   private void processGetAllPlaytimes(SlashCommandInteractionEvent event, User user) {
      var titleString = String.format(ALL_PLAYTIME_TITLE_FORMAT, user.getName());
      replyWithFirstPage(event, titleString, new PageState(1, user.getId(), null, null));
   }

   /**
    * Process the subcommand for getting playtimes since a date
    *
    * @param event The event to be processed
    * @param user The user making the action
    * @param sinceString The date since
    */
   private void processGetPlaytimesSinceDate(SlashCommandInteractionEvent event, User user, @Nonnull String sinceString, String toString) {
      Instant since;
      Instant to = null;
      try {
         since = datetimeFormatter.parse(sinceString, Instant::from);
         if (toString != null) {
            to = datetimeFormatter.parse(toString, Instant::from);
         }
      } catch (DateTimeParseException ex) {
         event.reply("Couldn't read that date. Use M/d/yyyy, like 1/31/2026").setEphemeral(true).queue();
         return;
      }

      String title;
      if (to != null) {
         title = String.format(PLAYTIME_BETWEEN_TITLE_FORMAT, user.getName(), sinceString, toString);
      } else {
         title = String.format(PLAYTIME_SINCE_TITLE_FORMAT, user.getName(), sinceString);
      }

      replyWithFirstPage(event, title, new PageState(1, user.getId(), since, to));
   }

   private void replyWithFirstPage(SlashCommandInteractionEvent event, String title, PageState state) {
      var partitionedPlaytimes = partition(lookupPlaytimes(state), PAGE_SIZE);
      if (partitionedPlaytimes.isEmpty()) {
         event.reply("You didn't play anything :^O").queue();
         return;
      }

      var embed = buildPlaytimeEmbed(title, partitionedPlaytimes.get(0), 1, partitionedPlaytimes.size());
      var buttons = buildPageableButtons(state, partitionedPlaytimes.size());
      event.replyEmbeds(embed)
            .setEphemeral(false)
            .addComponents(ActionRow.of(buttons))
            .queue();
   }

   private static <T> List<List<T>> partition(List<T> list, int size) {
      return IntStream.range(0, (list.size() + size - 1) / size)
            .mapToObj(i -> list.subList(i * size, Math.min(list.size(), (i + 1) * size)))
            .toList();
   }

   private List<GamePlayTime> lookupPlaytimes(PageState state) {
      if (state.from() == null) {
         return this.gameSessionService.getPlayTimeList(state.userId());
      } else if (state.to() == null) {
         return this.gameSessionService.getPlayTimeList(state.userId(), state.from());
      } else {
         return this.gameSessionService.getPlayTimeList(state.userId(), state.from(), state.to());
      }
   }

   @Override
   public void onButtonInteraction(@Nonnull ButtonInteractionEvent e) {
      var buttonId = e.getComponentId();

      if (buttonId.equals(LEGACY_NEXT_BUTTON_NAME) || buttonId.equals(LEGACY_PREVIOUS_BUTTON_NAME)) {
         e.reply("This list is too old to page through. Run /playtime again!").setEphemeral(true).queue();
         return;
      }
      if (!buttonId.startsWith(PAGE_BUTTON_PREFIX)) {
         return;
      }

      var state = PageState.fromButtonId(buttonId);
      var partitionedPlaytimes = partition(lookupPlaytimes(state), PAGE_SIZE);
      if (partitionedPlaytimes.isEmpty()) {
         e.reply("You didn't play anything :^O").setEphemeral(true).queue();
         return;
      }

      // Clamp in case the number of pages changed since the message was sent
      int page = Math.max(1, Math.min(state.page(), partitionedPlaytimes.size()));
      state = new PageState(page, state.userId(), state.from(), state.to());

      // Reuse the existing title since it already describes the user and dates
      var title = e.getMessage().getEmbeds().get(0).getTitle();
      var embed = buildPlaytimeEmbed(title, partitionedPlaytimes.get(page - 1), page, partitionedPlaytimes.size());
      var buttons = buildPageableButtons(state, partitionedPlaytimes.size());
      e.editMessageEmbeds(embed).setComponents(ActionRow.of(buttons)).queue();
   }

   private MessageEmbed buildPlaytimeEmbed(String title, List<GamePlayTime> playtimesToDisplay, int newPageNumber, int totalPages) {
      EmbedBuilder msg = new EmbedBuilder();
      msg.setTitle(title);
      msg.setDescription(buildPlaytimeString(playtimesToDisplay));
      msg.setFooter("Page " + newPageNumber + "/" + totalPages);
      msg.setColor(0x33cc33);
      return msg.build();
   }

   private List<Button> buildPageableButtons(PageState current, int totalPages) {
      // The two IDs always differ (page - 1 vs page + 1), which Discord requires within a message
      var previous = Button.primary(current.withPage(current.page() - 1).toButtonId(), Emoji.fromUnicode("⏪"));
      var next = Button.primary(current.withPage(current.page() + 1).toButtonId(), Emoji.fromUnicode("⏩"));

      List<Button> buttons = new ArrayList<Button>();
      buttons.add(current.page() <= 1 ? previous.asDisabled() : previous);
      buttons.add(current.page() >= totalPages ? next.asDisabled() : next);
      return buttons;
   }

   private String buildPlaytimeString(List<GamePlayTime> playtimes) {
      StringBuilder sb = new StringBuilder();
      for (GamePlayTime gamePlayTime : playtimes) {
         String timeString = gamePlayTime.getPlayTimeString();
         sb.append(String.format("**%s** for %s\n", gamePlayTime.getGameName(), timeString));
      }
      return sb.toString();
   }

   private record PageState(int page, String userId, Instant from, Instant to) {

      PageState withPage(int newPage) {
         return new PageState(newPage, userId, from, to);
      }

      String toButtonId() {
         return PAGE_BUTTON_PREFIX + page + ":" + userId + ":" + epochOrEmpty(from) + ":" + epochOrEmpty(to);
      }

      static PageState fromButtonId(String buttonId) {
         String[] parts = buttonId.substring(PAGE_BUTTON_PREFIX.length()).split(":", -1);
         return new PageState(
               Integer.parseInt(parts[0]),
               parts[1],
               parts[2].isEmpty() ? null : Instant.ofEpochSecond(Long.parseLong(parts[2])),
               parts[3].isEmpty() ? null : Instant.ofEpochSecond(Long.parseLong(parts[3])));
      }

      private static String epochOrEmpty(Instant instant) {
         return instant == null ? "" : String.valueOf(instant.getEpochSecond());
      }
   }
}
