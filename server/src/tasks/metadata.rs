use crate::http::AppStateRef;
use crate::model::photo::{Photo, PhotoWithFolder};
use crate::repo::{PhotoMetadataRepo, PhotoMetadataTransactionRepo, PhotosRepo};
use crate::utils::exif::{PhotoDetails, read_details};
use rayon::prelude::*;
use tokio::task::spawn_blocking;
use tracing::{debug, error, info};

const BATCH_SIZE: i64 = 256;

pub async fn read_missing_metadata(app_state: AppStateRef) -> sqlx::Result<()> {
    let mut last_id = 0;
    let (mut saved, mut unreadable) = (0, 0);

    loop {
        let photos = app_state
            .read_pool
            .get_photos_without_metadata(last_id, BATCH_SIZE)
            .await?;
        let Some(last_photo) = photos.last() else {
            break;
        };
        last_id = last_photo.photo.id;
        let count = photos.len();

        let metadata: Vec<(i64, PhotoDetails)> = spawn_blocking(move || {
            photos
                .par_iter()
                .filter_map(|photo| read_photo_metadata(app_state, photo))
                .collect()
        })
        .await
        .unwrap_or_else(|e| {
            error!("Metadata batch panicked: {e}");
            Vec::new()
        });
        unreadable += count - metadata.len();

        match save_metadata(app_state, &metadata).await {
            Ok(count) => saved += count,
            Err(e) => error!("Failed to save a batch of {} metadata: {e}", metadata.len()),
        }
    }

    if saved > 0 || unreadable > 0 {
        info!("Read the metadata of {saved} photos, {unreadable} files couldn't be read");
    }
    Ok(())
}

pub async fn save_photo_metadata(app_state: AppStateRef, photo: PhotoWithFolder) {
    let metadata = spawn_blocking(move || read_photo_metadata(app_state, &photo)).await;
    if let Ok(Some(metadata)) = metadata
        && let Err(e) = save_metadata(app_state, &[metadata]).await
    {
        error!("Failed to save the metadata of an uploaded photo: {e}");
    }
}

pub async fn load_metadata(
    app_state: AppStateRef,
    photo: &Photo,
    folder_name: Option<&str>,
) -> sqlx::Result<PhotoDetails> {
    if let Some(metadata) = app_state.read_pool.get_photo_metadata(photo.id).await? {
        return Ok(metadata);
    }

    let photo = PhotoWithFolder {
        photo: photo.clone(),
        folder_name: folder_name.map(str::to_string),
    };
    let unread = PhotoDetails::unread(&photo.photo.name);
    let metadata = spawn_blocking(move || read_photo_metadata(app_state, &photo))
        .await
        .map_err(|e| sqlx::Error::Io(std::io::Error::other(e)))?;
    Ok(metadata.map_or(unread, |(_, metadata)| metadata))
}

fn read_photo_metadata(
    app_state: AppStateRef,
    photo: &PhotoWithFolder,
) -> Option<(i64, PhotoDetails)> {
    let path = app_state.storage.resolve_photo(photo.partial_path());
    match read_details(&path, &photo.photo.name) {
        Ok(metadata) => Some((photo.photo.id, metadata)),
        Err(e) => {
            debug!("Failed to read the metadata of {}: {e}", path.display());
            None
        }
    }
}

async fn save_metadata(
    app_state: AppStateRef,
    metadata: &[(i64, PhotoDetails)],
) -> sqlx::Result<u64> {
    let mut tx = app_state.write_pool.begin().await?;
    let saved = tx.insert_photos_metadata(metadata).await?;
    tx.commit().await?;
    Ok(saved)
}
