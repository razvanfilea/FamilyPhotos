use crate::http::AppStateRef;
use crate::http::auth::AuthenticatedUser;
use crate::http::error::{HttpError, HttpResult};
use crate::repo::{FavoritesRepo, PhotoAccess, PhotosRepo};
use axum::extract::State;
use axum::extract::rejection::JsonRejection;
use axum::response::IntoResponse;
use axum::routing::{get, post};
use axum::{Json, Router};

pub fn router() -> Router<AppStateRef> {
    Router::new()
        .route("/", get(get_favorites))
        .route("/", post(update_favorites))
}

async fn get_favorites(
    State(state): State<AppStateRef>,
    AuthenticatedUser(user): AuthenticatedUser,
) -> HttpResult<impl IntoResponse> {
    Ok(Json(
        state
            .read_pool
            .get_favorite_photos(user.id.as_str())
            .await?,
    ))
}

#[derive(serde::Deserialize)]
struct UpdateFavoritesBody {
    photo_ids: Vec<i64>,
    favorite: bool,
}

/// Skips the photos the user can't see and returns the ids of the others
async fn update_favorites(
    State(state): State<AppStateRef>,
    AuthenticatedUser(user): AuthenticatedUser,
    body: Result<Json<UpdateFavoritesBody>, JsonRejection>,
) -> HttpResult<Json<Vec<i64>>> {
    const MAX_FAVORITE_UPDATE_PHOTOS: usize = 1000;

    let Json(body) = body.map_err(|e| HttpError::BadRequest(e.body_text()))?;
    if body.photo_ids.len() > MAX_FAVORITE_UPDATE_PHOTOS {
        return Err(HttpError::BadRequest("Too many photos".into()));
    }
    let mut photo_ids = body.photo_ids;
    photo_ids.sort_unstable();
    photo_ids.dedup();

    let mut tx = state.write_pool.begin().await?;
    let mut updated = Vec::with_capacity(photo_ids.len());
    for id in photo_ids {
        if tx
            .get_accessible_photo(id, &user.id, PhotoAccess::Read)
            .await?
            .is_none()
        {
            continue;
        }
        if body.favorite {
            tx.insert_favorite(id, &user.id).await?;
        } else {
            tx.delete_favorite(id, &user.id).await?;
        }
        updated.push(id);
    }
    tx.commit().await?;

    Ok(Json(updated))
}
