package com.teampulse.challenge.badge;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BadgeRepository extends JpaRepository<BadgeEntity, UUID> {

  Optional<BadgeEntity> findByCode(String code);
}
