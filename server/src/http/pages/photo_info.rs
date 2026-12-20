use crate::http::AppStateRef;
use crate::http::error::{HttpError, HttpResult};
use crate::model::photo::Photo;
use crate::model::user::SimpleUser;
use crate::repo::PhotosRepo;
use crate::utils::exif::{PhotoDetails, photo_details};
use tokio::task;

#[derive(Debug)]
pub struct FolderRef {
    pub id: i64,
    pub name: String,
}

#[derive(Debug)]
pub struct PhotoInfo {
    pub photo: Photo,
    pub folder: Option<FolderRef>,
    pub owner: Option<SimpleUser>,
    pub details: PhotoDetails,
}

pub async fn load_photo_info(
    state: AppStateRef,
    user_id: &str,
    photo_id: i64,
) -> HttpResult<PhotoInfo> {
    let info = state
        .read_pool
        .get_photo_info(photo_id, user_id)
        .await?
        .ok_or(HttpError::NotFound)?;
    build_photo_info(state, info.photo, info.folder_name, info.owner_name).await
}

/// `owner_name` is the display name of the photo's owner
pub async fn build_photo_info(
    state: AppStateRef,
    photo: Photo,
    folder_name: Option<String>,
    owner_name: Option<String>,
) -> HttpResult<PhotoInfo> {
    let path = state
        .storage
        .resolve_photo(photo.partial_path(folder_name.as_deref()));
    let name = photo.name.clone();
    let details = task::spawn_blocking(move || photo_details(&path, &name))
        .await
        .map_err(|e| HttpError::AnyError(Box::new(e)))?;

    let owner = photo
        .user_id
        .clone()
        .zip(owner_name)
        .map(|(user_id, display_name)| SimpleUser {
            user_id,
            display_name,
        });
    let folder = photo
        .folder_id
        .zip(folder_name)
        .map(|(id, name)| FolderRef { id, name });

    Ok(PhotoInfo {
        photo,
        folder,
        owner,
        details,
    })
}
