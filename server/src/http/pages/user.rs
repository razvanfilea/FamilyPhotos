use crate::http::AppStateRef;
use crate::http::api::users::{login_error, validate_new_password};
use crate::http::error::{HttpError, HttpResult};
use crate::http::fragments::{redirect, safe_redirect_path};
use crate::http::template_into_response::TemplateIntoResponse;
use crate::http::utils::AuthSession;
use crate::model::user::{User, validate_user_id};
use crate::utils::password_hash::generate_hash_from_password;
use askama::Template;
use axum::Form;
use axum::extract::{Query, State};
use axum::response::{IntoResponse, Redirect, Response};
use serde::Deserialize;
use tokio::task;
use tracing::info;

#[derive(Template)]
#[template(path = "user/login_page.html")]
struct LoginTemplate {
    next: String,
}

#[derive(Deserialize)]
pub struct LoginQuery {
    next: Option<String>,
}

pub async fn login_page(
    State(state): State<AppStateRef>,
    auth_session: AuthSession,
    Query(query): Query<LoginQuery>,
) -> HttpResult<Response> {
    let next = query
        .next
        .as_deref()
        .and_then(safe_redirect_path)
        .unwrap_or("/");

    if auth_session.user().await.is_some() {
        return Ok(Redirect::to(next).into_response());
    }

    if !state.users_repo.has_users().await? {
        return Ok(Redirect::to("/setup").into_response());
    }

    Ok(LoginTemplate {
        next: next.to_string(),
    }
    .into_response())
}

#[derive(Template)]
#[template(path = "user/setup_page.html")]
struct SetupTemplate;

pub async fn setup_page(State(state): State<AppStateRef>) -> HttpResult<Response> {
    if state.users_repo.has_users().await? {
        return Ok(Redirect::to("/login").into_response());
    }
    Ok(SetupTemplate.into_response())
}

#[derive(Deserialize)]
pub struct SetupForm {
    user_id: String,
    name: String,
    password: String,
}

pub async fn create_first_user(
    State(state): State<AppStateRef>,
    auth: AuthSession,
    Form(form): Form<SetupForm>,
) -> HttpResult<Response> {
    if state.users_repo.has_users().await? {
        return Ok(redirect("/login").into_response());
    }

    let id = match validate_user_id(&form.user_id) {
        Ok(id) => id,
        Err(message) => return Ok(login_error(message)),
    };
    let name = form.name.trim().to_string();
    if name.is_empty() {
        return Ok(login_error("Name is required"));
    }
    if let Err(message) = validate_new_password(&form.password) {
        return Ok(login_error(&message));
    }

    let password_hash = task::spawn_blocking(move || generate_hash_from_password(form.password))
        .await
        .map_err(|e| HttpError::Internal(e.to_string()))?;
    let user = User {
        id,
        name,
        password_hash,
    };
    if !state.users_repo.insert_first_user(&user).await? {
        return Ok(redirect("/login").into_response());
    }
    info!("Created the first user: {}", user.id);

    auth.login(&user)
        .await
        .map_err(|e| HttpError::Internal(e.to_string()))?;
    Ok(redirect("/").into_response())
}
