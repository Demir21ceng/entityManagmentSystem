package org.eventhub.eventhub.mapper;

import org.eventhub.eventhub.dto.registration.RegistrationResponseDto;
import org.eventhub.eventhub.entity.Registration;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * Registration entity → DTO dönüşümü.
 * MapStruct otomatik implement eder; Spring bean olarak inject edilebilir.
 */
@Mapper(componentModel = "spring")
public interface RegistrationMapper {

    @Mapping(target = "eventId",          source = "event.id")
    @Mapping(target = "eventTitle",       source = "event.title")
    @Mapping(target = "eventStartTime",   source = "event.startTime")
    @Mapping(target = "eventLocation",    source = "event.location")
    @Mapping(target = "eventImagePath",   source = "event.imagePath")
    @Mapping(target = "eventStatus",      source = "event.eventStatus")
    @Mapping(target = "ticketTierId",     source = "ticketTier.id")

    @Mapping(target = "ticketType",       source = "ticketTier.ticketType")
    @Mapping(target = "price",            source = "ticketTier.price")
    @Mapping(target = "checkedIn",        source = "checkedIn")
    @Mapping(target = "attendeeName",     source = "attendee.userName")
    @Mapping(target = "attendeeEmail",    source = "attendee.email")
    RegistrationResponseDto toDto(Registration registration);
}
