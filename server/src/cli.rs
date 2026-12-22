use crate::http::AppStateRef;
use crate::http::api::users::validate_new_password;
use crate::model::user::{User, validate_user_id};
use crate::repo::PhotosRepo;
use crate::utils::password_hash::generate_hash_from_password;
use crate::{previews, tasks};
use clap::{Parser, Subcommand};
use rpassword::prompt_password;
use std::io::IsTerminal;

#[derive(Parser)]
#[command(author, version, about, long_about = None)]
struct Cli {
    #[command(subcommand)]
    commands: Option<Commands>,
}

#[derive(Subcommand)]
pub enum Commands {
    #[command(subcommand)]
    /// Manage users
    Users(UsersCommand),
    #[command(subcommand)]
    /// Manage Photos
    Photos(PhotosCommand),
}

#[derive(Subcommand)]
pub enum UsersCommand {
    /// Create a new user, asking for the password
    Create {
        #[arg(short, long)]
        /// The name used for login and the filesystem folder name
        user_id: String,
        #[arg(short, long)]
        /// The name visible to the user
        name: String,
    },
    /// Ask for a new password for a user, which also signs them out everywhere
    ResetPassword {
        #[arg(short, long)]
        user_id: String,
    },
    /// List all users and their respective photo count
    List,
    /// Remove an existing user
    Remove {
        #[arg(short, long)]
        user_id: String,
    },
}

#[derive(Subcommand)]
pub enum PhotosCommand {
    /// Trigger a manual scan of the filesystem
    ScanPhotos {
        #[arg(long)]
        /// Also remove photos from the database when most of a user's files are missing.
        /// Check first that the storage is mounted
        remove_missing: bool,
    },
    /// Generate the missing hashes, metadata, previews and thumb hashes of photos
    ProcessPhotos,
}

#[derive(Subcommand)]
enum SessionsCommand {
    /// Clear all sessions
    Clear,
}

pub fn parse_command() -> Option<Commands> {
    Cli::parse().commands
}

pub async fn run_command(state: AppStateRef, command: Commands) {
    match command {
        Commands::Users(command) => user_commands(state, command).await,
        Commands::Photos(command) => photos_commands(state, command).await,
    }
}

async fn user_commands(state: AppStateRef, command: UsersCommand) {
    match command {
        UsersCommand::Create { user_id, name } => match create_user(state, &user_id, name).await {
            Ok(user) => println!(
                "User created with user name=\"{}\", name=\"{}\"",
                user.id, user.name
            ),
            Err(message) => {
                eprintln!("Error creating user: {message}");
                std::process::exit(1);
            }
        },
        UsersCommand::ResetPassword { user_id } => {
            let result = match find_user(state, &user_id).await {
                Ok(user) => match read_new_password() {
                    Ok(password) => reset_password(state, &user, password).await,
                    Err(message) => Err(message),
                },
                Err(message) => Err(message),
            };
            match result {
                Ok(()) => println!("Password changed for user: {user_id}"),
                Err(message) => {
                    eprintln!("Error resetting the password: {message}");
                    std::process::exit(1);
                }
            }
        }
        UsersCommand::List => {
            println!(
                "| {0: <12} | {1: <12} | {2: <12} |",
                "User Id", "Name", "Photos Count"
            );
            println!("+{0}+{0}|{0}+", "-".repeat(12 + 2));

            let users = state
                .users_repo
                .get_users()
                .await
                .expect("Failed to get users");

            for user in users {
                let count = state
                    .read_pool
                    .get_photos_by_user(Some(user.id.as_str()))
                    .await
                    .expect("Failed to get photos count")
                    .len();

                println!(
                    "| {0: <12} | {1: <12} | {2: <12} |",
                    user.id, user.name, count
                );
            }
        }
        UsersCommand::Remove { user_id } => {
            println!(
                "Are you sure you want to delete the user {user_id}? Its files won't be affected. [y/N]"
            );
            let mut input = String::new();
            std::io::stdin().read_line(&mut input).unwrap();
            let delete = input.to_lowercase().starts_with('y');

            if delete {
                match state.users_repo.delete_user(&user_id).await {
                    Ok(_) => println!("Deleted user with user id: {user_id}"),
                    _ => eprintln!("Failed to remove user with user name: {user_id}"),
                }
            }
        }
    }
}

fn read_new_password() -> Result<String, String> {
    let password = if std::io::stdin().is_terminal() {
        let password = prompt_password("Password: ").map_err(|e| e.to_string())?;
        validate_new_password(&password)?;
        if prompt_password("Repeat the password: ").map_err(|e| e.to_string())? != password {
            return Err("The passwords don't match".to_string());
        }
        password
    } else {
        let mut line = String::new();
        let length = std::io::stdin()
            .read_line(&mut line)
            .map_err(|e| e.to_string())?;
        if length == 0 {
            return Err("No password given. With Docker, use `docker exec -it`".to_string());
        }
        line.trim_end_matches(['\r', '\n']).to_string()
    };
    validate_new_password(&password)?;
    Ok(password)
}

async fn find_user(state: AppStateRef, user_id: &str) -> Result<User, String> {
    state
        .users_repo
        .get_user(&user_id.trim().to_lowercase())
        .await
        .ok_or_else(|| "User not found".to_string())
}

async fn create_user(state: AppStateRef, user_id: &str, name: String) -> Result<User, String> {
    let id = validate_user_id(user_id)?;
    if state.users_repo.get_user(&id).await.is_some() {
        return Err("This username is already taken".to_string());
    }

    let user = User {
        id,
        name,
        password_hash: generate_hash_from_password(read_new_password()?),
    };
    state
        .users_repo
        .insert_user(&user)
        .await
        .map_err(|e| e.to_string())?;
    Ok(user)
}

async fn reset_password(state: AppStateRef, user: &User, password: String) -> Result<(), String> {
    state
        .users_repo
        .update_password(&user.id, &generate_hash_from_password(password))
        .await
        .map_err(|e| e.to_string())
}

async fn photos_commands(state: AppStateRef, command: PhotosCommand) {
    match command {
        PhotosCommand::ScanPhotos { remove_missing } => {
            if let Err(e) = tasks::scan_new_files(state, remove_missing).await {
                eprintln!("Failed to scan new photos: {e}");
                std::process::exit(1);
            }
        }
        PhotosCommand::ProcessPhotos => {
            if !process_photos(state).await {
                std::process::exit(1);
            }
            println!("Photo processing finished");
        }
    }
}

async fn process_photos(state: AppStateRef) -> bool {
    let mut succeeded = true;
    let mut report = |step: &str, result: sqlx::Result<()>| {
        if let Err(e) = result {
            eprintln!("{step} failed: {e}");
            succeeded = false;
        }
    };

    report("Hash computation", tasks::compute_photos_hash(state).await);
    report(
        "Metadata reading",
        tasks::read_missing_metadata(state).await,
    );
    report(
        "Preview generation",
        previews::generate_all_previews(state).await,
    );
    report(
        "Thumb hash generation",
        tasks::generate_thumb_hashes(state).await,
    );

    succeeded
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::http::api::tests::TestServer;
    use crate::utils::password_hash::validate_credentials;
    use axum::http::StatusCode;
    use sqlx::SqlitePool;

    #[sqlx::test]
    async fn test_reset_password(pool: SqlitePool) {
        let server = TestServer::new(pool).await;
        let alice = server.login("alice").await;
        let bob = server.login("bob").await;

        assert!(find_user(server.state, "nobody").await.is_err());
        assert_eq!(alice.get("/api/profile").await.status, StatusCode::OK);

        let user = find_user(server.state, " Alice ").await.unwrap();
        reset_password(server.state, &user, "new-password".into())
            .await
            .unwrap();
        let user = server.state.users_repo.get_user("alice").await.unwrap();
        assert!(validate_credentials("new-password", &user.password_hash).unwrap());
        assert_ne!(alice.get("/api/profile").await.status, StatusCode::OK);
        assert_eq!(bob.get("/api/profile").await.status, StatusCode::OK);
    }
}
