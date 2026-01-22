package io.example.application;

import akka.javasdk.annotations.Component;
import akka.javasdk.annotations.Consume;
import akka.javasdk.annotations.Query;
import akka.javasdk.view.TableUpdater;
import akka.javasdk.view.View;
import io.example.application.ParticipantSlotEntity.Event;
import java.util.List;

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
                                                null,
                                                "available"));
                case Event.UnmarkedAvailable e ->
                        effects()
                                .updateRow(
                                        new SlotRow(
                                                e.slotId(),
                                                e.participantId(),
                                                e.participantType().name(),
                                                null,
                                                "unavailable"));
                case Event.Booked e ->
                        effects()
                                .updateRow(
                                        new SlotRow(
                                                e.slotId(),
                                                e.participantId(),
                                                e.participantType().name(),
                                                e.bookingId(),
                                                "booked"));
                case Event.Canceled e -> effects().deleteRow();
            };
        }
    }

    public record SlotRow(
            String slotId,
            String participantId,
            String participantType,
            String bookingId,
            String status) {}

    public record ParticipantStatusInput(String participantId, String status) {}

    public record SlotList(List<SlotRow> slots) {}

    @Query(
            """
               SELECT slotId, participantId, participantType, bookingId, status
               FROM view_participant_slots
               WHERE participantId = :participantId
            """)
    public QueryEffect<SlotList> getSlotsByParticipant(String participantId) {
        return queryResult();
    }

    @Query(
            """
               SELECT slotId, participantId, participantType, bookingId, status
               FROM view_participant_slots
               WHERE participantId = :participantId AND status = :status
            """)
    public QueryEffect<SlotList> getSlotsByParticipantAndStatus(ParticipantStatusInput input) {
        return queryResult();
    }
}
