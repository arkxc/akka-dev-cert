package io.example.api;

import akka.http.javadsl.model.HttpResponse;
import akka.javasdk.annotations.Acl;
import akka.javasdk.annotations.http.Delete;
import akka.javasdk.annotations.http.Get;
import akka.javasdk.annotations.http.HttpEndpoint;
import akka.javasdk.annotations.http.Post;
import akka.javasdk.client.ComponentClient;
import akka.javasdk.http.AbstractHttpEndpoint;
import akka.javasdk.http.HttpException;
import akka.javasdk.http.HttpResponses;
import io.example.application.BookingSlotEntity;
import io.example.application.FlightConditionsAgent;
import io.example.application.ParticipantSlotsView;
import io.example.application.ParticipantSlotsView.SlotList;
import io.example.domain.Participant;
import io.example.domain.Participant.ParticipantType;
import io.example.domain.Timeslot;
import io.example.utils.TimeSlotIdUtils;
import java.time.LocalDateTime;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Acl(allow = @Acl.Matcher(principal = Acl.Principal.INTERNET))
@HttpEndpoint("/flight")
public class FlightEndpoint extends AbstractHttpEndpoint {
    private final Logger log = LoggerFactory.getLogger(FlightEndpoint.class);

    private final ComponentClient componentClient;

    public FlightEndpoint(ComponentClient componentClient) {
        this.componentClient = componentClient;
    }

    // Creates a new booking. All three identified participants will
    // be considered booked for the given timeslot, if they are all
    // "available" at the time of booking.
    @Post("/bookings/{slotId}")
    public HttpResponse createBooking(String slotId, BookingRequest request) {
        validateTimeSlotId(slotId, false);

        log.info("Creating booking for slot {}: {}", slotId, request);

        final var flightConditions =
                componentClient
                        .forAgent()
                        .inSession(UUID.randomUUID().toString())
                        .method(FlightConditionsAgent::query)
                        .invoke(slotId);

        if (!flightConditions.meetsRequirements()) {
            final var error =
                    "The time slot '%s' does not meet the requirements for flying"
                            .formatted(slotId);
            log.warn(error);
            return HttpResponses.badRequest(error);
        }

        final var reservation =
                new BookingSlotEntity.Command.BookReservation(
                        request.studentId(),
                        request.aircraftId(),
                        request.instructorId(),
                        request.bookingId());

        componentClient
                .forEventSourcedEntity(slotId)
                .method(BookingSlotEntity::bookSlot)
                .invoke(reservation);

        return HttpResponses.created();
    }

    // Cancels an existing booking. Note that both the slot
    // ID and the booking ID are required.
    @Delete("/bookings/{slotId}/{bookingId}")
    public HttpResponse cancelBooking(String slotId, String bookingId) {
        validateTimeSlotId(slotId, true);

        log.info("Canceling booking id {}", bookingId);

        componentClient
                .forEventSourcedEntity(slotId)
                .method(BookingSlotEntity::cancelBooking)
                .invoke(bookingId);

        return HttpResponses.ok();
    }

    // Retrieves all slots in which a given participant has the supplied status.
    // Used to retrieve bookings and slots in which the participant is available
    @Get("/slots/{participantId}/{status}")
    public SlotList slotsByStatus(String participantId, String status) {
        final var input = new ParticipantSlotsView.ParticipantStatusInput(participantId, status);

        return componentClient
                .forView()
                .method(ParticipantSlotsView::getSlotsByParticipantAndStatus)
                .invoke(input);
    }

    // Returns the internal availability state for a given slot
    @Get("/availability/{slotId}")
    public Timeslot getSlot(String slotId) {
        validateTimeSlotId(slotId, true);

        return componentClient
                .forEventSourcedEntity(slotId)
                .method(BookingSlotEntity::getSlot)
                .invoke();
    }

    // Indicates that the supplied participant is available for booking
    // within the indicated time slot
    @Post("/availability/{slotId}")
    public HttpResponse markAvailable(String slotId, AvailabilityRequest request) {
        validateTimeSlotId(slotId, false);

        ParticipantType participantType;

        try {
            participantType =
                    ParticipantType.valueOf(request.participantType().trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            log.warn("Bad participant type {}", request.participantType());
            throw HttpException.badRequest("invalid participant type");
        }

        log.info("Marking timeslot available for entity {}", slotId);

        final var participant = new Participant(request.participantId(), participantType);

        componentClient
                .forEventSourcedEntity(slotId)
                .method(BookingSlotEntity::markSlotAvailable)
                .invoke(new BookingSlotEntity.Command.MarkSlotAvailable(participant));

        return HttpResponses.ok();
    }

    // Unmarks a slot as available for the given participant.
    @Delete("/availability/{slotId}")
    public HttpResponse unmarkAvailable(String slotId, AvailabilityRequest request) {
        validateTimeSlotId(slotId, true);

        ParticipantType participantType;
        try {
            participantType =
                    ParticipantType.valueOf(request.participantType().trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            log.warn("Bad participant type {}", request.participantType());
            throw HttpException.badRequest("invalid participant type");
        }

        final var participant = new Participant(request.participantId(), participantType);

        componentClient
                .forEventSourcedEntity(slotId)
                .method(BookingSlotEntity::unmarkSlotAvailable)
                .invoke(new BookingSlotEntity.Command.UnmarkSlotAvailable(participant));

        return HttpResponses.ok();
    }

    // Public API representation of a booking request
    public record BookingRequest(
            String studentId, String aircraftId, String instructorId, String bookingId) {}

    // Public API representation of an availability mark/unmark request
    public record AvailabilityRequest(String participantId, String participantType) {}

    private void validateTimeSlotId(String timeSlotId, boolean allowPastSlot) {
        if (!TimeSlotIdUtils.isValid(timeSlotId)) {
            throw HttpException.badRequest("Invalid time slot ID: '%s'".formatted(timeSlotId));
        }

        if (!allowPastSlot && TimeSlotIdUtils.startedAt(timeSlotId).isBefore(LocalDateTime.now())) {
            throw HttpException.badRequest("Time slot '%s' is in the past".formatted(timeSlotId));
        }
    }
}
