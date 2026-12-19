use crate::http::AppStateRef;
use crate::http::auth::AuthenticatedUser;
use crate::http::error::{HttpError, HttpResult};
use crate::model::photo::Photo;
use crate::repo::{FoldersRepo, PhotoAccess, PhotosRepo, PhotosTransactionRepo};
use crate::utils::storage_resolver::StorageResolver;
use axum::extract::{Query, State};
use axum::routing::post;
use axum::{Json, Router};
use sqlx::Acquire;
use std::path::Path;
use tracing::{error, info, warn};

pub fn router() -> Router<AppStateRef> {
    Router::new().route("/", post(move_photos))
}

#[derive(serde::Deserialize)]
struct MovePhotosQuery {
    #[serde(default)]
    make_public: bool,
    target_folder_id: Option<i64>,
}

async fn move_photos(
    State(state): State<AppStateRef>,
    AuthenticatedUser(user): AuthenticatedUser,
    Query(query): Query<MovePhotosQuery>,
    Json(photo_ids): Json<Vec<i64>>,
) -> HttpResult<Json<Vec<Photo>>> {
    // The write pool has a single connection, so holding it for the whole request keeps
    // the target folder check consistent with the moves below.
    let mut conn = state.write_pool.acquire().await?;

    let target_folder = match query.target_folder_id {
        Some(id) => {
            let folder = conn
                .as_mut()
                .get_accessible_folder(&user.id, id)
                .await?
                .ok_or(HttpError::NotFound)?;
            if !folder.can_upload {
                return Err(HttpError::NotFound);
            }
            Some(folder)
        }
        None => None,
    };

    let owner_id = match &target_folder {
        Some(folder) => folder.owner_id.clone(),
        None if query.make_public => None,
        None => Some(user.id.clone()),
    };

    let target_folder_name = target_folder.as_ref().map(|f| f.name.as_str());
    let target_folder_id = target_folder.as_ref().map(|f| f.id);

    let mut moved_photos = Vec::with_capacity(photo_ids.len());

    for photo_id in photo_ids {
        let mut tx = conn.begin().await?;

        let Some(pf) = tx
            .get_accessible_photo_with_folder(photo_id, &user.id, PhotoAccess::Delete)
            .await?
        else {
            continue;
        };
        // Someone else's photo stays theirs: it can only go to another of their folders
        let others_photo = pf
            .photo
            .user_id
            .as_ref()
            .is_some_and(|photo_owner| *photo_owner != user.id);
        if others_photo && pf.photo.user_id != owner_id {
            warn!(
                user = user.id,
                photo_id, "Can't move someone else's photo out of their folders"
            );
            continue;
        }

        let source_path = pf.partial_path();
        let mut photo = pf.photo;

        photo.user_id = owner_id.clone();
        photo.folder_id = target_folder_id;
        if source_path == photo.partial_path(target_folder_name) {
            warn!("Source and destination are the same: {source_path}. Photo cannot be moved.");
            continue;
        }
        // The name can be taken by a file the user doesn't see, like a trashed photo
        photo.name = free_name(&state.storage, &photo, target_folder_name);
        let destination_path = photo.partial_path(target_folder_name);

        tx.update_photo(&photo).await?;

        if let Err(e) = state.storage.move_photo(&source_path, &destination_path) {
            error!("Failed to move the photo from {source_path} to {destination_path}: {e}");
            continue;
        }

        if let Err(e) = tx.commit().await {
            error!("Failed to commit transaction: {e}");
            if let Err(e) = state.storage.move_photo(&destination_path, &source_path) {
                error!("Failed to undo the photo move: {e}");
            }
            continue;
        }

        info!("Moved photo from {source_path} to {destination_path}");
        moved_photos.push(photo);
    }

    Ok(Json(moved_photos))
}

/// The photo's name, or `name (1).ext`, `name (2).ext`… if a file in the destination has it
fn free_name(storage: &StorageResolver, photo: &Photo, folder_name: Option<&str>) -> String {
    let folder = storage.resolve_folder(photo.user_id.as_deref(), folder_name);
    if !folder.join(&photo.name).exists() {
        return photo.name.clone();
    }

    let path = Path::new(&photo.name);
    let stem = path
        .file_stem()
        .and_then(|s| s.to_str())
        .unwrap_or_default();
    let extension = path
        .extension()
        .and_then(|e| e.to_str())
        .map(|e| format!(".{e}"))
        .unwrap_or_default();
    (1..)
        .map(|n| format!("{stem} ({n}){extension}"))
        .find(|name| !folder.join(name).exists())
        .unwrap()
}
