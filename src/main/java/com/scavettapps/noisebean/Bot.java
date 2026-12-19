/**
 * Copyright 2020 - Vincent Scavetta - All Rights Reserved
 */
package com.scavettapps.noisebean;

import club.minnced.discord.jdave.interop.JDaveSessionFactory;
import com.scavettapps.noisebean.core.ConfigurationException;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Properties;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import net.dv8tion.jda.api.utils.cache.CacheFlag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.audio.AudioModuleConfig;
import net.dv8tion.jda.api.entities.Activity;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.requests.GatewayIntent;
import org.springframework.core.annotation.Order;

/**
 *
 * @author vstro
 */
@Service
@Order(0)
public class Bot {

   private static final String COULD_NOT_FIND_APPLICATION_SECRETS_FILE = "Could not find application.secrets file";

   @Autowired
   private List<? extends ListenerAdapter> list;

   private JDA bot;
   private Logger logger = LoggerFactory.getLogger(this.getClass());

   @PostConstruct
   public void runBot() throws Exception {

      JDABuilder builder = JDABuilder.createDefault(loadApiKey())
            .enableIntents(
                  GatewayIntent.MESSAGE_CONTENT,
                  GatewayIntent.GUILD_MEMBERS,
                  GatewayIntent.GUILD_PRESENCES,
                  GatewayIntent.GUILD_VOICE_STATES,
                  GatewayIntent.GUILD_MESSAGES
            );

      registerCommands(builder);

      // Enable the bulk delete event
      builder.setBulkDeleteSplittingEnabled(false);
      builder.setActivity(Activity.listening("Cozy Music"));
      builder.enableCache(CacheFlag.ACTIVITY);
      // Discord requires DAVE (E2EE) for voice connections
      builder.setAudioModuleConfig(new AudioModuleConfig()
            .withDaveSessionFactory(new JDaveSessionFactory()));

      bot = builder.build();
      bot.updateCommands().addCommands(
            Commands.slash("soundboard", "Soundboard :O"),
            Commands.slash("ping", "Calculate ping of the bot!"),
            Commands.slash("playtime", "See how much time you've wasted!")
                  .addSubcommands(new SubcommandData("all", "See all the time you've wasted!")
                        .addOption(OptionType.USER, "user", "The user to look up. Defaults to the user taking action if one is not provided", false))
                  .addSubcommands(new SubcommandData("since", "See the time you've wasted since a particular time!")
                        .addOption(OptionType.STRING, "from", "Get playtimes from this date. Formatted like: M/d/yyyy", true)
                        .addOption(OptionType.STRING, "to", "Get playtimes until this date. Formatted like: M/d/yyyy", false)
                        .addOption(OptionType.USER, "user", "The user to look up. Defaults to the user taking action if one is not provided", false)),
            Commands.slash("wrapped", "Your year in review!")
                  .addSubcommands(new SubcommandData("me", "See a member's year in review")
                        .addOption(OptionType.USER, "user", "The user to look up. Defaults to you", false)
                        .addOptions(yearOption()))
                  .addSubcommands(new SubcommandData("server", "See the whole server's year in review")
                        .addOptions(yearOption())))
            .queue();
   }

   private static OptionData yearOption() {
      return new OptionData(OptionType.INTEGER, "year", "The year to look back on. Defaults to this year", false)
            .setRequiredRange(2000, 3000);
   }

   @PreDestroy
   public void shutdownBot() {
      bot.shutdownNow();
   }

   private String loadApiKey() throws ConfigurationException {
      Properties prop = new Properties();
      try (InputStream input = Bot.class.getClassLoader().getResourceAsStream("application.secrets")) {
         if (input == null) {
            System.err.println(COULD_NOT_FIND_APPLICATION_SECRETS_FILE);
            throw new ConfigurationException(COULD_NOT_FIND_APPLICATION_SECRETS_FILE);
         }
         prop.load(input);
      } catch (IOException ex) {
         ex.printStackTrace();
      }

      var key = prop.getProperty("apikey");
      if (key == null) {
         key = System.getenv().get("APIKEY");
      }
      return key;
   }

   public void registerCommands(JDABuilder builder) throws ConfigurationException {
      for (ListenerAdapter command : list) {
         logger.info("Registering Command: " + command.getClass().getSimpleName());
         builder.addEventListeners(command);
      }
   }
}
