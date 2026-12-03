package com.teampulse.tracking.event;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ActivityEventRepository extends JpaRepository<ActivityEventEntity, UUID> {

  Optional<ActivityEventEntity> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);

  List<ActivityEventEntity> findByUserIdOrderByOccurredAtAsc(UUID userId);

  long countByIdempotencyKey(String idempotencyKey);

  long countByUserId(UUID userId);
}
