package org.eventhub.eventhub.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eventhub.eventhub.dto.registration.RegistrationRequestDto;
import org.eventhub.eventhub.dto.registration.RegistrationResponseDto;
import org.eventhub.eventhub.service.RegistrationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;

/**
 * Registration (kayıt/bilet) endpoint'leri.
 *
 * Yetki Özeti:
 *   POST   /api/registrations              → ATTENDEE (kayıt ol)
 *   DELETE /api/registrations/{id}         → ATTENDEE (kendi kaydını iptal et)
 *   POST   /api/registrations/check-in     → ORGANIZER, ADMIN (QR ile giriş)
 *   GET    /api/registrations/my           → ATTENDEE (kendi kayıtlarım)
 *   GET    /api/registrations/event/{id}   → ORGANIZER, ADMIN (etkinlikteki tüm kayıtlar)
 */
@Slf4j
@RestController
@RequestMapping("/api/registrations")
@RequiredArgsConstructor
public class RegistrationController {

    private final RegistrationService registrationService;

    // ----------------------------------------------------------------
    // ATTENDEE — Etkinliğe kayıt ol
    // ----------------------------------------------------------------

    /**
     * Giriş yapan ATTENDEE'yi istenen etkinliğe kaydeder.
     *
     * Request body:
     *   { "eventId": 1, "ticketTierId": 2 }
     *
     * Response: 201 Created + kayıt detayı
     */
    @PostMapping
    @PreAuthorize("hasRole('ATTENDEE')")
    public ResponseEntity<RegistrationResponseDto> register(
            @Valid @RequestBody RegistrationRequestDto request,
            Principal principal) {

        Long attendeeId = Long.valueOf(principal.getName());
        log.info("Kayıt isteği [user={}, event={}, tier={}]",
                attendeeId, request.eventId(), request.ticketTierId());

        RegistrationResponseDto response =
                registrationService.register(request.eventId(), request.ticketTierId(), attendeeId);

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    // ----------------------------------------------------------------
    // ATTENDEE — Kendi kaydını iptal et
    // ----------------------------------------------------------------

    /**
     * ATTENDEE kendi kaydını iptal eder.
     * Başka birinin kaydını iptal edemez (service katmanında kontrol edilir).
     *
     * Response: 204 No Content
     */
    @DeleteMapping("/{registrationId}")
    @PreAuthorize("hasRole('ATTENDEE')")
    public ResponseEntity<Void> cancel(
            @PathVariable Long registrationId,
            Principal principal) {

        Long attendeeId = Long.valueOf(principal.getName());
        log.info("Kayıt iptal isteği [user={}, registration={}]", attendeeId, registrationId);

        registrationService.cancel(registrationId, attendeeId);
        return ResponseEntity.noContent().build();
    }

    // ----------------------------------------------------------------
    // ORGANIZER / ADMIN — QR ile check-in
    // ----------------------------------------------------------------

    /**
     * QR kodu okuyarak check-in yapar.
     * ORGANIZER kendi etkinliği için, ADMIN hepsi için.
     *
     * Request param: ?qrCode=<uuid>
     * Response: 200 OK + güncellenmiş kayıt
     */
    @PostMapping("/check-in")
    @PreAuthorize("hasRole('ORGANIZER') or hasRole('ADMIN')")
    public ResponseEntity<RegistrationResponseDto> checkIn(
            @RequestParam String qrCode,
            Principal principal) {

        Long requesterId = Long.valueOf(principal.getName());
        log.info("Check-in isteği [qrCode={}, requesterId={}]", qrCode, requesterId);
        return ResponseEntity.ok(registrationService.checkIn(qrCode, requesterId));
    }

    /**
     * Güvenli check-in sorgulama endpoint'i.
     * Sadece ORGANIZER ve ADMIN erişebilir, katılımcı bilgileri (ad/soyad/e-posta) döner.
     */
    @GetMapping("/check-in/details/{qrCodeUuid}")
    @PreAuthorize("hasRole('ORGANIZER') or hasRole('ADMIN')")
    public ResponseEntity<RegistrationResponseDto> getRegistrationDetailsForCheckIn(
            @PathVariable String qrCodeUuid,
            Principal principal) {
        Long requesterId = Long.valueOf(principal.getName());
        log.info("Check-in detay isteği [qrCodeUuid={}, requesterId={}]", qrCodeUuid, requesterId);
        return ResponseEntity.ok(registrationService.getRegistrationDetailsForCheckIn(qrCodeUuid, requesterId));
    }

    // ----------------------------------------------------------------
    // ATTENDEE — Kendi kayıtlarını listele
    // ----------------------------------------------------------------

    /**
     * Giriş yapan ATTENDEE'nin tüm kayıtlarını döner.
     * İptal edilenler de dahildir.
     *
     * Response: 200 OK + kayıt listesi
     */
    @GetMapping("/my")
    @PreAuthorize("hasRole('ATTENDEE')")
    public ResponseEntity<List<RegistrationResponseDto>> getMyRegistrations(
            Principal principal) {

        Long attendeeId = Long.valueOf(principal.getName());
        return ResponseEntity.ok(registrationService.getMyRegistrations(attendeeId));
    }

    // ----------------------------------------------------------------
    // ORGANIZER / ADMIN — Etkinliğin kayıt listesi
    // ----------------------------------------------------------------

    /**
     * Belirtilen etkinliğin tüm kayıtlarını döner.
     * ORGANIZER sadece kendi etkinliğini görebilir (service katmanında kontrol edilir).
     * ADMIN tüm etkinlikleri görebilir — organizerId olarak null geçilir, service atlar.
     *
     * Response: 200 OK + kayıt listesi
     */
    @GetMapping("/event/{eventId}")
    @PreAuthorize("hasRole('ORGANIZER') or hasRole('ADMIN')")
    public ResponseEntity<List<RegistrationResponseDto>> getEventRegistrations(
            @PathVariable Long eventId,
            Principal principal) {

        Long requesterId = Long.valueOf(principal.getName());
        return ResponseEntity.ok(
                registrationService.getRegistrationsByEvent(eventId, requesterId)
        );
    }

    // ----------------------------------------------------------------
    // PUBLIC — QR okutarak bilet detayını gör
    // ----------------------------------------------------------------

    /**
     * Sadece QR kod UUID'si ile biletin ve etkinliğin detaylarını döner.
     * Bu endpoint herkese açıktır.
     */
    @GetMapping("/qr/{qrCodeUuid}")
    public ResponseEntity<RegistrationResponseDto> getRegistrationByQr(@PathVariable String qrCodeUuid) {
        log.info("QR bilet bilgisi istendi [qrCodeUuid={}]", qrCodeUuid);
        return ResponseEntity.ok(registrationService.getRegistrationByQr(qrCodeUuid));
    }
}
