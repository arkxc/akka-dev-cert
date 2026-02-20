package io.example.application;

import akka.javasdk.annotations.Component;
import akka.javasdk.annotations.Consume;
import akka.javasdk.annotations.Query;
import akka.javasdk.view.TableUpdater;
import akka.javasdk.view.View;
import io.example.application.ParticipantSlotEntity.Event;
import java.util.List;
import java.util.Optional;

@Component(id = "view-participant-slots")
public class ParticipantSlotsView extends View {

    @Consume.FromEventSourcedEntity(ParticipantSlotEntity.class)
    public static class ParticipantSlotsViewUpdater extends TableUpdater<SlotRow> {

        public Effect<SlotRow> onEvent(Event event) {
            return switch (event) {
                case Event.MarkedAvailable e ->
                        effects()
                                .updateRow(
                                        new SlotRow(
                                                e.slotId(),
                                                e.participantId(),
                                                e.participantType().name(),
                                                Optional.empty(),
                                                "available"));
                case Event.Booked e ->
                        effects()
                                .updateRow(
                                        new SlotRow(
                                                e.slotId(),
                                                e.participantId(),
                                                e.participantType().name(),
                                                Optional.of(e.bookingId()),
                                                "booked"));
                case Event.UnmarkedAvailable e -> effects().deleteRow();
                case Event.Canceled e -> effects().deleteRow();
            };
        }
    }

    public record SlotRow(
            String slotId,
            String participantId,
            String participantType,
            Optional<String> bookingId,
            String status) {}

    public record ParticipantStatusInput(String participantId, String status) {}

    public record SlotList(List<SlotRow> slots) {}

    @Query(
            """
               SELECT collect(slotId, participantId, participantType, bookingId, status) AS slots
               FROM view_participant_slots
               WHERE participantId = :participantId
            """)
    public QueryEffect<SlotList> getSlotsByParticipant(String participantId) {
        return queryResult();
    }

    @Query(
            """
               SELECT collect(slotId, participantId, participantType, bookingId, status) AS slots
               FROM view_participant_slots
               WHERE participantId = :participantId AND status = :status
            """)
    public QueryEffect<SlotList> getSlotsByParticipantAndStatus(ParticipantStatusInput input) {
        return queryResult();
    }
}
