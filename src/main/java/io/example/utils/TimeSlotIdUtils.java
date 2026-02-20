package io.example.utils;

import java.time.LocalDateTime;
import java.util.regex.Pattern;

public class TimeSlotIdUtils {

    private static final Pattern TIME_SLOT_ID_REGEX =
            Pattern.compile("(\\d{4})-(\\d{2})-(\\d{2})-(\\d{2})");

    public static boolean isValid(String timeSlotId) {
        return TIME_SLOT_ID_REGEX.matcher(timeSlotId).matches();
    }

    public static LocalDateTime startedAt(String timeSlotId) {
        final var matcher = TIME_SLOT_ID_REGEX.matcher(timeSlotId);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Invalid time slot ID: '%s'".formatted(timeSlotId));
        }

        // NOTE: parsing is safe due to numerical patterns:
        final var y = Integer.parseInt(matcher.group(1));
        final var m = Integer.parseInt(matcher.group(2));
        final var d = Integer.parseInt(matcher.group(3));
        final var h = Integer.parseInt(matcher.group(4));

        return LocalDateTime.of(y, m, d, h, 0);
    }
}
