use crate::model::user::{User, UserCredentials};
use crate::utils::password_hash::{generate_hash_from_password, validate_credentials};
use argon2::password_hash;
use axum_login::{AuthnBackend, UserId};
use sqlx::{SqlitePool, query, query_as, query_scalar};
use std::sync::LazyLock;
use tokio::sync::Semaphore;
use tokio::task;

const MAX_PASSWORD_CHECKS: usize = 4;
static PASSWORD_CHECKS: Semaphore = Semaphore::const_new(MAX_PASSWORD_CHECKS);

/// Checked when the user doesn't exist, so that the response time doesn't reveal it
static MISSING_USER_HASH: LazyLock<String> = LazyLock::new(|| generate_hash_from_password(""));

#[derive(Clone)]
pub struct UsersRepository {
    read_pool: SqlitePool,
    write_pool: SqlitePool,
}

impl UsersRepository {
    pub fn new(read_pool: SqlitePool, write_pool: SqlitePool) -> Self {
        Self {
            read_pool,
            write_pool,
        }
    }

    pub async fn get_user(&self, user_id: &str) -> Option<User> {
        query_as!(User, "select * from users where id = $1", user_id)
            .fetch_optional(&self.read_pool)
            .await
            .ok()?
    }

    pub async fn get_users(&self) -> sqlx::Result<Vec<User>> {
        query_as!(User, "select * from users")
            .fetch_all(&self.read_pool)
            .await
    }

    pub async fn insert_user(&self, user: &User) -> sqlx::Result<()> {
        query!(
            "insert into users (id, name, password_hash) values ($1, $2, $3)",
            user.id,
            user.name,
            user.password_hash
        )
        .execute(&self.write_pool)
        .await
        .map(|_| ())
    }

    pub async fn has_users(&self) -> sqlx::Result<bool> {
        query_scalar!(r#"select exists(select 1 from users) as "exists!: bool""#)
            .fetch_one(&self.read_pool)
            .await
    }

    /// Returns false, without inserting, if there already is a user
    pub async fn insert_first_user(&self, user: &User) -> sqlx::Result<bool> {
        query!(
            "insert into users (id, name, password_hash)
            select $1, $2, $3 where not exists (select 1 from users)",
            user.id,
            user.name,
            user.password_hash
        )
        .execute(&self.write_pool)
        .await
        .map(|result| result.rows_affected() == 1)
    }

    pub async fn update_password(&self, user_id: &str, password_hash: &str) -> sqlx::Result<()> {
        query!(
            "update users set password_hash = $1 where id = $2",
            password_hash,
            user_id
        )
        .execute(&self.write_pool)
        .await
        .map(|_| ())
    }

    pub async fn delete_user(&self, user_id: &str) -> sqlx::Result<()> {
        query!("delete from users where id = $1", user_id)
            .execute(&self.write_pool)
            .await
            .map(|_| ())
    }
}

impl AuthnBackend for UsersRepository {
    type User = User;
    type Credentials = UserCredentials;
    type Error = password_hash::Error;

    async fn authenticate(
        &self,
        creds: Self::Credentials,
    ) -> Result<Option<Self::User>, Self::Error> {
        let user = self.get_user(&creds.user_id).await;
        let permit = PASSWORD_CHECKS
            .acquire()
            .await
            .expect("Password check semaphore was closed");

        task::spawn_blocking(move || {
            let _permit = permit;
            let password_hash = user
                .as_ref()
                .map_or(MISSING_USER_HASH.as_str(), |user| &user.password_hash);
            let is_valid = validate_credentials(creds.password, password_hash)?;
            Ok(user.filter(|_| is_valid))
        })
        .await
        .expect("Password verification failed unexpectedly")
    }

    async fn get_user(&self, user_id: &UserId<Self>) -> Result<Option<Self::User>, Self::Error> {
        Ok(self.get_user(user_id).await)
    }
}
