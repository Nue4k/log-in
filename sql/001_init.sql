-- Log-In SQLite schema v1 (PRAGMA user_version = 1)
-- Foreign keys & WAL mode are enabled by SqliteBridge.onConfigure().

CREATE TABLE managed_apps (
    package_name TEXT PRIMARY KEY,
    app_label TEXT NOT NULL,
    is_enabled INTEGER NOT NULL DEFAULT 1 CHECK (is_enabled IN (0, 1)),
    session_limit_minutes INTEGER CHECK (session_limit_minutes IS NULL OR session_limit_minutes >= 1),
    daily_limit_minutes INTEGER CHECK (daily_limit_minutes IS NULL OR daily_limit_minutes >= 1),
    created_at_epoch_ms INTEGER NOT NULL
);

CREATE TABLE schedule_windows (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    package_name TEXT NOT NULL REFERENCES managed_apps(package_name) ON DELETE CASCADE,
    day_of_week INTEGER NOT NULL CHECK (day_of_week BETWEEN 1 AND 7),
    start_minute INTEGER NOT NULL CHECK (start_minute BETWEEN 0 AND 1439),
    end_minute INTEGER NOT NULL CHECK (end_minute BETWEEN 1 AND 1440 AND end_minute > start_minute)
);

CREATE TABLE bypass_grants (
    package_name TEXT PRIMARY KEY REFERENCES managed_apps(package_name) ON DELETE CASCADE,
    granted_at_epoch_ms INTEGER NOT NULL,
    expires_at_elapsed_ms INTEGER NOT NULL,
    expires_at_epoch_ms INTEGER NOT NULL
);

CREATE TABLE usage_sessions (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    package_name TEXT NOT NULL,
    date_key TEXT NOT NULL,
    start_epoch_ms INTEGER NOT NULL,
    end_epoch_ms INTEGER NOT NULL,
    duration_ms INTEGER NOT NULL CHECK (duration_ms >= 0)
);

CREATE TABLE attempt_logs (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    package_name TEXT NOT NULL,
    date_key TEXT NOT NULL,
    timestamp_epoch_ms INTEGER NOT NULL,
    block_reason TEXT NOT NULL CHECK (block_reason IN ('SCHEDULE', 'SESSION_TIMER', 'DAILY_TIMER')),
    bypassed INTEGER NOT NULL DEFAULT 0 CHECK (bypassed IN (0, 1))
);

CREATE INDEX idx_schedule_pkg_day ON schedule_windows(package_name, day_of_week);
CREATE INDEX idx_sessions_pkg_date ON usage_sessions(package_name, date_key);
CREATE INDEX idx_attempts_pkg_date ON attempt_logs(package_name, date_key);
