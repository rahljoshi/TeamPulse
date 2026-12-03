package com.teampulse.challenge.badge;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserBadgeRepository extends JpaRepository<UserBadgeEntity, UserBadgeKey> {

  List<UserBadgeEntity> findByUserIdOrderByAwardedAtAsc(UUID userId);
}
