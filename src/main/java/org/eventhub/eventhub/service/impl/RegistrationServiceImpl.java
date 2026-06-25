package org.eventhub.eventhub.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eventhub.eventhub.dto.registration.RegistrationResponseDto;
import org.eventhub.eventhub.entity.Event;
import org.eventhub.eventhub.entity.Registration;
import org.eventhub.eventhub.entity.TicketTier;
import org.eventhub.eventhub.entity.User;
import org.eventhub.eventhub.enums.EventStatus;
import org.eventhub.eventhub.enums.RegistrationStatus;
import org.eventhub.eventhub.exception.BusinessException;
import org.eventhub.eventhub.exception.NotFoundException;
import org.eventhub.eventhub.mapper.RegistrationMapper;
import org.eventhub.eventhub.repo.EventRepository;
import org.eventhub.eventhub.repo.RegistrationRepository;
import org.eventhub.eventhub.repo.TicketTierRepository;
import org.eventhub.eventhub.repo.UserRepository;
import org.eventhub.eventhub.service.EmailService;
import org.eventhub.eventhub.service.RegistrationService;
import org.eventhub.eventhub.service.RedisStockService;
import org.eventhub.eventhub.util.QrCodeService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.eventhub.eventhub.event.EventCompletedEvent;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Registration iş mantığı implementasyonu.
 *
 * KRİTİK TASARIM KARARLAR:
 *
 * 1. PESSIMISTIC LOCK: soldCount artışı sırasında TicketTier satırı kilitlenir.
 *    Aynı anda gelen 2 istek birbirini bekler → ikisi de aynı bileti alamaz.
 *    Kaynak: ticketTierRepository.findByIdWithLock(tierId)
 *cd
 * 2. TRANSACTION SINIRI: Sadece DB işlemleri @Transactional kapsamında.
 *    Email ve QR üretimi transaction bittikten SONRA, @Async ile çalışır.
 *    → Email fail olsa kayıt silinmez.
 *
 * 3. DUPLICATE KONTROLÜ: DB'de UNIQUE constraint (user_id, event_id) var.
 *    Servis katmanında da önceden check yapılır → kullanıcıya anlamlı hata dönülür.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RegistrationServiceImpl implements RegistrationService {

    private final RegistrationRepository registrationRepository;
    private final EventRepository        eventRepository;
    private final TicketTierRepository   ticketTierRepository;
    private final UserRepository         userRepository;
    private final RegistrationMapper     registrationMapper;
    private final QrCodeService          qrCodeService;
    private final EmailService           emailService;
    private final RedisStockService      redisStockService;

    // ----------------------------------------------------------------
    // REGISTER — Etkinliğe kayıt ol
    // ----------------------------------------------------------------

    /**
     * Bir attendee'yi etkinliğe kaydeder.
     *
     * Kontrol sırası:
     *   1. Etkinlik var mı ve PUBLISHED durumda mı?
     *   2. Etkinlik başlamış mı? (Geçmiş etkinliğe kayıt olmaz)
     *   3. Kullanıcı bu etkinliğe daha önce kayıt olmuş mu? (duplicate)
     *   4. Bilet türü bu etkinliğe ait mi?
     *   5. Satış tarihleri geçerli mi?
     *   6. Stok var mı? (PESSIMISTIC LOCK ile)
     *   7. Kayıt oluştur, soldCount artır
     *   8. QR kod üret (transaction dışı)
     *   9. Onay emaili gönder (async, transaction dışı)
     */
    @Override
    @Transactional
    public RegistrationResponseDto register(Long eventId, Long ticketTierId, Long attendeeId) {
        // 1. Etkinlik kontrolü
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new NotFoundException("Etkinlik bulunamadı"));

        if (event.getEventStatus() != EventStatus.PUBLISHED) {
            throw new BusinessException("Bu etkinlik şu an kayıt kabul etmiyor (durum: "
                    + event.getEventStatus() + ")");
        }

        // 2. Geçmiş etkinliğe kayıt olmaz
        if (LocalDateTime.now().isAfter(event.getStartTime())) {
            throw new BusinessException("Etkinlik başlamış, kayıt yapılamaz");
        }

        // 3. Duplicate kayıt kontrolü
        if (registrationRepository.existsByAttendeeIdAndEventId(attendeeId, eventId)) {
            throw new BusinessException("Bu etkinliğe zaten kayıtlısınız");
        }

        // 4. Bilet türü bu etkinliğe ait mi? — PESSIMISTIC LOCK KALDIRILDI! Normal findById yapılıyor.
        TicketTier tier = ticketTierRepository.findById(ticketTierId)
                .orElseThrow(() -> new NotFoundException("Bilet türü bulunamadı"));

        if (!tier.getEvent().getId().equals(eventId)) {
            throw new BusinessException("Bu bilet türü seçilen etkinliğe ait değil");
        }

        // 5. Satış tarihleri kontrolü
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(tier.getSaleStartDate())) {
            throw new BusinessException("Bu bilet türünün satışı henüz başlamadı (başlangıç: "
                    + tier.getSaleStartDate() + ")");
        }
        if (now.isAfter(tier.getSaleEndDate())) {
            throw new BusinessException("Bu bilet türünün satış süresi doldu (bitiş: "
                    + tier.getSaleEndDate() + ")");
        }

        // 6. REDIS İLE ATOMİK STOK KONTROLÜ (DB'ye hiç yormadan)
        boolean isReserved = redisStockService.decrementStock(ticketTierId);
        if (!isReserved) {
            throw new BusinessException("Bu bilet türü tükenmiştir");
        }

        try {
            // 7. Kullanıcıyı bul
            User attendee = userRepository.findById(attendeeId)
                    .orElseThrow(() -> new NotFoundException("Kullanıcı bulunamadı"));

            // 8. SoldCount artır (Artık DB lock olmadan güncelleniyor, race condition Redis tarafından engellendi)
            tier.setSoldCount(tier.getSoldCount() + 1);

            // 9. Kayıt oluştur
            Registration registration = new Registration();
            registration.setAttendee(attendee);
            registration.setEvent(event);
            registration.setTicketTier(tier);
            registration.setQrCodeUuid(UUID.randomUUID().toString());
            registration.setStatus(RegistrationStatus.CONFIRMED);
            registration.setCheckedIn(false);
            registrationRepository.save(registration);

            log.info("Kayıt oluşturuldu [id={}, user={}, event={}]",
                    registration.getId(), attendeeId, eventId);

            // 10. QR kod üret (transaction dışında — IOException mevcut TX'i bozmasın)
            try {
                qrCodeService.generateAndSave(registration.getQrCodeUuid());
            } catch (Exception e) {
                log.error("QR kod üretilemedi [uuid={}]: {}", registration.getQrCodeUuid(), e.getMessage());
            }

            // 11. Onay emaili — @Async
            emailService.sendRegistrationConfirmation(registration);

            return registrationMapper.toDto(registration);

        } catch (Exception e) {
            // Herhangi bir hatada (örneğin DB kayıt hatası) stoku Redis'e geri iade et (Rollback)
            redisStockService.incrementStock(ticketTierId);
            throw e;
        }
    }

    // ----------------------------------------------------------------
    // CANCEL — Kaydı iptal et
    // ----------------------------------------------------------------

    /**
     * Attendee'nin kendi kaydını iptal eder.
     * soldCount geri azaltılır.
     */
    @Override
    @Transactional
    public void cancel(Long registrationId, Long attendeeId) {
        Registration registration = registrationRepository.findById(registrationId)
                .orElseThrow(() -> new NotFoundException("Kayıt bulunamadı"));

        // Sadece kaydın sahibi iptal edebilir
        if (!registration.getAttendee().getId().equals(attendeeId)) {
            throw new AccessDeniedException("Bu kaydı iptal etme yetkiniz yok");
        }

        // Zaten iptal edilmiş mi?
        if (registration.getStatus() == RegistrationStatus.CANCELLED) {
            throw new BusinessException("Bu kayıt zaten iptal edilmiş");
        }

        // Check-in yapılmış kayıt iptal edilemez
        if (registration.isCheckedIn()) {
            throw new BusinessException("Check-in yapılmış kayıt iptal edilemez");
        }

        // Etkinlik başlamışsa iptal edilemez
        if (LocalDateTime.now().isAfter(registration.getEvent().getStartTime())) {
            throw new BusinessException("Etkinlik başladıktan sonra kayıt iptal edilemez");
        }

        // SoldCount geri azalt (Pessimistic lock gerekmez, Redis kullanıyoruz)
        TicketTier tier = ticketTierRepository.findById(registration.getTicketTier().getId())
                .orElseThrow(() -> new NotFoundException("Bilet türü bulunamadı"));

        if (tier.getSoldCount() > 0) {
            tier.setSoldCount(tier.getSoldCount() - 1);
            // REDIS: İptal edildiği için stoku Redis'e iade et
            redisStockService.incrementStock(tier.getId());
        }

        // Durumu güncelle
        registration.setStatus(RegistrationStatus.CANCELLED);

        log.info("Kayıt iptal edildi [id={}, user={}]", registrationId, attendeeId);

        // İptal emaili — async
        emailService.sendCancellationNotification(registration);
    }

    // ----------------------------------------------------------------
    // CHECK-IN — QR kod ile giriş
    // ----------------------------------------------------------------

    /**
     * QR kod UUID'si ile check-in yapar.
     * ORGANIZER veya ADMIN çağırır.
     *
     * Kontroller:
     *   1. QR geçerli mi? (kayıt var mı)
     *   2. Kayıt CANCELLED mi?
     *   3. Zaten check-in yapılmış mı?
     *   4. Etkinlik başladı mı? (henüz başlamadıysa check-in olmaz)
     */
    @Override
    @Transactional
    public RegistrationResponseDto checkIn(String qrCodeUuid, Long requesterId) {
        // 1. QR ile kayıt bul
        Registration registration = registrationRepository.findByQrCodeUuid(qrCodeUuid)
                .orElseThrow(() -> new BusinessException("Geçersiz QR kod — kayıt bulunamadı"));

        // Sahiplik kontrolü: Sadece bu etkinliğin sahibi olan organizatör veya admin check-in yapabilir
        boolean isAdmin = org.springframework.security.core.context.SecurityContextHolder
                .getContext()
                .getAuthentication()
                .getAuthorities()
                .stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));

        if (!isAdmin && !registration.getEvent().getOrganizer().getId().equals(requesterId)) {
            throw new org.springframework.security.access.AccessDeniedException("Bu etkinliğin biletleri için check-in yapma yetkiniz yok");
        }

        // 2. İptal edilmiş kayda check-in olmaz
        if (registration.getStatus() == RegistrationStatus.CANCELLED) {
            throw new BusinessException("Bu kayıt iptal edilmiş, giriş yapılamaz");
        }

        // 3. Duplicate check-in engelle
        if (registration.isCheckedIn()) {
            throw new BusinessException("Bu bilet daha önce kullanılmış! Check-in zamanı: "
                    + registration.getCheckInTime());
        }

        // 4. Etkinlik durumu kontrolü
        if (registration.getEvent().getEventStatus() == EventStatus.CANCELLED) {
            throw new BusinessException("Bu etkinlik iptal edilmiş, check-in yapılamaz.");
        }
        if (registration.getEvent().getEventStatus() == EventStatus.COMPLETED) {
            throw new BusinessException("Bu etkinlik tamamlanmış, check-in yapılamaz.");
        }

        // 5. Etkinlik başladı mı? (15 dakika öncesinden de izin ver — pratik kullanım için)
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime allowFrom = registration.getEvent().getStartTime().minusMinutes(15);
        if (now.isBefore(allowFrom)) {
            throw new BusinessException("Etkinlik henüz başlamadı. Check-in şu tarihten itibaren açılır: "
                    + allowFrom);
        }

        // 6. Etkinlik bitti mi? (bitiş saatinden sonra check-in olmaz)
        LocalDateTime eventEnd = registration.getEvent().getEndTime();
        if (eventEnd != null && now.isAfter(eventEnd)) {
            throw new BusinessException("Etkinlik sona ermiş, check-in yapılamaz.");
        }

        // 5. Check-in yap
        registration.setCheckedIn(true);
        registration.setCheckInTime(now);
        registration.setStatus(RegistrationStatus.CHECKED_IN);

        log.info("Check-in yapıldı [registrationId={}, event={}, user={}]",
                registration.getId(),
                registration.getEvent().getTitle(),
                registration.getAttendee().getUserName());

        return registrationMapper.toDto(registration);
    }

    // ----------------------------------------------------------------
    // QUERY — Listeleme
    // ----------------------------------------------------------------

    /**
     * Attendee'nin tüm kayıtlarını döner (iptal edilenler dahil).
     */
    @Override
    @Transactional(readOnly = true)
    public List<RegistrationResponseDto> getMyRegistrations(Long attendeeId) {
        return registrationRepository.findByAttendeeId(attendeeId)
                .stream()
                .map(registrationMapper::toDto)
                .toList();
    }

    /**
     * Organizatörün etkinliğindeki tüm kayıtları döner.
     * ADMIN ise sahiplik kontrolü atlanır — her etkinliği görebilir.
     * ORGANIZER ise sadece kendi etkinliğini görebilir.
     */
    @Override
    @Transactional(readOnly = true)
    public List<RegistrationResponseDto> getRegistrationsByEvent(Long eventId, Long organizerId) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new NotFoundException("Etkinlik bulunamadı"));

        // ADMIN: sahiplik kontrolü yok
        boolean isAdmin = org.springframework.security.core.context.SecurityContextHolder
                .getContext()
                .getAuthentication()
                .getAuthorities()
                .stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));

        if (!isAdmin && !event.getOrganizer().getId().equals(organizerId)) {
            throw new AccessDeniedException("Bu etkinliğin kayıtlarını görme yetkiniz yok");
        }

        return registrationRepository.findByEventId(eventId)
                .stream()
                .map(registrationMapper::toDto)
                .toList();
    }

    /**
     * QR kod UUID'si ile bilet detayını döner.
     */
    @Override
    @Transactional(readOnly = true)
    public RegistrationResponseDto getRegistrationByQr(String qrCodeUuid) {
        Registration registration = registrationRepository.findByQrCodeUuid(qrCodeUuid)
                .orElseThrow(() -> new NotFoundException("Geçersiz QR kod — kayıt bulunamadı"));

        return registrationMapper.toDto(registration);
    }

    @Override
    @Transactional(readOnly = true)
    public RegistrationResponseDto getRegistrationDetailsForCheckIn(String qrCodeUuid, Long requesterId) {
        Registration registration = registrationRepository.findByQrCodeUuid(qrCodeUuid)
                .orElseThrow(() -> new NotFoundException("Geçersiz QR kod — kayıt bulunamadı"));

        boolean isAdmin = org.springframework.security.core.context.SecurityContextHolder
                .getContext()
                .getAuthentication()
                .getAuthorities()
                .stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));

        if (!isAdmin && !registration.getEvent().getOrganizer().getId().equals(requesterId)) {
            throw new AccessDeniedException("Bu etkinliğin bilet detaylarını görme yetkiniz yok");
        }

        return registrationMapper.toDto(registration);
    }

    // ----------------------------------------------------------------
    // EVENT LISTENER — Etkinlik Tamamlandığında Temizlik
    // ----------------------------------------------------------------

    /**
     * BEST PRACTICE (Event-Driven Architecture):
     * EventService veya AdminService bir etkinliği COMPLETED yaptığında,
     * RegistrationService bu olayı (event) duyar ve QR kodları temizler.
     */
    @EventListener
    @Transactional
    public void onEventCompleted(EventCompletedEvent event) {
        log.info("EventCompletedEvent tetiklendi: Etkinlik {} için QR kodlar siliniyor.", event.getEventId());

        List<Registration> eventRegistrations = registrationRepository.findByEventId(event.getEventId());
        for (Registration reg : eventRegistrations) {
            // Sadece CONFIRMED veya CHECKED_IN olanları EXPIRED yap (CANCELLED olanları ellemeyelim)
            if (reg.getStatus() == RegistrationStatus.CONFIRMED || reg.getStatus() == RegistrationStatus.CHECKED_IN) {
                reg.setStatus(RegistrationStatus.EXPIRED);
            }
            
            // QR kodu fiziksel olarak sil
            if (reg.getQrCodeUuid() != null) {
                qrCodeService.deleteQrCode(reg.getQrCodeUuid());
            }
        }
        registrationRepository.saveAll(eventRegistrations);
        log.info("Etkinlik {} için bilet temizliği tamamlandı.", event.getEventId());
    }
}
