package io.example.application;

import static akka.Done.done;
import static org.junit.jupiter.api.Assertions.*;

import akka.javasdk.testkit.EventSourcedTestKit;
import io.example.application.BookingSlotEntity.Command;
import io.example.domain.BookingEvent;
import io.example.domain.Participant;
import io.example.domain.Participant.ParticipantType;
import io.example.domain.Timeslot;
import org.junit.jupiter.api.Test;

class BookingSlotEntityTest {

    @Test
    void testMarkSlotAvailable() {
        final var slotId = "2026-01-20-10";
        final var testKit = EventSourcedTestKit.of(slotId, BookingSlotEntity::new);

        final var participant = new Participant("alice", ParticipantType.STUDENT);
        final var cmd = new Command.MarkSlotAvailable(participant);

        final var result = testKit.method(BookingSlotEntity::markSlotAvailable).invoke(cmd);
        assertEquals(done(), result.getReply());

        final var event = result.getNextEventOfType(BookingEvent.ParticipantMarkedAvailable.class);
        assertEquals(slotId, event.slotId());
        assertEquals(participant.id(), event.participantId());
        assertEquals(ParticipantType.STUDENT, event.participantType());
    }

    @Test
    void testMarkSlotAvailableUpdatesState() {
        final var slotId = "2026-01-20-11";
        final var testKit = EventSourcedTestKit.of(slotId, BookingSlotEntity::new);

        final var participant = new Participant("bob", ParticipantType.INSTRUCTOR);
        final var cmd = new Command.MarkSlotAvailable(participant);

        final var result = testKit.method(BookingSlotEntity::markSlotAvailable).invoke(cmd);

        final var state = (Timeslot) result.getUpdatedState();
        assertNotNull(state);
        assertTrue(
                state.isWaiting(participant.id(), ParticipantType.INSTRUCTOR),
                "Participant should be in available list");
        assertEquals(0, state.bookings().size(), "Should have no bookings");
    }

    @Test
    void testMarkMultipleParticipantsAvailable() {
        final var slotId = "2026-01-20-12";
        final var testKit = EventSourcedTestKit.of(slotId, BookingSlotEntity::new);

        final var student = new Participant("student", ParticipantType.STUDENT);
        final var instructor = new Participant("instructor", ParticipantType.INSTRUCTOR);
        final var aircraft = new Participant("aircraft", ParticipantType.AIRCRAFT);

        final var markSlotAvailable = testKit.method(BookingSlotEntity::markSlotAvailable);
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(student));
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(instructor));
        final var result = markSlotAvailable.invoke(new Command.MarkSlotAvailable(aircraft));

        final var state = (Timeslot) result.getUpdatedState();
        assertTrue(state.isWaiting(student.id(), ParticipantType.STUDENT));
        assertTrue(state.isWaiting(instructor.id(), ParticipantType.INSTRUCTOR));
        assertTrue(state.isWaiting(aircraft.id(), ParticipantType.AIRCRAFT));
        assertTrue(
                state.isBookable(student.id(), aircraft.id(), instructor.id()),
                "Slot should be bookable with all three participants");
    }
}
