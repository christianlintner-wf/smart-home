package com.smarthome.persistence.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "bulk_update_job")
public class BulkUpdateJobEntity {

    @Id
    @Column(name = "job_id")
    private String jobId;

    @Column(nullable = false)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected BulkUpdateJobEntity() {}

    public BulkUpdateJobEntity(String jobId, String status, Instant createdAt, Instant completedAt) {
        this.jobId = jobId;
        this.status = status;
        this.createdAt = createdAt;
        this.completedAt = completedAt;
    }

    public String getJobId() { return jobId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
}
