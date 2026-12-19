# NoiseBean Wrapped

## Problem Statement

NoiseBean has been quietly recording every game session and voice session for the four people in the server, but the only way to see any of it is `/playtime`, which shows a flat list of games and hours for one person. There's no way to look back on the year as a whole: who played the most, what everyone was obsessed with, who spent the most time together in voice, or how the group's habits compare. The data is there, but nobody gets a fun, shareable end-of-year recap from it.

## Solution

A `/wrapped` slash command with two subcommands:

- `/wrapped me [user] [year]` posts one person's year in review: gaming stats, voice stats, and how they rank against the other members, including their best voice buddy.
- `/wrapped server [year]` posts the whole server's year in review: combined totals, the server's top games, group nights, a table of every duo's time together, and awards for each member.

Both reply publicly in the channel as a single message of a few embeds, so everyone can see and react to them. Anyone can look up anyone's Wrapped. The year defaults to the current year.

## User Stories

1. As a member, I want to run `/wrapped me`, so that I can see my own year in review.
2. As a member, I want to pass another member to `/wrapped me`, so that I can see (and roast) their year.
3. As a member, I want to pass a year, so that I can look back at a previous year if data exists for it.
4. As a member, I want the year to default to the current year, so that I don't have to type it.
5. As a member, I want to see my total gaming hours, so that I know how much time I spent gaming.
6. As a member, I want my gaming time shown as a percentage of the year, so that the number feels tangible.
7. As a member, I want to see my number of gaming sessions, so that I know how often I played.
8. As a member, I want to see my average and median session length, so that I know how long I typically play.
9. As a member, I want to see how many distinct games I played, so that I know how varied my year was.
10. As a member, I want to see my top 5 games with hours and percentage share, so that I know where my time went.
11. As a member, I want to see what percentage of my time went to my #1 game, so that I know how obsessed I was.
12. As a member, I want to see my longest single session (game, length, date), so that I can see my biggest marathon.
13. As a member, I want to see my longest streak of consecutive days gaming, so that I can brag about consistency.
14. As a member, I want to see my longest drought without gaming, so that I can see my longest break.
15. As a member, I want to see my busiest day and busiest month, so that I know when I played the most.
16. As a member, I want to see my peak hour of day, so that I know if I'm a night owl.
17. As a member, I want to see my weekday vs. weekend split, so that I know when in the week I play.
18. As a member, I want to see my first and last game of the year, so that I can see how the year started and ended.
19. As a member, I want to see my #1 game for each month, so that I can see how my taste changed over the year.
20. As a member, I want to see my total voice hours, number of voice sessions and average call length, so that I know how social I was.
21. As a member, I want to see my favorite voice channel, so that I know where I hung out.
22. As a member, I want to see my longest call, so that I can see my longest hangout.
23. As a member, I want to see how many days I was in voice at all, so that I know how often I showed up.
24. As a member, I want to see what percentage of my voice time I was alone in the channel, so that I know how often I waited for others.
25. As a member, I want to see what percentage of my gaming time I was also in voice with someone, so that I know how much I played socially vs. solo.
26. As a member, I want to see the game I most often played while in voice with someone, so that I know my most social game.
27. As a member, I want to see my rank out of all members for the main stats, so that I can compare myself to my friends.
28. As a member, I want to see the gap to the next person in each ranking, so that I know how close the race was.
29. As a member, I want to see my best voice buddy and our hours together, so that I know who I spent the most time with.
30. As a member, I want to see my overlap hours with every other member, so that I can see all my friendships in numbers.
31. As a member, I want a friendly message when I have no data for the year, so that I'm not shown an empty or broken embed.
32. As a member, I want to run `/wrapped server`, so that I can see the whole group's year in review.
33. As a member, I want to see the server's combined gaming hours and distinct games, so that I know the group's total.
34. As a member, I want to see the server's top games by combined hours, so that I know what the group played most.
35. As a member, I want to see the server's game of each month, so that I can see the group's phases.
36. As a member, I want to see the server's busiest day, so that I know the group's biggest day.
37. As a member, I want to see the server's combined voice hours and busiest channel, so that I know how much we hung out.
38. As a member, I want to see how many group nights there were (days when everyone was in voice together), so that I know how often the whole crew got together.
39. As a member, I want to see the biggest group night, so that I can remember it.
40. As a member, I want to see the best and rarest duo, so that I know who's closest and who never talks.
41. As a member, I want to see a table of all duos' hours together, so that I can compare every pair.
42. As a member, I want to see awards (most hours, most voice, night owl, longest session, most games, most loyal, party starter, social butterfly), so that everyone gets a fun title.
43. As a member, I want a Party Starter award for whoever most often joins an empty voice channel and gets others to follow, so that the person who rallies the group gets credit.
44. As a member, I want a Social Butterfly award for whoever spends the highest share of their gaming time in voice with others, so that the most social gamer gets credit.
45. As a member, I want tied awards to list everyone tied, so that nobody is unfairly left out.
46. As a member, I want sessions that cross New Year's to count only the part inside the year, so that stats aren't inflated or split wrongly.
47. As a member, I want days and hours shown in our local time zone, so that a late-night session counts on the right day.
48. As a member, I want broken "ghost" sessions not to win longest-session awards, so that the stats feel trustworthy.

## Implementation Decisions

- **Compute in memory.** With 4 members, a year of sessions is at most a few thousand rows. The service loads every closed game session and voice session that overlaps the requested year and computes all stats in plain Java. No aggregation SQL, no schema changes, no new tables.
- **Repository additions.** The game session and voice session repositories each get one query method that returns all sessions which started before the end of the year and ended after its start (so sessions crossing a year boundary are included). Open sessions (no end time) are excluded.
- **New `wrapped` module**, in three parts:
  - **WrappedCalculator**: a pure module with no Spring or JDA dependencies. Input: the year, a time zone, the game sessions and the voice sessions. Output: a per-member stats record for every member with data, plus a server stats record. This module holds all the logic and is the single test seam.
  - **WrappedService**: a Spring service that fetches the year's sessions through the two repository methods and passes them to the calculator.
  - **WrappedSlashListener**: a JDA listener in the style of the existing playtime slash listener. It handles both subcommands and builds the embeds from the calculator's output.
- **Command registration.** The bot's command registration adds a `wrapped` slash command with two subcommands: `me` (optional `user`, optional integer `year`) and `server` (optional integer `year`).
- **Session length.** Lengths are always computed from start and end time, clipped to the year. The stored minutes-played and length fields are not used, because they're -1 or 0 on open and legacy sessions.
- **Outlier cap.** Any single session is capped at 16 hours, so an unclosed ghost session can't dominate totals or win "longest session". Marked in code as a shortcut, with the limit noted.
- **Time zone.** A single hardcoded zone (America/New_York) is used for day, hour, weekday and month boundaries. Sessions are stored in UTC.
- **Voice overlap.** Two members overlap when their voice sessions intersect in time in the same channel. Overlap hours per duo are summed over all intersections. Best and rarest duo, and each member's best buddy, come from this.
- **Group nights.** A group night is a calendar day (in the configured zone) on which all members with data that year were in the same voice channel at the same time. The biggest group night is the one with the most all-together time.
- **"Alone in voice."** Time in a voice session during which no other member was in the same channel.
- **"Gaming in voice."** The part of a game session that overlaps any voice session of the same member, while at least one other member was in that channel.
- **Ranking.** Everyone with at least one session in the year is ranked. Ties share a rank. The gap to the next person above is shown.
- **Awards.** Each award picks the top member on a stat that's already computed: most gaming hours, most voice hours, night owl (most hours played between midnight and 5am), longest session, most distinct games, most loyal (highest #1-game share), party starter (most times joining a voice channel nobody else was in, then being joined by another member during that session), social butterfly (highest percentage of gaming time spent in voice with another member). Ties list every tied member.
- **Output format.** Each subcommand replies publicly with one message of up to 3 embeds, with no buttons. `me`: Gaming, Voice, Rankings & Buddies. `server`: Gaming, Voice, Duos & Awards. When there's no data for the requested year (or for the requested member), the bot replies with a short message instead of embeds.
- **Display names** come from the stored NoiseBean user's username.

## Testing Decisions

- **One seam: WrappedCalculator.** It's pure, so tests feed it hand-built sessions and assert on the returned stats records. No database, no Discord, no Spring context.
- **Tests check behavior, not internals.** Given these sessions, the member's total, streak, rank or award should be X. Tests never reach into helper methods.
- **Cases to cover:**
  - a session crossing New Year's is clipped to the year
  - a session past midnight in local time counts toward the correct local day and hour
  - the 16-hour cap is applied
  - longest streak and longest drought
  - voice overlap for the same channel vs. different channels (no overlap)
  - "alone in voice" percentage
  - group nights require every member to be present
  - party starter counts only empty-channel joins that someone else later joins
  - rank ties and award ties
  - a year with no data produces no member stats
- **No listener or embed tests.** Embed formatting is checked by running the command in the server.
- **Prior art.** There are no tests in the repo yet. spring-boot-starter-test (JUnit 5, AssertJ) is already in the pom, so this will be the first test class, a plain JUnit test.

## Out of Scope

- Year-over-year comparisons ("+32% vs last year"). Easy to add later by running the calculator for two years.
- Soundboard, music, intro and outro stats. The bot doesn't record these yet; it would need a new usage-event table, and that table would only hold data from the day it's added.
- Image or PNG cards.
- A scheduled Dec 31 post, or any automatic posting.
- Ephemeral or private replies, and share buttons.
- Paginated embeds.
- A configurable time zone or outlier cap.

## Further Notes

- Data quality decides how good the result looks. Legacy sessions recorded with zero length, or sessions left open by bot downtime (now closed by the stale-session cleanup), will make some stats low or odd. Check the 2026 data in Postgres before relying on the numbers.
- "Member" here means any NoiseBean user with at least one session in the requested year, not live Discord guild membership.
