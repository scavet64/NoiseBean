package com.scavettapps.noisebean.sounds;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import jakarta.annotation.Nonnull;
import org.springframework.stereotype.Component;
import com.google.common.collect.Lists;
import com.scavettapps.noisebean.music.NoiseBeanAudioService;
import lombok.extern.log4j.Log4j2;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;

@Component
@Log4j2
public class SoundFileSlashListener extends ListenerAdapter {

   public static final String PLAYTIME_SINCE_FROM_OPTION = "from";
   public static final String PLAYTIME_SINCE_TO_OPTION = "to";

   private static final String ALL_PLAYTIME_TITLE_FORMAT = "All Playtimes for @%s";
   private static final String PLAYTIME_SINCE_TITLE_FORMAT = "Playtimes for %s since %s";
   private static final String PLAYTIME_BETWEEN_TITLE_FORMAT = "Playtimes for %s between %s and %s";

   private static final String NEXT_BUTTON_NAME = "next";
   private static final String PREVIOUS_BUTTON_NAME = "previous";
   private final String paginationFooterRegex = "Page (\\d)\\/\\d";
   private final Pattern paginationPattern = Pattern.compile(paginationFooterRegex);

   private final String allPlaytimesTitleRegex = "All Playtimes for @(.*)";
   private final Pattern allPlaytimesTitleRegexPattern = Pattern.compile(allPlaytimesTitleRegex);

   private final String playtimesSinceTitleRegex = "Playtimes for (.*) since (.*)";
   private final Pattern playtimesSinceTitleRegexPattern = Pattern.compile(playtimesSinceTitleRegex);

   private final String playtimesBetweenTitleRegex = "Playtimes for (.*) between (.*) and (.*)";
   private final Pattern playtimesBetweenTitleRegexPattern = Pattern.compile(playtimesBetweenTitleRegex);

   private final DateTimeFormatter datetimeFormatter = new DateTimeFormatterBuilder()
         .appendPattern("M/d/yyyy")
         .parseDefaulting(ChronoField.NANO_OF_DAY, 0)
         .toFormatter()
         .withZone(ZoneOffset.UTC);

   private final NoiseBeanAudioService noiseBeanAudioService;
   private final SoundFileService soundFileService;

   public SoundFileSlashListener(
      SoundFileService soundFileService,
      NoiseBeanAudioService noiseBeanAudioService) {
      this.soundFileService = soundFileService;
      this.noiseBeanAudioService = noiseBeanAudioService;
   }

   @Override
   public void onSlashCommandInteraction(@Nonnull SlashCommandInteractionEvent event) {
      if (!event.getName().equals("soundboard")) {
         return; // make sure we handle the right command
      }

      var sounds = this.soundFileService.getAllSoundFiles();

      StringBuilder strB = new StringBuilder();

      for (SoundFile sf : sounds) {
         strB.append(sf.getSoundFileName());
         strB.append("\n");
      }
      
      // Build the embed
      EmbedBuilder msg = new EmbedBuilder();
      msg.setTitle("Sounds :O");
      // msg.setDescription(buildPlaytimeString(playtimesToDisplay));
      //msg.setFooter("Page " + newPageNumber + "/" + totalPages);
      msg.setColor(0x33cc33);
      var embed = msg.build();

      //var embed = buildPlaytimeEmbed(titleString, pageToUse, 1, partitionedPlaytimes.size());
      //var buttons = buildPageableButtons(1, partitionedPlaytimes.size());

      var allSounds = new ArrayList<SoundFile>(soundFileService.getAllSoundFiles());
      int rowLimit = 5;
      int buttonLimit = 5;
      List<List<SoundFile>> rowSounds = new ArrayList<>();

      for (int i = 0; i < allSounds.size() && i < rowLimit * 5; i += rowLimit) {
         int end = Math.min(allSounds.size(), i + rowLimit);
         List<SoundFile> chunk = allSounds.subList(i, end);
         rowSounds.add(chunk);
      }

      var replyAction = event.replyEmbeds(embed).setEphemeral(false);

      // go through the chunks and create a new button
      for(var soundChunk: rowSounds){
         var buttons = new ArrayList<Button>();
         for(var sound: soundChunk){
            buttons.add(Button.primary(sound.getSoundFileName(), sound.getSoundFileName()));
         }
         replyAction.addComponents(ActionRow.of(buttons));
      }

      replyAction.queue();
   }

   private boolean isButtonPageAction(String buttonId) {
      return buttonId.equalsIgnoreCase(NEXT_BUTTON_NAME)
            || buttonId.equalsIgnoreCase(PREVIOUS_BUTTON_NAME);
   }

   @Override
   public void onButtonInteraction(@Nonnull ButtonInteractionEvent e) {

      var buttonId = e.getComponentId();
      // if (!isButtonPageAction(buttonId)) {
      //    return;
      // }

      try {
         var soundFile = this.soundFileService.getSoundFile(e.getComponentId());

         var path = soundFile.getFilePath().replace("C:\\Users\\Vincent\\Desktop\\Noisebeans\\.\\AudioFiles", "C:\\Users\\vstro\\Code\\Bots\\NoiseBean\\data\\AudioFiles");
      
         this.noiseBeanAudioService.playSound(path, e.getGuild(), e.getMember());
         e.deferEdit().queue();

      } catch (SoundFileNotFoundException ex) {
         log.warn("Sound file [{}] did not exist", e.getComponentId());
      }

      // // Check to see what command is being used here to determine the page that should be retrieved.
      // // TODO: This feels extremely hacky, there has to be a better way to determine where the event was
      // // triggered
      // var embeddedTitle = e.getMessage().getEmbeds().get(0).getTitle();
      // List<GamePlayTime> playtimes;
      // if (embeddedTitle.matches(playtimesSinceTitleRegex)) {
      //    // playtimes Since
      //    final Matcher matcher = playtimesSinceTitleRegexPattern.matcher(embeddedTitle);
      //    matcher.matches();
      //    var extractedUsername = matcher.group(1);
      //    var extractedDateString = matcher.group(2);

      //    var user = lookupUser(e.getGuild(), extractedUsername);

      //    Instant since = datetimeFormatter.parse(extractedDateString, Instant::from);
      //    playtimes = this.gameSessionService.getPlayTimeList(user.getId(), since);
      // } else if (embeddedTitle.matches(playtimesBetweenTitleRegex)) {
      //    // playtimes between
      //    final Matcher matcher = playtimesBetweenTitleRegexPattern.matcher(embeddedTitle);
      //    matcher.matches();
      //    var extractedUsername = matcher.group(1);
      //    var extractedFromDateString = matcher.group(2);
      //    var extractedToDateString = matcher.group(3);

      //    var user = lookupUser(e.getGuild(), extractedUsername);

      //    Instant from = datetimeFormatter.parse(extractedFromDateString, Instant::from);
      //    Instant to = datetimeFormatter.parse(extractedToDateString, Instant::from);
      //    playtimes = this.gameSessionService.getPlayTimeList(user.getId(), from, to);
      // } else if (embeddedTitle.matches(allPlaytimesTitleRegex)) {
      //    // all playtimes
      //    final Matcher matcher = allPlaytimesTitleRegexPattern.matcher(embeddedTitle);
      //    matcher.matches();
      //    var extractedUsername = matcher.group(1);

      //    var user = lookupUser(e.getGuild(), extractedUsername);

      //    playtimes = this.gameSessionService.getPlayTimeList(user.getId());
      // } else {
      //    throw new RuntimeException("Could not determine the lookup function");
      // }

      // var partitionedPlaytimes = Lists.partition(playtimes, 25);

      // final Matcher matcher = paginationPattern.matcher(e.getMessage().getEmbeds().get(0).getFooter().getText());
      // matcher.matches();
      // int currentPageNumber = Integer.parseInt(matcher.group(1));

      // int newPageNumber;
      // List<GamePlayTime> playtimesToDisplay;
      // switch (e.getComponentId()) {
      //    case NEXT_BUTTON_NAME:
      //       newPageNumber = currentPageNumber + 1;
      //       playtimesToDisplay = partitionedPlaytimes.get(newPageNumber - 1);
      //       break;
      //    case PREVIOUS_BUTTON_NAME:
      //       newPageNumber = currentPageNumber - 1;
      //       playtimesToDisplay = partitionedPlaytimes.get(newPageNumber - 1);
      //       break;
      //    default:
      //       throw new RuntimeException("Unknown button name!");
      // }

      // var embed = buildPlaytimeEmbed(embeddedTitle, playtimesToDisplay, newPageNumber, partitionedPlaytimes.size());
      // var buttons = buildPageableButtons(newPageNumber, partitionedPlaytimes.size());

      // e.getInteraction().getMessage().editMessageEmbeds(embed).setComponents(ActionRow.of(buttons)).queue();
      // e.deferEdit().queue();
   }

   private User lookupUser(Guild guild, String userName) {
      var members = guild.getMembersByName(userName, true);
      return members.get(0).getUser();
   }

   private List<Button> buildPageableButtons(int currentPage, int totalPages) {
      List<Button> buttons = new ArrayList<Button>();
      if (totalPages > 1) {
         // we need buttons
         if (currentPage == 1) {
            // we are at the start, don't need the previous button
            buttons.add(Button.primary(PREVIOUS_BUTTON_NAME, Emoji.fromUnicode("⏪")).asDisabled());
            buttons.add(Button.primary(NEXT_BUTTON_NAME, Emoji.fromUnicode("⏩")));
         } else if (currentPage == totalPages) {
            // on the last page, don't need next button
            buttons.add(Button.primary(PREVIOUS_BUTTON_NAME, Emoji.fromUnicode("⏪")));
            buttons.add(Button.primary(NEXT_BUTTON_NAME, Emoji.fromUnicode("⏩")).asDisabled());
         } else {
            // need both
            buttons.add(Button.primary(PREVIOUS_BUTTON_NAME, Emoji.fromUnicode("⏪")));
            buttons.add(Button.primary(NEXT_BUTTON_NAME, Emoji.fromUnicode("⏩")));
         }
      } else {
         buttons.add(Button.primary(PREVIOUS_BUTTON_NAME, Emoji.fromUnicode("⏪")).asDisabled());
         buttons.add(Button.primary(NEXT_BUTTON_NAME, Emoji.fromUnicode("⏩")).asDisabled());
      }
      return buttons;
   }
}
