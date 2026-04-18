package org.eventhub.eventhub.dto.registration;

import jakarta.validation.constraints.NotNull;

/**
 * Kayıt isteği DTO.
 * Kullanıcı hangi etkinliğe, hangi bilet türüyle kayıt olmak istediğini bildirir.
 */
public record RegistrationRequestDto(
        @NotNull(message = "Etkinlik ID zorunludur")
        Long eventId,

        @NotNull(message = "Bilet türü ID zorunludur")
        Long ticketTierId
) {}
