package com.teampulse.identity.team;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "teams")
public class TeamEntity {

  @Id private UUID id;

  @Column(nullable = false, length = 120)
  private String name;

  @Column(name = "manager_id")
  private UUID managerId;

  protected TeamEntity() {}

  public TeamEntity(UUID id, String name, UUID managerId) {
    this.id = id;
    this.name = name;
    this.managerId = managerId;
  }

  public UUID getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public UUID getManagerId() {
    return managerId;
  }

  public void setManagerId(UUID managerId) {
    this.managerId = managerId;
  }
}
