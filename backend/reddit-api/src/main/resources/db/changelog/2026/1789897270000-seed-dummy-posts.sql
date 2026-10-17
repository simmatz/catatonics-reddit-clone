-- liquibase formatted sql logicalFilePath:classpath:/db/changelog/2026/1789897270000-seed-dummy-posts.sql
-- changeset edgar.selihov:seed-dummy-posts context:development
INSERT INTO reddit.posts (subreddit_id, author_id, title, body, anonymous, created_at, updated_at)
SELECT
    (SELECT id FROM reddit.subreddits WHERE name = 'all'),
    gen_random_uuid(),
    'Dummy post #' || n,
    'This is the body text of dummy post number ' || n
        || '. Lorem ipsum dolor sit amet, consectetur adipiscing elit.',
    FALSE,
    now() - (n || ' minutes')::interval,
    now() - (n || ' minutes')::interval
FROM generate_series(1, 300) AS n;
