package io.example.application;

import akka.javasdk.agent.Agent;
import akka.javasdk.annotations.Component;
import akka.javasdk.annotations.FunctionTool;
import io.example.utils.TimeSlotIdUtils;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Random;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/*
 * The flight conditions agent is responsible for making a determination about the flight
 * conditions for a given day and time. You will need to clearly define the success criteria
 * for the report and instruct the agent (in the system prompt) about the schema of
 * the results it must return (the ConditionsReport).
 *
 * Also be sure to provide clear instructions on how and when tools should be invoked
 * in order to generate results.
 *
 * Flight conditions criteria don't need to be exhaustive, but you should supply the
 * criteria so that an agent does not need to make an external HTTP call to query
 * the condition limits.
 */

@Component(id = "flight-conditions-agent")
public class FlightConditionsAgent extends Agent {

    private static final Logger logger = LoggerFactory.getLogger(FlightConditionsAgent.class);

    private static final String FAR_FUTURE_FORECAST =
            "Weather forecast unavailable: time slot is too far in the future to predict.";

    private static final List<String> GOOD_FORECASTS =
            List.of(
                    "Sunny, no wind",
                    "Clear skies with excellent visibility, light breeze from the south at 8 km/h",
                    "Partly cloudy, temperature 22°C, winds calm at 5 km/h",
                    "Bright sunshine, visibility 16+ km, gentle wind from northeast at 10 km/h",
                    "Mostly clear, temperature 20°C, light variable winds at 6 km/h",
                    "Beautiful day with scattered clouds, visibility excellent, winds 8 km/h from the west",
                    "Clear and dry, light winds at 11 km/h",
                    "Fair weather, high pressure system, winds calm, visibility unlimited",
                    "Sunny intervals, temperature mild at 21°C, light southerly breeze at 8 km/h",
                    "Clear blue sky, visibility 24 km, winds light and variable");

    private static final List<String> BAD_FORECASTS =
            List.of(
                    "Heavy rain and strong wind from the west",
                    "Thunderstorms expected, winds gusting to 56 km/h, visibility less than 3 km",
                    "Dense fog, visibility reduced to 400 meters, temperature 7°C",
                    "Snow showers, gusty winds at 40 km/h from the north, visibility 1 km",
                    "Severe weather warning: hail possible, strong winds 64+ km/h, storm approaching",
                    "Freezing rain, icing likely, winds 32 km/h, visibility 800 meters",
                    "Strong wind advisory: gusts up to 72 km/h, partly cloudy",
                    "Low clouds at 150 meters, drizzle, visibility 3 km, winds variable at 24 km/h",
                    "Dust storm warning, visibility near zero, winds 56 km/h from southwest",
                    "Heavy snowfall, blizzard, winds 64 km/h, visibility less than 400 meters");

    public record ConditionsReport(String timeSlotId, Boolean meetsRequirements) {}

    private static final String SYSTEM_MESSAGE =
            """
            You are an agent responsible for evaluating flight conditions for a given day and time.

            Users will be sending you time slot IDs which are strings representing a simplified date and time
            that takes the format `YYYY-MM-DD-HH`, where `HH` is the hour of day in 24-hour time.
            For example, the time slot ID of `2025-08-08-09`, represents a slot for August 8th, 2025 at 9am local time.

            Your task is to:
              1. Check the weather forecast for the given time slot using the **AVAILABLE TOOLS**.
              2. Check the forecast against **FLIGHT CONDITIONS' REQUIREMENTS**
                 to verify if the weather meets the requirements for flying.
              3. Produce the output JSON conforming to the **OUTPUT FORMAT** with the verification result.

            **FLIGHT CONDITIONS' REQUIREMENTS**
              1. Good visibility is an absolute MUST. If it's too dark or foggy,
                 then the time slot does not meet the requirements.
              2. Extreme bad weather conditions EXCLUDE any possibility of flying.
                 This includes especially strong wind, storms, heavy rain, snow, hail, etc.
              3. Night hours, early morning right after the sunrise (before 8 AM),
                 and late afternoon just before the sunset (after 4 PM) are ABSOLUTELY prohibited.
              4. The conditions are perfect if the visibility is good, it's around noon,
                 and it's generally sunny without any wind, clouds, rain, etc.
              5. Tolerate some imperfect conditions like partial cloudiness or light wind.
              6. If the weather forecast indicates that the slot is too far in the future
                 to predict conditions, then CONDITIONALLY APPROVE (meetsRequirements: true),
                 as conditions cannot be assessed yet.
              7. If the weather data is unavailable for any other reason (e.g. weather service
                 down, invalid slot ID), then ASSUME that the time slot does not meet the requirements.
              8. If you're unsure about the result or some rules above produce conflicting results,
                 then ASSUME that the time slot does not meet the requirements.

            **INPUT FORMAT**
              * `timeSlotId` - a time slot ID for which you need to evaluate the flight conditions.

            **OUTPUT FORMAT**
            For each request you need to respond with a JSON object matching the following schema:
            ```
            {
             "timeSlotId": string,
             "meetsRequirements": boolean
            }
            ```
            where:
              * `timeSlotId` is the time slot ID requested by the user,
              * `meetsRequirements` is `true` if and only if the weather conditions are suitable for flying.

            Your output should contain ONLY a valid JSON conforming to the schema above.
            DO NOT include any additional explanations NOR anything that could break the JSON parser.

            **AVAILABLE TOOLS**
            You have a `getWeatherForecast` tool at your disposal.
            It takes `timeSlotId` and returns a string representing the weather forecast for that time slot.
            ALWAYS use it to determine if the time slot meets the requirements for flying.
            """
                    .stripIndent();

    public Effect<ConditionsReport> query(String timeSlotId) {
        if (!TimeSlotIdUtils.isValid(timeSlotId)) {
            return effects().error("Invalid time slot format");
        }

        return effects()
                .systemMessage(SYSTEM_MESSAGE)
                .userMessage("Validate the conditions for the time slot '%s'".formatted(timeSlotId))
                .responseAs(ConditionsReport.class)
                .thenReply();
    }

    /*
     * You can choose to hard code the weather conditions for specific days or you
     * can actually
     * communicate with an external weather API. You should be able to get both
     * suitable weather
     * conditions and poor weather conditions from this tool function for testing.
     */
    @FunctionTool(
            description =
                    "Queries the weather conditions as they are forecasted based on the time slot ID of the training session booking")
    private String getWeatherForecast(String timeSlotId) {
        if (!TimeSlotIdUtils.isValid(timeSlotId)) {
            logger.error("LLM provided the invalid time slot ID: '{}'", timeSlotId);
            return "Weather data unavailable due to the invalid time slot ID.";
        }

        final var slotStart = TimeSlotIdUtils.startedAt(timeSlotId);
        if (slotStart.isAfter(LocalDateTime.now().plusDays(7))) {
            logger.info("Slot '{}' is too far in the future for a weather forecast", timeSlotId);
            return FAR_FUTURE_FORECAST;
        }

        final var day = slotStart.getDayOfMonth();
        final var hour = slotStart.getHour();

        // only even days between 8 and 16 are suitable for flying
        final var isGoodWeather = (day % 2 == 0) && (8 <= hour && hour <= 16);

        final var forecast = randomElement(isGoodWeather ? GOOD_FORECASTS : BAD_FORECASTS);
        logger.info("The weather forecast for '{}' is: '{}'", timeSlotId, forecast);
        return forecast;
    }

    private <T> T randomElement(List<T> elements) {
        final var n = elements.size();
        final var i = new Random().nextInt(n);
        return elements.get(i);
    }
}
