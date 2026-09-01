CREATE TABLE bulk_update_job (
    job_id       VARCHAR(36) PRIMARY KEY,
    status       VARCHAR(20) NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ
);

CREATE TABLE bulk_update_job_item (
    job_id            VARCHAR(36) NOT NULL REFERENCES bulk_update_job(job_id),
    vendor_device_id  VARCHAR(255) NOT NULL,
    previous_ssid     VARCHAR(255),
    new_ssid          VARCHAR(255),
    status            VARCHAR(20) NOT NULL,
    error_message     VARCHAR(1000),
    PRIMARY KEY (job_id, vendor_device_id)
);
