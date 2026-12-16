#!/usr/bin/env python3
"""
sync_to_jellyfin.py

Mirrors resonance-server's library into a Jellyfin-scannable folder structure
using symlinks (Artist/Album/Track.ext), reading directly from Postgres since
storage_path is already computed and stored on the files table at upload time.

Run this on the same host as resonance-server (or anywhere with DB + DATA_ROOT
access). Safe to re-run: it only creates missing symlinks, so it's idempotent
and cheap to run on a cron schedule or after uploads.

Requires: pip install psycopg2-binary

Usage:
    python3 sync_to_jellyfin.py \
        --db-url "postgresql://resonance:resonance@localhost:5433/resonance" \
        --data-root /path/to/resonance/data \
        --jellyfin-root /path/to/jellyfin/Music \
        --owner-id <uuid>   # your user id in the users table

Add --dry-run to preview without creating any symlinks.
"""

import argparse
import os
import re
import sys

try:
    import psycopg2
    import psycopg2.extras
except ImportError:
    print("ERROR: psycopg2 not installed. Run: pip install psycopg2-binary", file=sys.stderr)
    sys.exit(1)


QUERY = """
    SELECT
        t.id AS track_id,
        t.title,
        t.artist,
        t.album,
        t.track_number,
        f.storage_path,
        f.mime_type
    FROM tracks t
    JOIN files f ON f.id = t.file_id
    WHERE t.owner_id = %(owner_id)s
      AND t.deleted_at IS NULL
      AND t.file_id IS NOT NULL   -- skip YouTube-sourced tracks with no local file (Phase 6)
    ORDER BY t.artist, t.album, t.track_number
"""

EXTENSION_BY_MIME_TYPE = {
    "audio/mpeg": "mp3",
    "audio/mp3": "mp3",
    "audio/flac": "flac",
    "audio/x-flac": "flac",
    "audio/opus": "opus",
    "audio/ogg": "ogg",
    "audio/mp4": "m4a",
    "audio/x-m4a": "m4a",
    "audio/aac": "aac",
    "audio/wav": "wav",
    "audio/x-wav": "wav",
}


def sanitize(name: str) -> str:
    """Make a string safe to use as a folder/file name component."""
    if not name:
        return "Unknown"
    name = re.sub(r'[\/:*?"<>|]', "_", name)
    name = name.strip().strip(".")
    return name or "Unknown"


def build_dest_path(jellyfin_root: str, row: dict) -> str:
    artist = sanitize(row["artist"] or "Unknown Artist")
    album = sanitize(row["album"] or "Unknown Album")
    title = sanitize(row["title"] or f"track-{row['track_id']}")
    ext = EXTENSION_BY_MIME_TYPE.get(row["mime_type"], "bin")

    track_num = row["track_number"]
    if track_num:
        filename = f"{int(track_num):02d} - {title}.{ext}"
    else:
        filename = f"{title}.{ext}"

    return os.path.join(jellyfin_root, artist, album, filename)


def sync(db_url: str, data_root: str, jellyfin_root: str, owner_id: str, dry_run: bool):
    conn = psycopg2.connect(db_url)
    cur = conn.cursor(cursor_factory=psycopg2.extras.RealDictCursor)
    cur.execute(QUERY, {"owner_id": owner_id})
    rows = cur.fetchall()
    cur.close()
    conn.close()

    print(f"Fetched {len(rows)} tracks from Postgres.")

    created, skipped, missing_source = 0, 0, 0

    for row in rows:
        src = os.path.join(data_root, row["storage_path"])
        if not os.path.exists(src):
            print(f"  [MISSING SOURCE] track id={row['track_id']} title={row['title']!r} expected at {src}")
            missing_source += 1
            continue

        dest = build_dest_path(jellyfin_root, row)

        if os.path.islink(dest) or os.path.exists(dest):
            skipped += 1
            continue

        if dry_run:
            print(f"  [DRY RUN] would link {dest} -> {src}")
            created += 1
            continue

        os.makedirs(os.path.dirname(dest), exist_ok=True)
        os.symlink(src, dest)
        print(f"  [LINKED] {dest}")
        created += 1

    print(f"\nDone. Created: {created}  Already present: {skipped}  Missing source file: {missing_source}")


def main():
    parser = argparse.ArgumentParser(description="Sync resonance-server library into Jellyfin via symlinks (Postgres-direct).")
    parser.add_argument("--db-url", required=True, help='Postgres connection string, e.g. "postgresql://resonance:resonance@localhost:5433/resonance"')
    parser.add_argument("--data-root", required=True, help="Path to resonance-server's DATA_ROOT on disk")
    parser.add_argument("--jellyfin-root", required=True, help="Path to the Jellyfin library folder to populate")
    parser.add_argument("--owner-id", required=True, help="UUID of the user whose library to sync")
    parser.add_argument("--dry-run", action="store_true", help="Print what would happen without creating symlinks")
    args = parser.parse_args()

    sync(args.db_url, args.data_root, args.jellyfin_root, args.owner_id, args.dry_run)


if __name__ == "__main__":
    main()
