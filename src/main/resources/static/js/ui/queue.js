import { state } from "../state.js";
import { dom } from "../dom.js";
import { getTrackTitle, getTrackArtist } from "../utils/format.js";
import { escapeHtml } from "../utils/html.js";

export function renderQueue() {
  const currentTrack =
    state.playbackContext.find(
      (track) => String(track.id) === String(state.currentTrackId),
    ) || state.allTracks.find(
      (track) => String(track.id) === String(state.currentTrackId),
    );
  const upcoming = getUpcomingTracks();
  const manualCount = state.manualQueue.length;

  dom.queueCurrentTitle.textContent = currentTrack
    ? getTrackTitle(currentTrack)
    : "Nothing playing";
  dom.queueCurrentArtist.textContent = currentTrack
    ? getTrackArtist(currentTrack)
    : "Choose a song to start listening";
  dom.queueCount.textContent = `${manualCount} ${manualCount === 1 ? "queued track" : "queued tracks"}`;
  dom.queueUpNextCount.textContent = String(upcoming.length);
  dom.queueEmptyMsg.hidden = upcoming.length > 0;
  dom.queueClearButton.disabled = manualCount === 0;

  dom.queueList.innerHTML = upcoming
    .map(({ track, source, queueIndex }, index) => `
          <div
            class="queue-item ${index === 0 ? "is-next" : ""}"
            ${source === "queue" ? `data-index="${queueIndex}"` : ""}
          >
            <span class="queue-item-position">${index + 1}</span>
            <span class="queue-item-text">
              <span class="queue-item-title">
                ${escapeHtml(getTrackTitle(track))}
              </span>

              <span class="queue-item-artist">
                ${escapeHtml(getTrackArtist(track))}
              </span>
              ${source === "queue" ? "" : '<span class="queue-item-source">From current list</span>'}
            </span>

            ${source === "queue" ? `<span class="queue-item-actions">
              <button class="icon-btn" data-action="play" aria-label="Play ${escapeHtml(getTrackTitle(track))} now" title="Play now">
                <span class="material-symbols-outlined" aria-hidden="true">play_arrow</span>
              </button>
              <button
                class="icon-btn"
                data-action="up"
                aria-label="Move up"
                title="Move up"
                ${queueIndex === 0 ? "disabled" : ""}
              ><span class="material-symbols-outlined" aria-hidden="true">arrow_upward</span></button>

              <button
                class="icon-btn"
                data-action="down"
                aria-label="Move down"
                title="Move down"
                ${queueIndex === manualCount - 1 ? "disabled" : ""}
              ><span class="material-symbols-outlined" aria-hidden="true">arrow_downward</span></button>

              <button
                class="icon-btn"
                data-action="remove"
                aria-label="Remove"
                title="Remove from queue"
              ><span class="material-symbols-outlined" aria-hidden="true">close</span></button>
            </span>` : ""}
          </div>
        `)
    .join("");
}

function getUpcomingTracks(limit = 30) {
  const upcoming = state.manualQueue
    .slice(0, limit)
    .map((track, queueIndex) => ({ track, source: "queue", queueIndex }));

  if (upcoming.length >= limit || !state.playbackOrder.length) return upcoming;

  const start = state.playbackPosition + 1;
  const available = state.playbackOrder.length - start;
  const remaining = Math.min(limit - upcoming.length, Math.max(0, available));

  for (let offset = 0; offset < remaining; offset++) {
    const track = state.playbackContext.find(
      (item) => String(item.id) === String(state.playbackOrder[start + offset]),
    );
    if (track) upcoming.push({ track, source: "context", queueIndex: -1 });
  }

  if (state.repeatMode === "all" && upcoming.length < limit) {
    for (let index = 0; index < start && upcoming.length < limit; index++) {
      const track = state.playbackContext.find(
        (item) => String(item.id) === String(state.playbackOrder[index]),
      );
      if (track) upcoming.push({ track, source: "context", queueIndex: -1 });
    }
  }

  return upcoming;
}
