package io.example.application;

import static akka.Done.done;
import static org.junit.jupiter.api.Assertions.*;

import akka.javasdk.testkit.EventSourcedTestKit;
import io.example.application.BookingSlotEntity.Command;
import io.example.domain.BookingEvent;
import io.example.domain.Participant;
import io.example.domain.Participant.ParticipantType;
import io.example.domain.Timeslot;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class BookingSlotEntityTest {

    @Test
    void testMarkSlotAvailable() {
        final var slotId = "2027-01-20-10";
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
        final var slotId = "2027-01-20-11";
        final var testKit = EventSourcedTestKit.of(slotId, BookingSlotEntity::new);

        final var participant = new Participant("bob", ParticipantType.INSTRUCTOR);
        final var cmd = new Command.MarkSlotAvailable(participant);

        final var result = testKit.method(BookingSlotEntity::markSlotAvailable).invoke(cmd);

        final var slot = (Timeslot) result.getUpdatedState();
        assertNotNull(slot);
        assertTrue(
                slot.isWaiting(participant.id(), ParticipantType.INSTRUCTOR),
                "Participant should be in available list");
        assertEquals(0, slot.bookings().size(), "Should have no bookings");
    }

    @Test
    void testMarkMultipleParticipantsAvailable() {
        final var slotId = "2027-01-20-12";
        final var testKit = EventSourcedTestKit.of(slotId, BookingSlotEntity::new);

        final var student = new Participant("student", ParticipantType.STUDENT);
        final var instructor = new Participant("instructor", ParticipantType.INSTRUCTOR);
        final var aircraft = new Participant("aircraft", ParticipantType.AIRCRAFT);

        final var markSlotAvailable = testKit.method(BookingSlotEntity::markSlotAvailable);
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(student));
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(instructor));
        final var result = markSlotAvailable.invoke(new Command.MarkSlotAvailable(aircraft));

        final var slot = (Timeslot) result.getUpdatedState();
        assertNotNull(slot);
        assertTrue(slot.isWaiting(student.id(), ParticipantType.STUDENT));
        assertTrue(slot.isWaiting(instructor.id(), ParticipantType.INSTRUCTOR));
        assertTrue(slot.isWaiting(aircraft.id(), ParticipantType.AIRCRAFT));
        assertTrue(
                slot.isBookable(student.id(), aircraft.id(), instructor.id()),
                "Slot should be bookable with all three participants");
    }

    @Test
    void testUnmarkSlotAvailable() {
        final var slotId = "2027-01-20-13";
        final var testKit = EventSourcedTestKit.of(slotId, BookingSlotEntity::new);

        final var participant = new Participant("alice", ParticipantType.AIRCRAFT);

        // First mark available, then unmark
        testKit.method(BookingSlotEntity::markSlotAvailable)
                .invoke(new Command.MarkSlotAvailable(participant));

        final var cmd = new Command.UnmarkSlotAvailable(participant);
        final var result = testKit.method(BookingSlotEntity::unmarkSlotAvailable).invoke(cmd);
        assertEquals(done(), result.getReply());

        final var event =
                result.getNextEventOfType(BookingEvent.ParticipantUnmarkedAvailable.class);
        assertEquals(slotId, event.slotId());
        assertEquals(participant.id(), event.participantId());
        assertEquals(ParticipantType.AIRCRAFT, event.participantType());
    }

    @Test
    void testUnmarkSlotAvailableUpdatesState() {
        final var slotId = "2027-01-20-14";
        final var testKit = EventSourcedTestKit.of(slotId, BookingSlotEntity::new);

        final var participant = new Participant("bob", ParticipantType.INSTRUCTOR);

        testKit.method(BookingSlotEntity::markSlotAvailable)
                .invoke(new Command.MarkSlotAvailable(participant));

        final var result =
                testKit.method(BookingSlotEntity::unmarkSlotAvailable)
                        .invoke(new Command.UnmarkSlotAvailable(participant));

        final var slot = (Timeslot) result.getUpdatedState();
        assertNotNull(slot);
        assertFalse(
                slot.isWaiting(participant.id(), ParticipantType.INSTRUCTOR),
                "Participant should not be in available list");
        assertEquals(0, slot.bookings().size(), "Should have no bookings");
    }

    @Test
    void testUnmarkOneOfMultipleParticipants() {
        final var slotId = "2027-01-20-15";
        final var testKit = EventSourcedTestKit.of(slotId, BookingSlotEntity::new);

        final var student = new Participant("student", ParticipantType.STUDENT);
        final var instructor = new Participant("instructor", ParticipantType.INSTRUCTOR);
        final var aircraft = new Participant("aircraft", ParticipantType.AIRCRAFT);

        final var markSlotAvailable = testKit.method(BookingSlotEntity::markSlotAvailable);
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(student));
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(instructor));
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(aircraft));

        final var result =
                testKit.method(BookingSlotEntity::unmarkSlotAvailable)
                        .invoke(new Command.UnmarkSlotAvailable(instructor));

        final var slot = (Timeslot) result.getUpdatedState();
        assertNotNull(slot);
        assertTrue(slot.isWaiting(student.id(), ParticipantType.STUDENT));
        assertFalse(slot.isWaiting(instructor.id(), ParticipantType.INSTRUCTOR));
        assertTrue(slot.isWaiting(aircraft.id(), ParticipantType.AIRCRAFT));
        assertFalse(
                slot.isBookable(student.id(), aircraft.id(), instructor.id()),
                "Slot should not be bookable without instructor");
    }

    @Test
    void testBookSlotEmitsThreeEvents() {
        final var slotId = "2027-01-20-16";
        final var testKit = EventSourcedTestKit.of(slotId, BookingSlotEntity::new);

        final var student = new Participant("student", ParticipantType.STUDENT);
        final var instructor = new Participant("instructor", ParticipantType.INSTRUCTOR);
        final var aircraft = new Participant("aircraft", ParticipantType.AIRCRAFT);

        final var markSlotAvailable = testKit.method(BookingSlotEntity::markSlotAvailable);
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(student));
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(instructor));
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(aircraft));

        final var bookingId = "booking-1";
        final var cmd =
                new Command.BookReservation(
                        student.id(), aircraft.id(), instructor.id(), bookingId);

        final var result = testKit.method(BookingSlotEntity::bookSlot).invoke(cmd);
        assertEquals(done(), result.getReply());

        final var rawEvents = result.getAllEvents();
        assertEquals(3, rawEvents.size());
        assertTrue(rawEvents.stream().allMatch(e -> e instanceof BookingEvent.ParticipantBooked));

        final var eventsByParticipant =
                rawEvents.stream()
                        .map(e -> (BookingEvent.ParticipantBooked) e)
                        .collect(
                                Collectors.toUnmodifiableMap(
                                        BookingEvent.ParticipantBooked::participantId,
                                        Function.identity()));

        final var studentEvent = eventsByParticipant.get(student.id());
        assertEquals(slotId, studentEvent.slotId());
        assertEquals(ParticipantType.STUDENT, studentEvent.participantType());
        assertEquals(bookingId, studentEvent.bookingId());

        final var aircraftEvent = eventsByParticipant.get(aircraft.id());
        assertEquals(slotId, aircraftEvent.slotId());
        assertEquals(ParticipantType.AIRCRAFT, aircraftEvent.participantType());
        assertEquals(bookingId, aircraftEvent.bookingId());

        final var instructorEvent = eventsByParticipant.get(instructor.id());
        assertEquals(slotId, instructorEvent.slotId());
        assertEquals(ParticipantType.INSTRUCTOR, instructorEvent.participantType());
        assertEquals(bookingId, instructorEvent.bookingId());
    }

    @Test
    void testBookSlotUpdatesState() {
        final var slotId = "2027-01-20-17";
        final var testKit = EventSourcedTestKit.of(slotId, BookingSlotEntity::new);

        final var student = new Participant("student", ParticipantType.STUDENT);
        final var instructor = new Participant("instructor", ParticipantType.INSTRUCTOR);
        final var aircraft = new Participant("aircraft", ParticipantType.AIRCRAFT);

        final var markSlotAvailable = testKit.method(BookingSlotEntity::markSlotAvailable);
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(student));
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(instructor));
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(aircraft));

        final var bookingId = "booking-1";
        final var cmd =
                new Command.BookReservation(
                        student.id(), aircraft.id(), instructor.id(), bookingId);

        final var result = testKit.method(BookingSlotEntity::bookSlot).invoke(cmd);
        final var slot = (Timeslot) result.getUpdatedState();
        assertNotNull(slot);

        assertFalse(slot.isWaiting(student.id(), ParticipantType.STUDENT));
        assertFalse(slot.isWaiting(instructor.id(), ParticipantType.INSTRUCTOR));
        assertFalse(slot.isWaiting(aircraft.id(), ParticipantType.AIRCRAFT));

        final var bookings = slot.findBooking(bookingId);
        assertEquals(3, bookings.size(), "Booking should have 3 participant entries");
    }

    @Test
    void testBookSlotFailsWhenParticipantsNotAvailable() {
        final var slotId = "2027-01-20-18";
        final var testKit = EventSourcedTestKit.of(slotId, BookingSlotEntity::new);

        final var student = new Participant("student", ParticipantType.STUDENT);
        // missing aircraft and instructor
        testKit.method(BookingSlotEntity::markSlotAvailable)
                .invoke(new Command.MarkSlotAvailable(student));

        final var cmd =
                new Command.BookReservation("student", "aircraft", "instructor", "booking-1");
        final var result = testKit.method(BookingSlotEntity::bookSlot).invoke(cmd);

        assertTrue(result.isError(), "Booking should fail");
        assertTrue(
                result.getError().contains("not bookable"),
                "Error should indicate slot is not bookable");

        assertEquals(0, result.getAllEvents().size(), "No events should be emitted on failure");
    }

    @Test
    void testBookSlotFailsWithDuplicateBookingId() {
        final var slotId = "2027-01-20-19";
        final var testKit = EventSourcedTestKit.of(slotId, BookingSlotEntity::new);

        final var student1 = new Participant("student-1", ParticipantType.STUDENT);
        final var instructor1 = new Participant("instructor-1", ParticipantType.INSTRUCTOR);
        final var aircraft1 = new Participant("aircraft-1", ParticipantType.AIRCRAFT);

        final var student2 = new Participant("student-2", ParticipantType.STUDENT);
        final var instructor2 = new Participant("instructor-2", ParticipantType.INSTRUCTOR);
        final var aircraft2 = new Participant("aircraft-2", ParticipantType.AIRCRAFT);

        final var markSlotAvailable = testKit.method(BookingSlotEntity::markSlotAvailable);
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(student1));
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(instructor1));
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(aircraft1));

        final var bookingId = "booking-1";
        final var cmd1 =
                new Command.BookReservation(
                        student1.id(), aircraft1.id(), instructor1.id(), bookingId);
        testKit.method(BookingSlotEntity::bookSlot).invoke(cmd1);

        markSlotAvailable.invoke(new Command.MarkSlotAvailable(student2));
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(instructor2));
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(aircraft2));

        final var cmd2 =
                new Command.BookReservation(
                        student2.id(), aircraft2.id(), instructor2.id(), bookingId);
        final var result = testKit.method(BookingSlotEntity::bookSlot).invoke(cmd2);

        assertTrue(result.isError(), "Booking with duplicate ID should fail");
        assertTrue(
                result.getError().contains("already exists"),
                "Error should indicate booking already exists");
    }

    @Test
    void testCancelBookingEmitsThreeEvents() {
        final var slotId = "2027-01-20-20";
        final var testKit = EventSourcedTestKit.of(slotId, BookingSlotEntity::new);

        final var student = new Participant("student", ParticipantType.STUDENT);
        final var instructor = new Participant("instructor", ParticipantType.INSTRUCTOR);
        final var aircraft = new Participant("aircraft", ParticipantType.AIRCRAFT);

        final var markSlotAvailable = testKit.method(BookingSlotEntity::markSlotAvailable);
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(student));
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(instructor));
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(aircraft));

        final var bookingId = "booking-1";
        final var bookCmd =
                new Command.BookReservation(
                        student.id(), aircraft.id(), instructor.id(), bookingId);
        testKit.method(BookingSlotEntity::bookSlot).invoke(bookCmd);

        final var result = testKit.method(BookingSlotEntity::cancelBooking).invoke(bookingId);
        assertEquals(done(), result.getReply());

        final var rawEvents = result.getAllEvents();
        assertEquals(3, rawEvents.size());
        assertTrue(rawEvents.stream().allMatch(e -> e instanceof BookingEvent.ParticipantCanceled));

        final var eventsByParticipant =
                rawEvents.stream()
                        .map(e -> (BookingEvent.ParticipantCanceled) e)
                        .collect(
                                Collectors.toUnmodifiableMap(
                                        BookingEvent.ParticipantCanceled::participantId,
                                        Function.identity()));

        final var studentEvent = eventsByParticipant.get(student.id());
        assertEquals(slotId, studentEvent.slotId());
        assertEquals(ParticipantType.STUDENT, studentEvent.participantType());
        assertEquals(bookingId, studentEvent.bookingId());

        final var aircraftEvent = eventsByParticipant.get(aircraft.id());
        assertEquals(slotId, aircraftEvent.slotId());
        assertEquals(ParticipantType.AIRCRAFT, aircraftEvent.participantType());
        assertEquals(bookingId, aircraftEvent.bookingId());

        final var instructorEvent = eventsByParticipant.get(instructor.id());
        assertEquals(slotId, instructorEvent.slotId());
        assertEquals(ParticipantType.INSTRUCTOR, instructorEvent.participantType());
        assertEquals(bookingId, instructorEvent.bookingId());
    }

    @Test
    void testCancelBookingUpdatesState() {
        final var slotId = "2027-01-20-21";
        final var testKit = EventSourcedTestKit.of(slotId, BookingSlotEntity::new);

        final var student = new Participant("student", ParticipantType.STUDENT);
        final var instructor = new Participant("instructor", ParticipantType.INSTRUCTOR);
        final var aircraft = new Participant("aircraft", ParticipantType.AIRCRAFT);

        final var markSlotAvailable = testKit.method(BookingSlotEntity::markSlotAvailable);
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(student));
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(instructor));
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(aircraft));

        final var bookingId = "booking-1";
        final var bookCmd =
                new Command.BookReservation(
                        student.id(), aircraft.id(), instructor.id(), bookingId);
        testKit.method(BookingSlotEntity::bookSlot).invoke(bookCmd);

        final var result = testKit.method(BookingSlotEntity::cancelBooking).invoke(bookingId);
        final var slot = (Timeslot) result.getUpdatedState();
        assertNotNull(slot);

        final var bookings = slot.findBooking(bookingId);
        assertEquals(0, bookings.size(), "Booking should be removed");

        assertFalse(slot.isWaiting(student.id(), ParticipantType.STUDENT));
        assertFalse(slot.isWaiting(instructor.id(), ParticipantType.INSTRUCTOR));
        assertFalse(slot.isWaiting(aircraft.id(), ParticipantType.AIRCRAFT));
    }

    @Test
    void testCancelBookingFailsWhenNotFound() {
        final var slotId = "2027-01-20-22";
        final var testKit = EventSourcedTestKit.of(slotId, BookingSlotEntity::new);

        final var result =
                testKit.method(BookingSlotEntity::cancelBooking).invoke("nonexistent-booking");

        assertTrue(result.isError(), "Cancellation should fail");
        assertTrue(
                result.getError().contains("not found"), "Error should indicate booking not found");

        assertEquals(0, result.getAllEvents().size(), "No events should be emitted on failure");
    }

    @Test
    void testMarkSlotAvailableRejectsPastSlot() {
        final var slotId = "2020-01-01-10";
        final var testKit = EventSourcedTestKit.of(slotId, BookingSlotEntity::new);

        final var participant = new Participant("alice", ParticipantType.STUDENT);
        final var cmd = new Command.MarkSlotAvailable(participant);

        final var result = testKit.method(BookingSlotEntity::markSlotAvailable).invoke(cmd);

        assertTrue(result.isError());
        assertTrue(result.getError().contains("in the past"));
        assertEquals(0, result.getAllEvents().size(), "No events should be emitted");
    }

    @Test
    void testBookSlotRejectsPastSlot() {
        final var slotId = "2020-01-01-10";
        final var testKit = EventSourcedTestKit.of(slotId, BookingSlotEntity::new);

        final var cmd =
                new Command.BookReservation("student", "aircraft", "instructor", "booking-1");

        final var result = testKit.method(BookingSlotEntity::bookSlot).invoke(cmd);

        assertTrue(result.isError());
        assertTrue(result.getError().contains("in the past"));
        assertEquals(0, result.getAllEvents().size(), "No events should be emitted");
    }

    @Test
    void testMarkSlotAvailableIdempotent() {
        final var slotId = "2027-01-20-10";
        final var testKit = EventSourcedTestKit.of(slotId, BookingSlotEntity::new);

        final var participant = new Participant("alice", ParticipantType.STUDENT);
        final var cmd = new Command.MarkSlotAvailable(participant);

        final var markSlotAvailable = testKit.method(BookingSlotEntity::markSlotAvailable);
        markSlotAvailable.invoke(cmd);

        final var result = markSlotAvailable.invoke(cmd);

        assertEquals(done(), result.getReply());
        assertEquals(0, result.getAllEvents().size(), "No duplicate event should be emitted");
    }

    @Test
    void testUnmarkSlotAvailableIdempotent() {
        final var slotId = "2027-01-20-10";
        final var testKit = EventSourcedTestKit.of(slotId, BookingSlotEntity::new);

        final var participant = new Participant("alice", ParticipantType.STUDENT);
        final var cmd = new Command.UnmarkSlotAvailable(participant);

        final var result = testKit.method(BookingSlotEntity::unmarkSlotAvailable).invoke(cmd);

        assertEquals(done(), result.getReply());
        assertEquals(
                0,
                result.getAllEvents().size(),
                "No event should be emitted for non-available participant");
    }

    @Test
    void testGetSlotReturnsEmptyState() {
        final var slotId = "2027-01-20-23";
        final var testKit = EventSourcedTestKit.of(slotId, BookingSlotEntity::new);

        final var result = testKit.method(BookingSlotEntity::getSlot).invoke();
        final var slot = result.getReply();

        assertNotNull(slot);
        assertEquals(0, slot.available().size());
        assertEquals(0, slot.bookings().size());
    }

    @Test
    void testGetSlotReturnsAvailableParticipants() {
        final var slotId = "2027-01-21-08";
        final var testKit = EventSourcedTestKit.of(slotId, BookingSlotEntity::new);

        final var student = new Participant("student", ParticipantType.STUDENT);
        final var instructor = new Participant("instructor", ParticipantType.INSTRUCTOR);

        final var markSlotAvailable = testKit.method(BookingSlotEntity::markSlotAvailable);
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(student));
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(instructor));

        final var result = testKit.method(BookingSlotEntity::getSlot).invoke();
        final var slot = result.getReply();

        assertNotNull(slot);
        assertEquals(2, slot.available().size());
        assertTrue(slot.isWaiting(student.id(), ParticipantType.STUDENT));
        assertTrue(slot.isWaiting(instructor.id(), ParticipantType.INSTRUCTOR));
        assertEquals(0, slot.bookings().size());
    }

    @Test
    void testGetSlotReturnsBookings() {
        final var slotId = "2027-01-21-09";
        final var testKit = EventSourcedTestKit.of(slotId, BookingSlotEntity::new);

        final var student = new Participant("student", ParticipantType.STUDENT);
        final var instructor = new Participant("instructor", ParticipantType.INSTRUCTOR);
        final var aircraft = new Participant("aircraft", ParticipantType.AIRCRAFT);

        final var markSlotAvailable = testKit.method(BookingSlotEntity::markSlotAvailable);
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(student));
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(instructor));
        markSlotAvailable.invoke(new Command.MarkSlotAvailable(aircraft));

        final var bookingId = "booking-1";
        final var bookCmd =
                new Command.BookReservation(
                        student.id(), aircraft.id(), instructor.id(), bookingId);
        testKit.method(BookingSlotEntity::bookSlot).invoke(bookCmd);

        final var result = testKit.method(BookingSlotEntity::getSlot).invoke();
        final var slot = result.getReply();

        assertNotNull(slot);
        assertEquals(0, slot.available().size());
        assertEquals(3, slot.bookings().size());
        assertEquals(3, slot.findBooking(bookingId).size());
    }
}
