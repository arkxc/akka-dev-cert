package io.example.application;

import static akka.Done.done;

import akka.Done;
import akka.javasdk.annotations.Component;
import akka.javasdk.eventsourcedentity.EventSourcedEntity;
import akka.javasdk.eventsourcedentity.EventSourcedEntityContext;
import io.example.domain.BookingEvent;
import io.example.domain.Participant;
import io.example.domain.Participant.ParticipantType;
import io.example.domain.Timeslot;
import io.example.utils.TimeSlotIdUtils;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Component(id = "booking-slot")
public class BookingSlotEntity extends EventSourcedEntity<Timeslot, BookingEvent> {

    private final String entityId;
    private static final Logger logger = LoggerFactory.getLogger(BookingSlotEntity.class);

    public BookingSlotEntity(EventSourcedEntityContext context) {
        this.entityId = context.entityId();
    }

    public Effect<Done> markSlotAvailable(Command.MarkSlotAvailable cmd) {
        if (TimeSlotIdUtils.startedAt(entityId).isBefore(LocalDateTime.now())) {
            return effects().error("Time slot '%s' is in the past".formatted(entityId));
        }

        final var participantId = cmd.participant().id();
        final var participantType = cmd.participant().participantType();

        if (currentState().isWaiting(participantId, participantType)) {
            return effects().reply(done());
        }

        final var event =
                new BookingEvent.ParticipantMarkedAvailable(
                        entityId, participantId, participantType);

        logger.info(
                "Marking slot '{}' as available for participant '{}' of type {}",
                entityId,
                participantId,
                participantType);

        return effects().persist(event).thenReply(__ -> done());
    }

    public Effect<Done> unmarkSlotAvailable(Command.UnmarkSlotAvailable cmd) {
        final var participantId = cmd.participant().id();
        final var participantType = cmd.participant().participantType();

        if (!currentState().isWaiting(participantId, participantType)) {
            return effects().reply(done());
        }

        final var event =
                new BookingEvent.ParticipantUnmarkedAvailable(
                        entityId, participantId, participantType);

        logger.info(
                "Unmarking slot '{}' as available for participant '{}' of type {}",
                entityId,
                participantId,
                participantType);

        return effects().persist(event).thenReply(__ -> done());
    }

    // NOTE: booking a slot should produce 3
    // `ParticipantBooked` events
    public Effect<Done> bookSlot(Command.BookReservation cmd) {
        if (TimeSlotIdUtils.startedAt(entityId).isBefore(LocalDateTime.now())) {
            return effects().error("Time slot '%s' is in the past".formatted(entityId));
        }

        final var slot = currentState();

        final var bookingId = cmd.bookingId();

        final var studentId = cmd.studentId();
        final var aircraftId = cmd.aircraftId();
        final var instructorId = cmd.instructorId();

        if (!slot.findBooking(bookingId).isEmpty()) {
            final var error =
                    "Booking '%s' already exists for slot '%s'".formatted(bookingId, entityId);

            return effects().error(error);
        }

        if (!slot.isBookable(studentId, aircraftId, instructorId)) {
            final var error =
                    "Time slot '%s' is not bookable for student '%s', aircraft '%s' and instructor '%s'"
                            .formatted(entityId, studentId, aircraftId, instructorId);

            return effects().error(error);
        }

        final var events =
                List.of(
                        new BookingEvent.ParticipantBooked(
                                entityId, studentId, ParticipantType.STUDENT, bookingId),
                        new BookingEvent.ParticipantBooked(
                                entityId, aircraftId, ParticipantType.AIRCRAFT, bookingId),
                        new BookingEvent.ParticipantBooked(
                                entityId, instructorId, ParticipantType.INSTRUCTOR, bookingId));

        logger.info("Creating booking '{}' for slot '{}'", bookingId, entityId);

        return effects().persistAll(events).thenReply(__ -> done());
    }

    // NOTE: canceling a booking should produce 3
    // `ParticipantCanceled` events
    public Effect<Done> cancelBooking(String bookingId) {
        final var slot = currentState();
        final var bookings = slot.findBooking(bookingId);

        if (bookings.isEmpty()) {
            final var error = "Booking '%s' not found for slot '%s'".formatted(bookingId, entityId);
            return effects().error(error);
        }

        final var events =
                bookings.stream()
                        .map(
                                b ->
                                        new BookingEvent.ParticipantCanceled(
                                                entityId,
                                                b.participant().id(),
                                                b.participant().participantType(),
                                                bookingId))
                        .toList();

        logger.info("Canceling booking '{}' for slot '{}'", bookingId, entityId);

        return effects().persistAll(events).thenReply(__ -> done());
    }

    public ReadOnlyEffect<Timeslot> getSlot() {
        return effects().reply(currentState());
    }

    @Override
    public Timeslot emptyState() {
        return new Timeslot(
                // NOTE: these are just estimates for capacity based on it being a sample
                HashSet.newHashSet(10), HashSet.newHashSet(10));
    }

    @Override
    public Timeslot applyEvent(BookingEvent event) {
        return switch (event) {
            case BookingEvent.ParticipantMarkedAvailable e -> currentState().reserve(e);
            case BookingEvent.ParticipantUnmarkedAvailable e -> currentState().unreserve(e);
            case BookingEvent.ParticipantBooked e -> currentState().book(e);
            case BookingEvent.ParticipantCanceled e -> currentState().cancelBooking(e.bookingId());
        };
    }

    public sealed interface Command {
        record MarkSlotAvailable(Participant participant) implements Command {}

        record UnmarkSlotAvailable(Participant participant) implements Command {}

        record BookReservation(
                String studentId, String aircraftId, String instructorId, String bookingId)
                implements Command {}
    }
}
