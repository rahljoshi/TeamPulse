package com.teampulse.habit.habit;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface HabitRepository extends JpaRepository<HabitEntity, UUID> {

  List<HabitEntity> findByOwnerIdOrderByCreatedAtAsc(UUID ownerId);

  @Query(
      """
      select h from HabitEntity h
      where h.ownerId = :ownerId
         or (h.visibility = com.teampulse.habit.habit.Visibility.TEAM and h.teamId = :teamId)
      order by h.createdAt asc
      """)
  List<HabitEntity> findVisible(UUID ownerId, UUID teamId);

  @Query(
      """
      select h from HabitEntity h
      where (h.ownerId = :ownerId
         or (h.visibility = com.teampulse.habit.habit.Visibility.TEAM and h.teamId = :teamId))
        and lower(h.title) like :pattern escape '!'
      order by h.createdAt asc
      """)
  List<HabitEntity> findVisibleMatching(UUID ownerId, UUID teamId, String pattern);
}
