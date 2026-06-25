package org.eventhub.eventhub.service;

import org.eventhub.eventhub.dto.registration.RegistrationResponseDto;

import java.util.List;

/**
 * Registration (kayıt) iş mantığı arayüzü.
 *
 * Temel sorumluluklar:
 * - Etkinliğe kayıt ol (stok/duplicate/tarih/kapasite kontrolü)
 * - Kaydı iptal et
 * - QR kod ile check-in yap
 * - Kullanıcının kendi kayıtlarını listele
 * - Organizatörün etkinliğine ait kayıtları listele
 */
public interface RegistrationService {

    /**
     * Attendee'yi belirtilen etkinliğe ve bilet türüne kayıt eder.
     *
     * @param eventId      Kayıt yapılacak etkinlik
     * @param ticketTierId Seçilen bilet türü
     * @param attendeeId   Kayıt yaptıran kullanıcı (JWT'den gelir)
     * @return Oluşturulan kayıt bilgileri
     */
    RegistrationResponseDto register(Long eventId, Long ticketTierId, Long attendeeId);

    /**
     * Mevcut bir kaydı iptal eder.
     * Sadece kaydın sahibi iptal edebilir.
     *
     * @param registrationId İptal edilecek kayıt
     * @param attendeeId     İşlemi yapan kullanıcı (JWT'den gelir)
     */
    void cancel(Long registrationId, Long attendeeId);

    /**
     * QR kod UUID'si ile check-in yapar.
     * ORGANIZER veya ADMIN yetkisi gerektirir.
     *
     * @param qrCodeUuid QR koddan okunan UUID
     * @param requesterId İstekte bulunan kullanıcının ID'si
     * @return Güncellenmiş kayıt bilgileri
     */
    RegistrationResponseDto checkIn(String qrCodeUuid, Long requesterId);

    /**
     * Giriş yapan attendee'nin tüm kayıtlarını döner.
     *
     * @param attendeeId Kullanıcı ID (JWT'den gelir)
     * @return Kayıt listesi
     */
    List<RegistrationResponseDto> getMyRegistrations(Long attendeeId);

    /**
     * Organizatörün etkinliğindeki tüm kayıtları döner.
     * Organizatör sadece kendi etkinliğinin kayıtlarını görebilir.
     *
     * @param eventId     Sorgulanacak etkinlik
     * @param organizerId Organizatör ID (JWT'den gelir — sahiplik kontrolü için)
     * @return Kayıt listesi
     */
    List<RegistrationResponseDto> getRegistrationsByEvent(Long eventId, Long organizerId);

    /**
     * QR kod UUID'si ile bilet detayını döner.
     * Bu endpoint public olarak erişilebilir olacak.
     *
     * @param qrCodeUuid QR kod UUID'si
     * @return Kayıt bilgisi
     */
    RegistrationResponseDto getRegistrationByQr(String qrCodeUuid);

    /**
     * Güvenli check-in sorgulama metodu.
     * Sadece ORGANIZER ve ADMIN erişebilir.
     *
     * @param qrCodeUuid QR kod UUID'si
     * @param requesterId İstekte bulunan kullanıcının ID'si
     * @return Kayıt bilgisi (Katılımcı detayları dahil)
     */
    RegistrationResponseDto getRegistrationDetailsForCheckIn(String qrCodeUuid, Long requesterId);
}
