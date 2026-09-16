-- liquibase formatted sql logicalFilePath:classpath:/db/changelog/2026/1789415502433-create-initial-schema.sql
-- changeset edgar.selihov:create-reddit-schema

CREATE TABLE reddit.subreddits
(
    id         BIGSERIAL PRIMARY KEY,
    name       VARCHAR(50) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE reddit.posts
(
    id           BIGSERIAL PRIMARY KEY,
    subreddit_id BIGINT       NOT NULL REFERENCES reddit.subreddits (id),
    author_id    UUID         NOT NULL,
    title        VARCHAR(300) NOT NULL,
    body         TEXT         NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_posts_subreddit_id ON reddit.posts (subreddit_id);

CREATE TABLE reddit.votes
(
    id         BIGSERIAL PRIMARY KEY,
    post_id    BIGINT      NOT NULL REFERENCES reddit.posts (id),
    user_id    UUID        NOT NULL,
    value      SMALLINT    NOT NULL CHECK (value IN (1, -1)),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_votes_post_user UNIQUE (post_id, user_id)
);

CREATE INDEX idx_votes_user_id ON reddit.votes (user_id);

INSERT INTO reddit.subreddits (name)
VALUES ('all');
