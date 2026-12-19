use axum_login::AuthUser;
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct User {
    pub id: String,
    pub name: String,
    pub password_hash: String,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
pub struct SimpleUser {
    pub user_id: String,
    pub display_name: String,
}

impl From<User> for SimpleUser {
    fn from(value: User) -> Self {
        Self {
            user_id: value.id,
            display_name: value.name,
        }
    }
}

#[derive(Clone, Deserialize)]
pub struct UserCredentials {
    pub user_id: String,
    pub password: String,
}

impl AuthUser for User {
    type Id = String;

    fn id(&self) -> Self::Id {
        self.id.clone()
    }

    fn session_auth_hash(&self) -> &[u8] {
        self.password_hash.as_bytes()
    }
}

pub const PUBLIC_USER_FOLDER: &str = "public";

const MAX_USER_ID_LENGTH: usize = 64;

/// Trims, lowercases and validates a user name, which is also the user's folder in the storage
pub fn validate_user_id(user_id: &str) -> Result<String, &'static str> {
    let user_id = user_id.trim().to_lowercase();

    if user_id.is_empty() {
        return Err("Username is required");
    }
    if user_id == PUBLIC_USER_FOLDER {
        return Err("This username is reserved for the shared library");
    }
    if user_id.starts_with('.') {
        return Err("Usernames can't start with a dot");
    }
    if user_id.contains(['/', '\\']) || user_id.chars().any(char::is_control) {
        return Err("Usernames can't contain slashes or control characters");
    }
    if user_id.chars().count() > MAX_USER_ID_LENGTH {
        return Err("Usernames can't be longer than 64 characters");
    }

    Ok(user_id)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_validate_user_id() {
        for (user_id, expected) in [("  Alice ", "alice"), ("ana.maria", "ana.maria")] {
            assert_eq!(validate_user_id(user_id), Ok(expected.to_string()));
        }
        let too_long = "a".repeat(MAX_USER_ID_LENGTH + 1);
        for user_id in [
            " ",
            "Public",
            "..",
            ".previews",
            "../bob",
            "a\\b",
            "a\nb",
            &too_long,
        ] {
            assert!(validate_user_id(user_id).is_err(), "{user_id:?}");
        }
    }
}
