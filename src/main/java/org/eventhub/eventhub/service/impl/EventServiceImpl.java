package org.eventhub.eventhub.service.impl;

import lombok.RequiredArgsConstructor;
import org.eventhub.eventhub.dto.event.EventCreateRequestDto;
import org.eventhub.eventhub.dto.event.EventResponseDto;
import org.eventhub.eventhub.dto.event.EventSummaryResponseDto;
import org.eventhub.eventhub.dto.event.EventUpdateRequestDto;
import org.eventhub.eventhub.entity.Category;
import org.eventhub.eventhub.entity.Event;
import org.eventhub.eventhub.entity.User;
import org.eventhub.eventhub.enums.EventStatus;
import org.eventhub.eventhub.exception.BusinessException;
import org.eventhub.eventhub.exception.NotFoundException;
import org.eventhub.eventhub.mapper.EventMapper;
import org.eventhub.eventhub.repo.CategoryRepository;
import org.eventhub.eventhub.repo.EventRepository;
import org.eventhub.eventhub.repo.UserRepository;
import org.eventhub.eventhub.service.EventServices;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.context.ApplicationEventPublisher;
import org.eventhub.eventhub.event.EventCompletedEvent;
import org.springframework.data.jpa.domain.Specification;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Join;
import java.util.ArrayList;
import org.eventhub.eventhub.enums.EventType;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional
public class EventServiceImpl implements EventServices {

    private final EventRepository eventRepository;
    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;
    private final EventMapper eventMapper;
    private final ApplicationEventPublisher eventPublisher;

    // Sayfa başına maksimum kayıt — DoS'a karşı sabit
    private static final int MAX_PAGE_SIZE = 20;

    /**
     * ID'ye göre etkinlik detaylarını getirir.
     * Sadece okuma (readOnly) işlemi yapar.
     *
     * @param id Etkinlik ID'si
     * @return Etkinlik detaylarını içeren DTO
     */
    @Override
    @Transactional(readOnly = true)
    public EventResponseDto getEventById(Long id) {
        return eventRepository.findEventDetailById(id)
                .orElseThrow(() -> new NotFoundException("Etkinlik bulunamadı!"));
    }

    /**
     * Yeni bir etkinlik oluşturur.
     * Kategori ve organizatör varlığı kontrol edilir.
     *
     * @param dto Oluşturulacak etkinliğin verileri
     * @param userId Etkinliği oluşturan kullanıcının (Organizatör) ID'si
     * @return Oluşturulan etkinliğin detayları
     */
    @Override
    public EventResponseDto createEvent(EventCreateRequestDto dto, Long userId) {
        if (!dto.getEndTime().isAfter(dto.getStartTime())) {
            throw new BusinessException("Etkinlik bitiş tarihi, başlangıç tarihinden sonra olmalı!");
        }

        Category category = categoryRepository.findById(dto.getCategoryId())
                .orElseThrow(() -> new NotFoundException("Kategori bulunamadı!"));

        User organizer = userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("Organizatör bulunamadı!"));

        Event event = eventMapper.toEntity(dto);
        event.setCategory(category);
        event.setOrganizer(organizer);
        eventRepository.save(event);
        return eventMapper.toResponseDto(event);
    }

    /**
     * Sistemdeki tüm etkinliklerin özet bilgilerini getirir.
     * (Anasayfa veya genel listeleme için kullanılır)
     */
    @Override
    @Transactional(readOnly = true)
    public List<EventSummaryResponseDto> getAllEventsSummary() {
        return eventRepository.findAllEventsSummary();
    }

    /**
     * Etkinliğin afiş/görsel yolunu günceller.
     * Sadece etkinliğin sahibi bu işlemi yapabilir.
     */
    @Override
    public void updateEventImage(Long id, String fileName, Long userId) {
        Event event = eventRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Etkinlik bulunamadı!"));

        checkOwnership(event, userId);
        event.setImagePath(fileName);
        eventRepository.save(event);
    }

    /**
     * Etkinliğin durumunu (Yayınlandı, İptal Edildi vb.) günceller.
     * Sadece etkinliğin sahibi bu işlemi yapabilir.
     */
    @Override
    public EventResponseDto publishEvent(EventStatus status, Long eventId, Long userId) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new NotFoundException("Event bulunamadı"));
        checkOwnership(event, userId);
        // Bitiş durumundan geri dönüşü engelle
        if (event.getEventStatus() == EventStatus.COMPLETED || event.getEventStatus() == EventStatus.CANCELLED) {
            throw new BusinessException("Tamamlanmış veya iptal edilmiş bir etkinliğin durumu değiştirilemez!");
        }
        event.setEventStatus(status);
        eventRepository.save(event);

        // BEST PRACTICE: Etkinlik tamamlandıysa diğer servislere (RegistrationService) haber ver
        if (status == EventStatus.COMPLETED) {
            eventPublisher.publishEvent(new EventCompletedEvent(this, eventId));
        }

        return eventMapper.toResponseDto(event);
    }

    /**
     * Etkinliğin temel bilgilerini (Başlık, Açıklama, Kategori vb.) günceller.
     * Sadece etkinliğin sahibi bu işlemi yapabilir.
     */
    @Override
    public EventResponseDto updateEvent(Long eventId, EventUpdateRequestDto request, Long userId) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new NotFoundException("Event bulunamadı"));

        checkOwnership(event, userId);

        if (event.getEventStatus() == EventStatus.COMPLETED || event.getEventStatus() == EventStatus.CANCELLED) {
            throw new BusinessException("Tamamlanmış veya iptal edilmiş bir etkinlik güncellenemez!");
        }

        if (request.getCategoryId() != null) {
            Category category = categoryRepository.findById(request.getCategoryId())
                    .orElseThrow(() -> new NotFoundException("Kategori bulunamadı"));
            event.setCategory(category);
        }

        eventMapper.updateEntityFromDto(request, event);

        if (!event.getEndTime().isAfter(event.getStartTime())) {
            throw new BusinessException("Etkinlik bitiş tarihi, başlangıç tarihinden sonra olmalı!");
        }

        eventRepository.save(event);
        return eventMapper.toResponseDto(event);
    }

    /**
     * Detaylı ve sayfalanabilir (pagination) etkinlik araması yapar.
     * Başlık, kategori ve tarih aralığına göre filtreleme sunar.
     */
    @Override
    @Transactional(readOnly = true)
    public Page<EventSummaryResponseDto> searchEvents(
            String search,
            List<Long> categoryIds,
            LocalDateTime startDate,
            LocalDateTime endDate,
            String location,
            Double minPrice,
            Double maxPrice,
            EventType eventType,
            int page,
            int size
    ) {
        int safeSize = Math.min(size, MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(page, safeSize);

        Specification<Event> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            
            // Sadece PUBLISHED olanlar
            predicates.add(cb.equal(root.get("eventStatus"), EventStatus.PUBLISHED));
            
            if (search != null && !search.isBlank()) {
                String searchPattern = "%" + search.toLowerCase() + "%";
                Predicate titleLike = cb.like(cb.lower(root.get("title")), searchPattern);
                Predicate descLike = cb.like(cb.lower(root.get("description")), searchPattern);
                predicates.add(cb.or(titleLike, descLike));
            }
            
            if (categoryIds != null && !categoryIds.isEmpty()) {
                predicates.add(root.get("category").get("id").in(categoryIds));
            }
            
            if (startDate != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("startTime"), startDate));
            }
            
            if (endDate != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("startTime"), endDate));
            }
            
            if (location != null && !location.isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("location")), "%" + location.toLowerCase() + "%"));
            }
            
            if (eventType != null) {
                predicates.add(cb.equal(root.get("eventType"), eventType));
            }
            
            if (minPrice != null || maxPrice != null) {
                Join<Object, Object> ticketTiers = root.join("ticketTiers");
                if (minPrice != null) {
                    predicates.add(cb.greaterThanOrEqualTo(ticketTiers.get("price"), minPrice));
                }
                if (maxPrice != null) {
                    predicates.add(cb.lessThanOrEqualTo(ticketTiers.get("price"), maxPrice));
                }
                query.distinct(true); // Join olduğu için tekrarlı event'leri engelle
            }
            
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<Event> eventPage = eventRepository.findAll(spec, pageable);
        
        return eventPage.map(e -> new EventSummaryResponseDto(
                e.getId(),
                e.getTitle(),
                e.getStartTime(),
                e.getEventStatus(),
                e.getLocation(),
                e.getCategory() != null ? e.getCategory().getName() : null,
                e.getImagePath()
        ));
    }

    @Override
    public void deleteEvent(Long id, Long userId) {
        Event event = eventRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Etkinlik bulunamadı!"));

        checkOwnership(event, userId);

        if (event.getEventStatus() == EventStatus.COMPLETED) {
            throw new BusinessException("Tamamlanmış bir etkinlik silinemez!");
        }

        eventRepository.delete(event);
    }

    @Override
    @Transactional(readOnly = true)
    public List<EventSummaryResponseDto> getOrganizerEvents(Long organizerId) {
        return eventRepository.findByOrganizerId(organizerId);
    }

    /**
     * Sahiplik kontrolü — tek yerden yönetilir.
     * Organizatör sadece kendi etkinliğine dokunabilir.
     * Admin bu metodu bypass eder (@PreAuthorize seviyesinde yönetilir).
     */
    private void checkOwnership(Event event, Long userId) {
        if (!event.getOrganizer().getId().equals(userId)) {
            throw new AccessDeniedException("Bu işlemi yapmak için yetkiniz yok!");
        }
    }
}