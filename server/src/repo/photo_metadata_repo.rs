use crate::utils::exif::{GpsLocation, PhotoDetails};
use sqlx::{SqliteExecutor, SqliteTransaction, query};

pub trait PhotoMetadataRepo<'c>: SqliteExecutor<'c> {
    async fn get_photo_metadata(self, photo_id: i64) -> sqlx::Result<Option<PhotoDetails>> {
        let row = query!(
            r#"select p.name, m.width as "width: u32", m.height as "height: u32", m.camera_make, m.camera_model,
                m.lens_model, m.f_number as "f_number: f32", m.exposure, m.focal_length_mm as "focal_length_mm: f32",
                m.iso as "iso: u32", m.latitude, m.longitude, m.duration_secs as "duration_secs: f32"
            from photo_metadata m join photos p on p.id = m.photo_id
            where m.photo_id = $1"#,
            photo_id
        )
        .fetch_optional(self)
        .await?;

        Ok(row.map(|row| {
            let mut details = PhotoDetails {
                camera_make: row.camera_make,
                camera_model: row.camera_model,
                lens_model: row.lens_model,
                f_number: row.f_number,
                exposure: row.exposure,
                focal_length_mm: row.focal_length_mm,
                iso: row.iso,
                gps: row
                    .latitude
                    .zip(row.longitude)
                    .and_then(|(lat, lon)| GpsLocation::new(lat, lon)),
                duration_secs: row.duration_secs,
                ..PhotoDetails::unread(&row.name)
            };
            if let (Some(width), Some(height)) = (row.width, row.height) {
                details.set_dimensions(width, height);
            }
            details
        }))
    }
}

impl<'c, E> PhotoMetadataRepo<'c> for E where E: SqliteExecutor<'c> {}

pub trait PhotoMetadataTransactionRepo {
    async fn insert_photos_metadata(
        &mut self,
        metadata: &[(i64, PhotoDetails)],
    ) -> sqlx::Result<u64>;
}

impl PhotoMetadataTransactionRepo for SqliteTransaction<'_> {
    async fn insert_photos_metadata(
        &mut self,
        metadata: &[(i64, PhotoDetails)],
    ) -> sqlx::Result<u64> {
        let mut saved = 0;
        for (photo_id, details) in metadata {
            let latitude = details.gps.map(|gps| gps.lat);
            let longitude = details.gps.map(|gps| gps.lon);
            saved += query!(
                "insert or ignore into photo_metadata (photo_id, width, height, camera_make, camera_model, lens_model,
                    f_number, exposure, focal_length_mm, iso, latitude, longitude, duration_secs)
                 select id, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, $13 from photos where id = $1",
                photo_id,
                details.width,
                details.height,
                details.camera_make,
                details.camera_model,
                details.lens_model,
                details.f_number,
                details.exposure,
                details.focal_length_mm,
                details.iso,
                latitude,
                longitude,
                details.duration_secs
            )
            .execute(self.as_mut())
            .await?
            .rows_affected();
        }
        Ok(saved)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::repo::tests::{create_test_folder, insert_photo, insert_users, photo};
    use crate::repo::{PhotosRepo, PhotosTransactionRepo};
    use sqlx::SqlitePool;

    #[sqlx::test]
    async fn test_photo_metadata(pool: SqlitePool) -> sqlx::Result<()> {
        insert_users(&pool).await;
        let folder = create_test_folder(&pool, Some("alice"), "Trip").await;
        let first = insert_photo(&pool, photo(Some("alice"), "a.jpg")).await;
        let second = crate::model::photo::Photo {
            folder_id: Some(folder.id),
            ..photo(Some("alice"), "b.mp4")
        };
        let second = insert_photo(&pool, second).await;

        let missing = async |last_id, limit| {
            let photos = pool.get_photos_without_metadata(last_id, limit).await;
            let photos = photos.unwrap().into_iter();
            photos.map(|p| p.partial_path()).collect::<Vec<_>>()
        };
        assert_eq!(missing(0, 10).await, ["alice/a.jpg", "alice/Trip/b.mp4"]);
        assert_eq!(missing(0, 1).await, ["alice/a.jpg"]);
        assert_eq!(missing(first.id, 10).await, ["alice/Trip/b.mp4"]);

        let full = PhotoDetails {
            media_label: "Image (JPG)".to_string(),
            width: Some(3024),
            height: Some(4032),
            megapixels: Some(12.2),
            camera_make: Some("Google".to_string()),
            camera_model: Some("Pixel \"8\"".to_string()),
            lens_model: Some("Wide".to_string()),
            f_number: Some(1.68),
            exposure: Some("1/250s".to_string()),
            focal_length_mm: Some(6.9),
            iso: Some(100),
            gps: GpsLocation::new(45.51512, 25.36715),
            duration_secs: Some(12.48),
        };
        let deleted_id = second.id + 100;
        let mut tx = pool.begin().await?;
        let rows = [
            (first.id, full.clone()),
            (deleted_id, full.clone()),
            (second.id, PhotoDetails::unread("b.mp4")),
        ];
        assert_eq!(tx.insert_photos_metadata(&rows).await?, 2);
        let again = [(first.id, PhotoDetails::unread("a.jpg"))];
        assert_eq!(tx.insert_photos_metadata(&again).await?, 0);
        tx.commit().await?;

        assert!(missing(0, 10).await.is_empty());
        assert_eq!(pool.get_photo_metadata(first.id).await?, Some(full));
        assert_eq!(
            pool.get_photo_metadata(second.id).await?,
            Some(PhotoDetails::unread("b.mp4"))
        );
        assert_eq!(pool.get_photo_metadata(deleted_id).await?, None);

        let mut tx = pool.begin().await?;
        tx.delete_photo(&first).await?;
        tx.commit().await?;
        assert_eq!(pool.get_photo_metadata(first.id).await?, None);
        Ok(())
    }
}
