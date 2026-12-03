package com.teampulse.challenge.score;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IndividualScoreRepository
    extends JpaRepository<IndividualScoreEntity, IndividualScoreKey> {

  List<IndividualScoreEntity> findByChallengeIdOrderByScoreDescDisplayNameAsc(UUID challengeId);
}
