#!/usr/bin/env python3
"""Classify local library audio with a pretrained music genre model.

The model is downloaded from Hugging Face on first use. Audio inference runs
locally. Predictions are previewed by default; pass --apply to update genres.
"""

import argparse
import math
import sys
from pathlib import Path


DEFAULT_MODEL = "dima806/music_genres_classification"
SAMPLE_RATE = 16_000
WINDOW_SECONDS = 30
MAX_WINDOWS = 3


def load_library_tracks(db_url: str, owner_id: str, only_missing: bool) -> list[dict]:
    try:
        import psycopg2
        import psycopg2.extras
    except ImportError:
        raise RuntimeError("Database dependency missing. Install tools/requirements-genre-classifier.txt")

    query = """
        SELECT t.id AS track_id, t.title, t.genre, f.storage_path
        FROM tracks t
        JOIN files f ON f.id = t.file_id
        WHERE t.owner_id = %s
          AND t.deleted_at IS NULL
          AND t.file_id IS NOT NULL
    """
    if only_missing:
        query += " AND (t.genre IS NULL OR btrim(t.genre) = '')"
    query += " ORDER BY t.title, t.id"

    with psycopg2.connect(db_url) as connection:
        with connection.cursor(cursor_factory=psycopg2.extras.RealDictCursor) as cursor:
            cursor.execute(query, (owner_id,))
            return [dict(row) for row in cursor.fetchall()]


def load_classifier(model_name: str):
    try:
        import torch
        from transformers import AutoFeatureExtractor, AutoModelForAudioClassification
    except ImportError:
        raise RuntimeError("Model dependencies missing. Install tools/requirements-genre-classifier.txt")

    extractor = AutoFeatureExtractor.from_pretrained(model_name)
    model = AutoModelForAudioClassification.from_pretrained(model_name)
    model.eval()
    return torch, extractor, model


def audio_windows(samples, sample_rate: int) -> list:
    window_size = sample_rate * WINDOW_SECONDS
    if len(samples) <= window_size:
        return [samples]

    window_count = min(MAX_WINDOWS, max(1, len(samples) // window_size))
    last_start = len(samples) - window_size
    if window_count == 1:
        starts = [last_start // 2]
    else:
        starts = [round(index * last_start / (window_count - 1)) for index in range(window_count)]
    return [samples[start:start + window_size] for start in starts]


def classify_file(path: Path, torch, extractor, model) -> tuple[str, float]:
    try:
        import librosa
    except ImportError:
        raise RuntimeError("Audio decoder dependency missing. Install tools/requirements-genre-classifier.txt")

    samples, _ = librosa.load(path, sr=SAMPLE_RATE, mono=True)
    if len(samples) < SAMPLE_RATE:
        raise ValueError("Audio is shorter than one second")

    window_scores = []
    for window in audio_windows(samples, SAMPLE_RATE):
        inputs = extractor(window, sampling_rate=SAMPLE_RATE, return_tensors="pt")
        with torch.inference_mode():
            scores = model(**inputs).logits.softmax(dim=-1)[0].tolist()
        window_scores.append(scores)

    mean_scores = [sum(scores[index] for scores in window_scores) / len(window_scores)
                   for index in range(len(window_scores[0]))]
    label_id = max(range(len(mean_scores)), key=mean_scores.__getitem__)
    label = model.config.id2label[label_id].replace("_", " ").strip().title()
    return label, mean_scores[label_id]


def apply_predictions(db_url: str, owner_id: str, predictions: list[tuple[str, str]]) -> int:
    import psycopg2

    updated = 0
    with psycopg2.connect(db_url) as connection:
        with connection.cursor() as cursor:
            for track_id, genre in predictions:
                cursor.execute(
                    """UPDATE tracks
                       SET genre = %s, updated_at = CURRENT_TIMESTAMP, version = version + 1
                       WHERE id = %s AND owner_id = %s AND deleted_at IS NULL""",
                    (genre, track_id, owner_id),
                )
                updated += cursor.rowcount
    return updated


def main() -> int:
    parser = argparse.ArgumentParser(description="Infer genres from local library audio.")
    parser.add_argument("--db-url", required=True, help="PostgreSQL connection URL")
    parser.add_argument("--data-root", default="data", help="Storage root containing music/ (default: data)")
    parser.add_argument("--owner-id", required=True, help="UUID of the library owner")
    parser.add_argument("--model", default=DEFAULT_MODEL, help=f"Hugging Face model (default: {DEFAULT_MODEL})")
    parser.add_argument("--only-missing", action="store_true", help="Skip tracks that already have a genre")
    parser.add_argument("--apply", action="store_true", help="Save predictions to the tracks table")
    args = parser.parse_args()

    try:
        tracks = load_library_tracks(args.db_url, args.owner_id, args.only_missing)
        if not tracks:
            print("No matching local tracks found.")
            return 0

        torch, extractor, model = load_classifier(args.model)
        data_root = Path(args.data_root).expanduser().resolve()
        predictions = []
        failures = 0

        for track in tracks:
            audio_path = (data_root / track["storage_path"]).resolve()
            try:
                audio_path.relative_to(data_root)
                genre, confidence = classify_file(audio_path, torch, extractor, model)
            except Exception as error:
                failures += 1
                print(f"[SKIP] {track['title']}: {error}", file=sys.stderr)
                continue

            predictions.append((str(track["track_id"]), genre))
            print(f"{track['title']} -> {genre} ({confidence:.1%})")

        if args.apply and predictions:
            updated = apply_predictions(args.db_url, args.owner_id, predictions)
            print(f"Saved genres for {updated} tracks.")
        elif predictions:
            print(f"Preview only: {len(predictions)} predictions. Re-run with --apply to save them.")

        if failures:
            print(f"Could not classify {failures} of {len(tracks)} tracks.", file=sys.stderr)
            return 1
        return 0
    except Exception as error:
        print(f"ERROR: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())