-- liquibase formatted sql logicalFilePath:classpath:/db/changelog/2026/1789897280000-create-post-images-table.sql
-- changeset edgar.selihov:create-post-images-table
CREATE TABLE reddit.post_images
(
    id                BIGSERIAL PRIMARY KEY,
    post_id           BIGINT       NOT NULL UNIQUE REFERENCES reddit.posts (id),
    storage_key       VARCHAR(255) NOT NULL,
    content_type      VARCHAR(50)  NOT NULL,
    size_bytes        BIGINT       NOT NULL,
    original_filename VARCHAR(255),
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now()
);
