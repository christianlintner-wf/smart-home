package com.smarthome.domain;

import java.time.Instant;

public record BulkUpdateJob(String jobId, BulkUpdateJobStatus status, Instant createdAt, Instant completedAt) {}
