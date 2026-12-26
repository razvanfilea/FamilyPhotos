use axum_login::tower_sessions::session::{Id, Record};
use axum_login::tower_sessions::session_store;
use axum_login::tower_sessions::{ExpiredDeletion, SessionStore as TowerSessionStore};
use sqlx::sqlite::{
    SqliteConnectOptions, SqliteJournalMode, SqlitePool, SqlitePoolOptions, SqliteSynchronous,
};
use std::str::FromStr;
use std::time::Duration;
use tower_sessions_sqlx_store::SqliteStore;
use tracing::info;

/// Initializes the Read and Write database pools with specific SQLite optimizations.
pub async fn init_pools(database_url: &str) -> (SqlitePool, SqlitePool) {
    let read_connections = std::thread::available_parallelism()
        .map(|p| (p.get() / 2).max(2) as u32)
        .unwrap_or(2);

    info!(
        "Initializing database pools: {} read connections, 1 write connection",
        read_connections
    );

    let connection_options = SqliteConnectOptions::from_str(database_url)
        .expect("Failed to parse Database URL")
        .journal_mode(SqliteJournalMode::Wal)
        .foreign_keys(true)
        .synchronous(SqliteSynchronous::Normal)
        .busy_timeout(Duration::from_secs(60))
        .pragma("temp_store", "memory")
        .pragma("cache_size", "-20000");

    let write_pool = SqlitePoolOptions::new()
        .min_connections(0)
        .max_connections(1)
        .connect_with(
            connection_options
                .clone()
                .create_if_missing(true)
                .optimize_on_close(true, None),
        )
        .await
        .expect("Failed to create Write DB Pool");

    let read_pool = SqlitePoolOptions::new()
        .min_connections(1)
        .max_connections(read_connections)
        .connect_with(connection_options.read_only(true))
        .await
        .expect("Failed to create Read-Only DB Pool");

    (read_pool, write_pool)
}

/// Runs standard database migrations.
pub async fn run_migrations(pool: &SqlitePool) {
    sqlx::migrate!()
        .run(pool)
        .await
        .expect("Failed to run DB migrations");
}

/// Session store whose reads (every authenticated request) must not wait for the single write
/// connection, while all writes stay on that one writer.
#[derive(Clone, Debug)]
pub struct SessionStore {
    read: SqliteStore,
    write: SqliteStore,
}

impl SessionStore {
    pub fn new(read_pool: SqlitePool, write_pool: SqlitePool) -> Self {
        Self {
            read: SqliteStore::new(read_pool),
            write: SqliteStore::new(write_pool),
        }
    }

    pub async fn migrate(&self) -> sqlx::Result<()> {
        self.write.migrate().await
    }

    pub async fn delete_expired(&self) -> session_store::Result<()> {
        self.write.delete_expired().await
    }
}

#[async_trait::async_trait]
impl TowerSessionStore for SessionStore {
    async fn create(&self, record: &mut Record) -> session_store::Result<()> {
        self.write.create(record).await
    }

    async fn save(&self, record: &Record) -> session_store::Result<()> {
        self.write.save(record).await
    }

    async fn load(&self, session_id: &Id) -> session_store::Result<Option<Record>> {
        self.read.load(session_id).await
    }

    async fn delete(&self, session_id: &Id) -> session_store::Result<()> {
        self.write.delete(session_id).await
    }
}

#[cfg(test)]
mod tests {
    use sqlx::SqlitePool;

    const UP: &str = include_str!("../migrations/20261031120000_folder_created_index.up.sql");
    const DOWN: &str = include_str!("../migrations/20261031120000_folder_created_index.down.sql");
    const IDS_AND_CHECKS_UP: &str =
        include_str!("../migrations/20261226120000_ids_and_checks.up.sql");
    const IDS_AND_CHECKS_DOWN: &str =
        include_str!("../migrations/20261226120000_ids_and_checks.down.sql");

    async fn photo_indexes(pool: &SqlitePool) -> Vec<String> {
        sqlx::query_scalar(
            "select name from sqlite_master where type = 'index' and name like 'idx_photos_folder%' order by name",
        )
        .fetch_all(pool)
        .await
        .unwrap()
    }

    #[tokio::test]
    async fn test_init_pools_creates_missing_database() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("new.db");

        let (read_pool, write_pool) = super::init_pools(path.to_str().unwrap()).await;
        super::run_migrations(&write_pool).await;

        let users: i64 = sqlx::query_scalar("select count(*) from users")
            .fetch_one(&read_pool)
            .await
            .unwrap();
        assert_eq!(users, 0);
    }

    #[sqlx::test]
    async fn test_folder_created_index_migration(pool: SqlitePool) {
        assert_eq!(photo_indexes(&pool).await, ["idx_photos_folder_created"]);

        sqlx::raw_sql(IDS_AND_CHECKS_DOWN)
            .execute(&pool)
            .await
            .unwrap();
        sqlx::raw_sql(DOWN).execute(&pool).await.unwrap();
        assert_eq!(photo_indexes(&pool).await, ["idx_photos_folder_id"]);

        for (name, created_at) in [
            ("old", "2020-01-02 03:04:05"),
            ("new", "2020-01-02T03:04:05Z"),
            ("fraction", "2020-01-02T03:04:05.25Z"),
            ("offset", "2020-01-02T01:04:05+02:00"),
        ] {
            sqlx::query("insert into photos (name, created_at, file_size) values (?, ?, 1)")
                .bind(name)
                .bind(created_at)
                .execute(&pool)
                .await
                .unwrap();
        }

        sqlx::raw_sql(UP).execute(&pool).await.unwrap();
        assert_eq!(photo_indexes(&pool).await, ["idx_photos_folder_created"]);
        let created_at: Vec<String> =
            sqlx::query_scalar("select created_at from photos order by id")
                .fetch_all(&pool)
                .await
                .unwrap();
        assert_eq!(
            created_at,
            [
                "2020-01-02T03:04:05Z",
                "2020-01-02T03:04:05Z",
                "2020-01-02T03:04:05.25Z",
                "2020-01-01T23:04:05Z",
            ]
        );
    }

    async fn insert_id(pool: &SqlitePool, sql: &'static str) -> sqlx::Result<i64> {
        sqlx::query_scalar(sql).fetch_one(pool).await
    }

    const INSERT_FOLDER: &str = "insert into folders (name) values ('Trip') returning id";
    const INSERT_LINK: &str = "insert into folder_permissions (folder_id, token) select id, 'a' from folders returning id";
    const INSERT_PHOTO: &str = "insert into photos (name, created_at, file_size)
        values ('a.jpg', '2020-01-02T03:04:05Z', 1) returning id";

    #[sqlx::test]
    async fn test_deleted_ids_are_not_reused(pool: SqlitePool) {
        for (insert, delete) in [
            (INSERT_FOLDER, "delete from folders"),
            (INSERT_LINK, "delete from folder_permissions"),
            (INSERT_PHOTO, "delete from photos"),
        ] {
            let deleted = insert_id(&pool, insert).await.unwrap();
            sqlx::query(delete).execute(&pool).await.unwrap();
            let id = insert_id(&pool, insert).await.unwrap();
            assert!(id > deleted, "{insert}");
        }
    }

    #[sqlx::test]
    async fn test_photo_and_folder_checks(pool: SqlitePool) {
        for (name, valid) in [
            ("Trip", true),
            (".hidden", true),
            ("", false),
            (".", false),
            ("..", false),
            ("a/b", false),
        ] {
            let result = sqlx::query("insert into folders (name) values (?)")
                .bind(name)
                .execute(&pool)
                .await;
            assert_eq!(result.is_ok(), valid, "{name:?}");
        }

        let date = "2020-01-02T03:04:05Z";
        for (name, created_at, trashed_on, valid) in [
            ("a.jpg", date, None, true),
            ("a.jpg", "2020-01-02T03:04:05.25Z", Some(date), true),
            ("", date, None, false),
            ("../a.jpg", date, None, false),
            ("a.jpg", "2020-01-02 03:04:05", None, false),
            ("a.jpg", "2020-01-02T03:04:05+02:00", None, false),
            ("a.jpg", date, Some("2020-01-02 03:04:05"), false),
        ] {
            let result = sqlx::query(
                "insert into photos (name, created_at, trashed_on, file_size) values (?, ?, ?, 1)",
            )
            .bind(name)
            .bind(created_at)
            .bind(trashed_on)
            .execute(&pool)
            .await;
            assert_eq!(
                result.is_ok(),
                valid,
                "{name:?} {created_at} {trashed_on:?}"
            );
        }
    }

    #[sqlx::test]
    async fn test_share_checks(pool: SqlitePool) {
        sqlx::raw_sql(
            "insert into users (id, name, password_hash) values ('bob', 'Bob', '');
             insert into folders (id, name) values (1, 'Trip');",
        )
        .execute(&pool)
        .await
        .unwrap();

        let (bob, token) = (Some("bob"), Some("abc"));
        for (grantee_id, token, expires_at, valid) in [
            (bob, None, None, true),
            (None, token, None, true),
            (None, None, None, false),
            (bob, token, None, false),
            (None, token, Some("2020-01-02T12:00:01Z"), true),
            (None, token, Some("2020-01-02T12:00:00Z"), true),
            (None, token, Some("2020-01-02T11:59:59Z"), false),
            (None, token, Some("2020-01-01T12:00:00Z"), false),
        ] {
            let mut tx = pool.begin().await.unwrap();
            let result = sqlx::query(
                "insert into folder_permissions (folder_id, grantee_id, token, created_at, expires_at)
                 values (1, ?, ?, '2020-01-02 12:00:00', ?)",
            )
            .bind(grantee_id)
            .bind(token)
            .bind(expires_at)
            .execute(tx.as_mut())
            .await;
            assert_eq!(
                result.is_ok(),
                valid,
                "{grantee_id:?} {token:?} {expires_at:?}"
            );
        }
    }

    #[sqlx::test]
    async fn test_ids_and_checks_migration_keeps_the_data(pool: SqlitePool) {
        sqlx::raw_sql(
            "insert into users (id, name, password_hash) values ('alice', 'Alice', ''), ('bob', 'Bob', '');
             insert into folders (id, owner_id, name) values (7, 'alice', 'Trip');
             insert into folder_permissions (folder_id, grantee_id) values (7, 'bob');
             insert into photos (id, user_id, name, created_at, file_size, trashed_on, thumb_hash, folder_id)
             values (5, 'alice', 'a.jpg', '2020-01-02T03:04:05Z', 9, '2020-02-02T03:04:05Z', x'01', 7);
             insert into photos_hash (photo_id, hash) values (5, x'02');
             insert into photo_metadata (photo_id, width) values (5, 640);
             insert into favorite_photos (user_id, photo_id) values ('bob', 5);
             insert into folder_event_log (folder_id, photo_id) values (7, 5);",
        )
        .execute(&pool)
        .await
        .unwrap();

        let data = async || -> Vec<String> {
            sqlx::query_scalar(
                "select concat_ws('|', p.id, p.user_id, p.name, p.created_at, p.file_size, p.trashed_on,
                    hex(p.thumb_hash), f.id, f.owner_id, f.name, fp.grantee_id, hex(h.hash), m.width,
                    fav.user_id, e.photo_id)
                 from photos p join folders f on f.id = p.folder_id
                 join folder_permissions fp on fp.folder_id = f.id
                 join photos_hash h on h.photo_id = p.id
                 join photo_metadata m on m.photo_id = p.id
                 join favorite_photos fav on fav.photo_id = p.id
                 join folder_event_log e on e.folder_id = f.id",
            )
            .fetch_all(&pool)
            .await
            .unwrap()
        };
        let schema = async || -> Vec<String> {
            sqlx::query_scalar(
                "select name from sqlite_master where type in ('index', 'trigger') order by name",
            )
            .fetch_all(&pool)
            .await
            .unwrap()
        };
        let expected = [
            "5|alice|a.jpg|2020-01-02T03:04:05Z|9|2020-02-02T03:04:05Z|01|7|alice|Trip|bob|02|640|bob|5",
        ];
        let expected_schema = schema().await;
        assert_eq!(data().await, expected);

        for migration in [IDS_AND_CHECKS_DOWN, IDS_AND_CHECKS_UP] {
            sqlx::raw_sql(migration).execute(&pool).await.unwrap();
            assert_eq!(data().await, expected);
            assert_eq!(schema().await, expected_schema);
        }

        let foreign_keys = insert_id(&pool, "pragma foreign_keys").await.unwrap();
        assert_eq!(foreign_keys, 1);
        assert_eq!(insert_id(&pool, INSERT_PHOTO).await.unwrap(), 6);
    }
}
