package com.scavettapps.noisebean.commands;

import org.slf4j.LoggerFactory;
import org.springframework.boot.logging.LogLevel;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.stereotype.Component;
import com.scavettapps.noisebean.core.MessageSender;
import ch.qos.logback.classic.Logger;
import lombok.extern.slf4j.Slf4j;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import ch.qos.logback.classic.Level;

@Command(name = "log-level", description = "Set the log level of the bot")
@Slf4j
@Component
public class LogCommand extends AbstractCommand {

   public static final String TRACE = "TRACE";
   public static final String DEBUG = "DEBUG";
   public static final String INFO = "INFO";

   @Override
   public void executeCommand(String[] args, MessageReceivedEvent event, MessageSender chat) {

      MessageChannel channel = event.getChannel();

      StringBuilder builder = new StringBuilder();
      for (int i = 0; i < args.length; i++) {
         builder.append(args[i]);
         builder.append(" ");
      }

      var levelString = builder.toString().trim().toUpperCase();
      Level level;
      // map it to a real value
      switch (levelString) {
         case TRACE:
            level = Level.TRACE;
            break;
         case DEBUG:
            level = Level.DEBUG;
            break;
         case INFO:
            level = Level.INFO;
            break;
         case "WARN":
            level = Level.WARN;
            break;
         case "ERROR":
            level = Level.ERROR;
            break;
         case "OFF":
            level = Level.OFF;
            break;
         default:
            channel.sendMessage("Unable to match a valid log level to: " + levelString).complete();
            return;
      }

      Logger root = (Logger)LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
      root.setLevel(level);

      // LoggingSystem system = LoggingSystem.get(LogCommand.class.getClassLoader());
      // system.setLogLevel(null, level);

      log.trace("trace");
      log.debug("debug");
      log.info("info");
      log.warn("warn");
      log.error("error");

      channel.sendMessage("successfully set the log level to: " + levelString).complete();
   }

   @Override
   public boolean allowsPrivate() {
      return true;
   }

}
