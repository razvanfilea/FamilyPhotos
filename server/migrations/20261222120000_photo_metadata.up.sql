create table photo_metadata
(
    photo_id        integer not null primary key references photos (id) on delete cascade,
    width           integer,
    height          integer,
    camera_make     text,
    camera_model    text,
    lens_model      text,
    f_number        real,
    exposure        text,
    focal_length_mm real,
    iso             integer,
    latitude        real,
    longitude       real,
    duration_secs   real
);
