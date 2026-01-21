package io.example.application;

import static akka.Done.done;
import static org.junit.jupiter.api.Assertions.*;

import akka.javasdk.testkit.EventSourcedTestKit;
import io.example.application.ParticipantSlotEntity.Commands;
import io.example.application.ParticipantSlotEntity.Event;
import io.example.application.ParticipantSlotEntity.State;
import io.example.domain.Participant.ParticipantType;
import org.junit.jupiter.api.Test;

class ParticipantSlotEntityTest {

    @Test
    void testMarkAvailableEmitsEvent() {
        final var entityId = "2026-01-20-10-alice";
        final var testKit = EventSourcedTestKit.of(entityId, ParticipantSlotEntity::new);

        final var slotId = "2026-01-20-10";
        final var participantId = "alice";
        final var participantType = ParticipantType.STUDENT;

        final var cmd = new Commands.MarkAvailable(slotId, participantId, participantType);
        final var result = testKit.method(ParticipantSlotEntity::markAvailable).invoke(cmd);

        assertEquals(done(), result.getReply());

        final var event = result.getNextEventOfType(Event.MarkedAvailable.class);
        assertEquals(slotId, event.slotId());
        assertEquals(participantId, event.participantId());
        assertEquals(participantType, event.participantType());
    }

    @Test
    void testMarkAvailableUpdatesState() {
        final var entityId = "2026-01-20-11-bob";
        final var testKit = EventSourcedTestKit.of(entityId, ParticipantSlotEntity::new);

        final var slotId = "2026-01-20-11";
        final var participantId = "bob";
        final var participantType = ParticipantType.INSTRUCTOR;

        final var cmd = new Commands.MarkAvailable(slotId, participantId, participantType);
        final var result = testKit.method(ParticipantSlotEntity::markAvailable).invoke(cmd);

        final var state = (State) result.getUpdatedState();
        assertNotNull(state);
        assertEquals(slotId, state.slotId());
        assertEquals(participantId, state.participantId());
        assertEquals(participantType, state.participantType());
        assertEquals("available", state.status());
    }

    @Test
    void testUnmarkAvailableEmitsEvent() {
        final var entityId = "2026-01-20-12-alice";
        final var testKit = EventSourcedTestKit.of(entityId, ParticipantSlotEntity::new);

        final var slotId = "2026-01-20-12";
        final var participantId = "alice";
        final var participantType = ParticipantType.STUDENT;

        final var cmd = new Commands.UnmarkAvailable(slotId, participantId, participantType);
        final var result = testKit.method(ParticipantSlotEntity::unmarkAvailable).invoke(cmd);

        assertEquals(done(), result.getReply());

        final var event = result.getNextEventOfType(Event.UnmarkedAvailable.class);
        assertEquals(slotId, event.slotId());
        assertEquals(participantId, event.participantId());
        assertEquals(participantType, event.participantType());
    }

    @Test
    void testUnmarkAvailableUpdatesState() {
        final var entityId = "2026-01-20-13-bob";
        final var testKit = EventSourcedTestKit.of(entityId, ParticipantSlotEntity::new);

        final var slotId = "2026-01-20-13";
        final var participantId = "bob";
        final var participantType = ParticipantType.INSTRUCTOR;

        final var markCmd = new Commands.MarkAvailable(slotId, participantId, participantType);
        testKit.method(ParticipantSlotEntity::markAvailable).invoke(markCmd);

        final var unmarkCmd = new Commands.UnmarkAvailable(slotId, participantId, participantType);
        final var result = testKit.method(ParticipantSlotEntity::unmarkAvailable).invoke(unmarkCmd);

        final var state = (State) result.getUpdatedState();
        assertNotNull(state);
        assertEquals(slotId, state.slotId());
        assertEquals(participantId, state.participantId());
        assertEquals(participantType, state.participantType());
        assertEquals("unavailable", state.status());
    }

    @Test
    void testBookEmitsEvent() {
        final var entityId = "2026-01-20-14-aircraft";
        final var testKit = EventSourcedTestKit.of(entityId, ParticipantSlotEntity::new);

        final var slotId = "2026-01-20-14";
        final var participantId = "aircraft";
        final var participantType = ParticipantType.AIRCRAFT;
        final var bookingId = "booking123";

        final var cmd = new Commands.Book(slotId, participantId, participantType, bookingId);
        final var result = testKit.method(ParticipantSlotEntity::book).invoke(cmd);

        assertEquals(done(), result.getReply());

        final var event = result.getNextEventOfType(Event.Booked.class);
        assertEquals(slotId, event.slotId());
        assertEquals(participantId, event.participantId());
        assertEquals(participantType, event.participantType());
        assertEquals(bookingId, event.bookingId());
    }

    @Test
    void testBookUpdatesState() {
        final var entityId = "2026-01-20-15-alice";
        final var testKit = EventSourcedTestKit.of(entityId, ParticipantSlotEntity::new);

        final var slotId = "2026-01-20-15";
        final var participantId = "alice";
        final var participantType = ParticipantType.STUDENT;
        final var bookingId = "booking456";

        final var cmd = new Commands.Book(slotId, participantId, participantType, bookingId);
        final var result = testKit.method(ParticipantSlotEntity::book).invoke(cmd);

        final var state = (State) result.getUpdatedState();
        assertNotNull(state);
        assertEquals(slotId, state.slotId());
        assertEquals(participantId, state.participantId());
        assertEquals(participantType, state.participantType());
        assertEquals("booked", state.status());
    }

    @Test
    void testBookAfterMarkingAvailable() {
        final var entityId = "2026-01-20-16-bob";
        final var testKit = EventSourcedTestKit.of(entityId, ParticipantSlotEntity::new);

        final var slotId = "2026-01-20-16";
        final var participantId = "bob";
        final var participantType = ParticipantType.INSTRUCTOR;
        final var bookingId = "booking789";

        final var markCmd = new Commands.MarkAvailable(slotId, participantId, participantType);
        testKit.method(ParticipantSlotEntity::markAvailable).invoke(markCmd);

        final var bookCmd = new Commands.Book(slotId, participantId, participantType, bookingId);
        final var result = testKit.method(ParticipantSlotEntity::book).invoke(bookCmd);

        final var state = (State) result.getUpdatedState();
        assertNotNull(state);
        assertEquals("booked", state.status());
    }

    @Test
    void testCancelEmitsEvent() {
        final var entityId = "2026-01-20-17-aircraft";
        final var testKit = EventSourcedTestKit.of(entityId, ParticipantSlotEntity::new);

        final var slotId = "2026-01-20-17";
        final var participantId = "aircraft";
        final var participantType = ParticipantType.AIRCRAFT;
        final var bookingId = "booking123";

        final var cmd = new Commands.Cancel(slotId, participantId, participantType, bookingId);
        final var result = testKit.method(ParticipantSlotEntity::cancel).invoke(cmd);

        assertEquals(done(), result.getReply());

        final var event = result.getNextEventOfType(Event.Canceled.class);
        assertEquals(slotId, event.slotId());
        assertEquals(participantId, event.participantId());
        assertEquals(participantType, event.participantType());
        assertEquals(bookingId, event.bookingId());
    }

    @Test
    void testCancelUpdatesState() {
        final var entityId = "2026-01-20-18-alice";
        final var testKit = EventSourcedTestKit.of(entityId, ParticipantSlotEntity::new);

        final var slotId = "2026-01-20-18";
        final var participantId = "alice";
        final var participantType = ParticipantType.STUDENT;
        final var bookingId = "booking456";

        final var bookCmd = new Commands.Book(slotId, participantId, participantType, bookingId);
        testKit.method(ParticipantSlotEntity::book).invoke(bookCmd);

        final var cancelCmd =
                new Commands.Cancel(slotId, participantId, participantType, bookingId);
        final var result = testKit.method(ParticipantSlotEntity::cancel).invoke(cancelCmd);

        final var state = (State) result.getUpdatedState();
        assertNotNull(state);
        assertEquals(slotId, state.slotId());
        assertEquals(participantId, state.participantId());
        assertEquals(participantType, state.participantType());
        assertEquals("canceled", state.status());
    }

    @Test
    void testCancelAfterBooking() {
        final var entityId = "2026-01-20-19-bob";
        final var testKit = EventSourcedTestKit.of(entityId, ParticipantSlotEntity::new);

        final var slotId = "2026-01-20-19";
        final var participantId = "bob";
        final var participantType = ParticipantType.INSTRUCTOR;
        final var bookingId = "booking789";

        final var markCmd = new Commands.MarkAvailable(slotId, participantId, participantType);
        testKit.method(ParticipantSlotEntity::markAvailable).invoke(markCmd);

        final var bookCmd = new Commands.Book(slotId, participantId, participantType, bookingId);
        final var bookResult = testKit.method(ParticipantSlotEntity::book).invoke(bookCmd);
        final var bookedState = (State) bookResult.getUpdatedState();
        assertEquals("booked", bookedState.status());

        final var cancelCmd =
                new Commands.Cancel(slotId, participantId, participantType, bookingId);
        final var cancelResult = testKit.method(ParticipantSlotEntity::cancel).invoke(cancelCmd);
        final var canceledState = (State) cancelResult.getUpdatedState();
        assertEquals("canceled", canceledState.status());
    }
}
