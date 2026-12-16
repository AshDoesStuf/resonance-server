-- Renumber to whatever comes next in your migration sequence.
-- Skip this file entirely if you're on hibernate ddl-auto.

create table playlists (
    id           uuid        primary key,
    owner_id     uuid        not null,
    name         text        not null,
    description  text,
    source       text        not null default 'WEB',
    external_id  text,
    version      integer     not null default 1,
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now(),
    deleted_at   timestamptz
);

create index idx_playlists_owner_active
    on playlists (owner_id, deleted_at);

create table playlist_tracks (
    id           uuid        primary key,
    playlist_id  uuid        not null references playlists (id) on delete cascade,
    track_id     uuid        not null references tracks (id),
    position     integer     not null,
    added_at     timestamptz not null default now()
);

-- Deliberately no unique constraint on (playlist_id, position): reorders
-- rewrite the whole block and would trip a non-deferrable unique index
-- mid-update. Same for (playlist_id, track_id) — duplicate entries are allowed.
create index idx_playlist_tracks_playlist_pos
    on playlist_tracks (playlist_id, position);

create index idx_playlist_tracks_track
    on playlist_tracks (track_id);
