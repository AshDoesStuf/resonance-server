export function formatDuration(value) {
  let seconds = Number(value);

  if (!Number.isFinite(seconds) || seconds < 0) {
    return "—";
  }

  if (seconds > 100000) {
    seconds /= 1000;
  }

  seconds = Math.floor(seconds);

  const hours = Math.floor(seconds / 3600);
  const minutes = Math.floor((seconds % 3600) / 60);
  const remaining = seconds % 60;

  if (hours > 0) {
    return `${hours}:${String(minutes).padStart(2, "0")}:${String(
      remaining,
    ).padStart(2, "0")}`;
  }

  return `${minutes}:${String(remaining).padStart(2, "0")}`;
}

export function getTrackDuration(track) {
  if (!track) return 0;

  if (track.durationMs != null) {
    return Number(track.durationMs) / 1000;
  }

  if (track.duration_ms != null) {
    return Number(track.duration_ms) / 1000;
  }

  const duration = Number(track.duration);

  if (!Number.isFinite(duration)) {
    return 0;
  }

  return duration > 100000 ? duration / 1000 : duration;
}

export function getTrackTitle(track) {
  return track?.title || track?.name || "Unknown title";
}

export function getTrackArtist(track) {
  return track?.artist || track?.artistName || "Unknown artist";
}

export function getArtworkUrl(track) {
  return (
    track?.coverUrl ||
    track?.coverURL ||
    track?.albumArtUrl ||
    track?.albumArtURL ||
    track?.artworkUrl ||
    track?.thumbnailUrl ||
    track?.thumbnail ||
    (track?.videoId
      ? `https://i.ytimg.com/vi/${encodeURIComponent(track.videoId)}/maxresdefault.jpg`
      : "") ||
    ""
  );
}
