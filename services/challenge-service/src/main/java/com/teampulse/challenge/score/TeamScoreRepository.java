package com.teampulse.challenge.score;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TeamScoreRepository extends JpaRepository<TeamScoreEntity, TeamScoreKey> {

  List<TeamScoreEntity> findByChallengeIdOrderByScoreDesc(UUID challengeId);
}
