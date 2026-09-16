#!/bin/bash
set -euo pipefail

# Runs once, only when the reddit_db volume is first initialized (official postgres
# image behavior for /docker-entrypoint-initdb.d). Creates a schema + migration role
# (DDL, used by Liquibase) + runtime role (DML only, used by the app) per service, so
# a compromised/buggy app can never touch schema structure or the other service's data.

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<-EOSQL
    -- reddit-api
    CREATE ROLE reddit_migrator WITH LOGIN PASSWORD '$REDDIT_MIGRATOR_PASSWORD';
    CREATE ROLE reddit_app WITH LOGIN PASSWORD '$REDDIT_APP_PASSWORD';
    CREATE SCHEMA IF NOT EXISTS reddit AUTHORIZATION reddit_migrator;

    GRANT USAGE ON SCHEMA reddit TO reddit_app;
    ALTER DEFAULT PRIVILEGES FOR ROLE reddit_migrator IN SCHEMA reddit
        GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO reddit_app;
    ALTER DEFAULT PRIVILEGES FOR ROLE reddit_migrator IN SCHEMA reddit
        GRANT USAGE, SELECT ON SEQUENCES TO reddit_app;

    -- notification-service-api
    CREATE ROLE notifications_migrator WITH LOGIN PASSWORD '$NOTIFICATIONS_MIGRATOR_PASSWORD';
    CREATE ROLE notifications_app WITH LOGIN PASSWORD '$NOTIFICATIONS_APP_PASSWORD';
    CREATE SCHEMA IF NOT EXISTS reddit_notifications AUTHORIZATION notifications_migrator;

    GRANT USAGE ON SCHEMA reddit_notifications TO notifications_app;
    ALTER DEFAULT PRIVILEGES FOR ROLE notifications_migrator IN SCHEMA reddit_notifications
        GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO notifications_app;
    ALTER DEFAULT PRIVILEGES FOR ROLE notifications_migrator IN SCHEMA reddit_notifications
        GRANT USAGE, SELECT ON SEQUENCES TO notifications_app;
EOSQL
