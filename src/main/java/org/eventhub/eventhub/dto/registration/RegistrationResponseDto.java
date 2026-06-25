package org.eventhub.eventhub.dto.registration;

import com.fasterxml.jackson.annotation.JsonFormat;
import org.eventhub.eventhub.enums.EventStatus;
import org.eventhub.eventhub.enums.RegistrationStatus;
import org.eventhub.eventhub.enums.TicketType;


import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Kayıt işlemi yanıtı.
 * Entity bilgilerini düz field olarak döner — entity asla expose edilmez.
 */
public record RegistrationResponseDto(
        Long id,
        Long eventId,
        String eventTitle,

        @JsonFormat(pattern = "yyyy-MM-dd HH:mm")
        LocalDateTime eventStartTime,

        String eventLocation,
        String eventImagePath,
        EventStatus eventStatus,


        Long ticketTierId,
        TicketType ticketType,
        BigDecimal price,

        String qrCodeUuid,

        RegistrationStatus status,
        boolean checkedIn,

        String attendeeName,
        String attendeeEmail,

        @JsonFormat(pattern = "yyyy-MM-dd HH:mm")
        LocalDateTime checkInTime,

        @JsonFormat(pattern = "yyyy-MM-dd HH:mm")
        LocalDateTime registrationDate
) {}
