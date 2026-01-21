package io.example.application;

import static akka.Done.done;

import akka.Done;
import akka.javasdk.annotations.Component;
import akka.javasdk.annotations.TypeName;
import akka.javasdk.eventsourcedentity.EventSourcedEntity;
import io.example.domain.Participant.ParticipantType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Component(id = "participant-slot")
public class ParticipantSlotEntity
        extends EventSourcedEntity<ParticipantSlotEntity.State, ParticipantSlotEntity.Event> {

    private static final Logger logger = LoggerFactory.getLogger(ParticipantSlotEntity.class);

    public Effect<Done> unmarkAvailable(Commands.UnmarkAvailable unmark) {
        // TODO: handle unmarking nonexistent slot

        final var slotId = unmark.slotId();
        final var participantId = unmark.participantId();
        final var participantType = unmark.participantType();

        final var event = new Event.UnmarkedAvailable(slotId, participantId, participantType);

        logger.info(
                "Unmarking slot '{}' as available for participant '{}' of type {}",
                slotId,
                participantId,
                participantType);

        return effects().persist(event).thenReply(__ -> done());
    }

    public Effect<Done> markAvailable(Commands.MarkAvailable mark) {
        // TODO: handle double-marking the slot

        final var slotId = mark.slotId();
        final var participantId = mark.participantId();
        final var participantType = mark.participantType();

        final var event = new Event.MarkedAvailable(slotId, participantId, participantType);

        logger.info(
                "Marking slot '{}' as available for participant '{}' of type {}",
                slotId,
                participantId,
                participantType);

        return effects().persist(event).thenReply(__ -> done());
    }

    public Effect<Done> book(Commands.Book book) {
        final var slotId = book.slotId();
        final var participantId = book.participantId();
        final var participantType = book.participantType();
        final var bookingId = book.bookingId();

        final var event = new Event.Booked(slotId, participantId, participantType, bookingId);

        logger.info(
                "Booking slot '{}' for participant '{}' of type {} with booking ID '{}'",
                slotId,
                participantId,
                participantType,
                bookingId);

        return effects().persist(event).thenReply(__ -> done());
    }

    public Effect<Done> cancel(Commands.Cancel cancel) {
        final var slotId = cancel.slotId();
        final var participantId = cancel.participantId();
        final var participantType = cancel.participantType();
        final var bookingId = cancel.bookingId();

        final var event = new Event.Canceled(slotId, participantId, participantType, bookingId);

        logger.info(
                "Canceling booking '{}' for slot '{}' and participant '{}' of type {}",
                bookingId,
                slotId,
                participantId,
                participantType);

        return effects().persist(event).thenReply(__ -> done());
    }

    record State(
            String slotId, String participantId, ParticipantType participantType, String status) {}

    public sealed interface Commands {
        record MarkAvailable(String slotId, String participantId, ParticipantType participantType)
                implements Commands {}

        record UnmarkAvailable(String slotId, String participantId, ParticipantType participantType)
                implements Commands {}

        record Book(
                String slotId,
                String participantId,
                ParticipantType participantType,
                String bookingId)
                implements Commands {}

        record Cancel(
                String slotId,
                String participantId,
                ParticipantType participantType,
                String bookingId)
                implements Commands {}
    }

    public sealed interface Event {
        @TypeName("marked-available")
        record MarkedAvailable(String slotId, String participantId, ParticipantType participantType)
                implements Event {}

        @TypeName("unmarked-available")
        record UnmarkedAvailable(
                String slotId, String participantId, ParticipantType participantType)
                implements Event {}

        @TypeName("participant-booked")
        record Booked(
                String slotId,
                String participantId,
                ParticipantType participantType,
                String bookingId)
                implements Event {}

        @TypeName("participant-canceled")
        record Canceled(
                String slotId,
                String participantId,
                ParticipantType participantType,
                String bookingId)
                implements Event {}
    }

    @Override
    public State applyEvent(Event event) {
        return switch (event) {
            case Event.MarkedAvailable e ->
                    new State(e.slotId(), e.participantId(), e.participantType(), "available");
            case Event.UnmarkedAvailable e ->
                    new State(e.slotId(), e.participantId(), e.participantType(), "unavailable");
            case Event.Booked e ->
                    new State(e.slotId(), e.participantId(), e.participantType(), "booked");
            case Event.Canceled e ->
                    new State(e.slotId(), e.participantId(), e.participantType(), "canceled");
        };
    }
}
