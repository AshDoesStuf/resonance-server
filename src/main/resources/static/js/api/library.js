import { state } from "../state.js";
import { dom } from "../dom.js";
import { apiFetch } from "./client.js";
import { renderTrackList, updateLibraryView } from "../ui/library.js";

export async function loadLibrary() {
  dom.loadingState.hidden = false;
  dom.emptyState.hidden = true;
  dom.trackList.hidden = true;
  dom.retryLibraryButton.hidden = true;
  dom.loadingMessage.textContent = "Loading your library…";

  try {
    const tracks = [];

    let cursor = null;
    let pageCount = 0;

    const maxPages = 500;

    do {
      const params = new URLSearchParams({
        limit: "200",
      });

      if (cursor) {
        params.set("since", cursor);
      }

      const response = await apiFetch(`/api/v1/library/tracks?${params}`);

      if (!response.ok) {
        throw new Error(`Library request failed (${response.status}).`);
      }

      const data = await response.json();

      const pageTracks = Array.isArray(data)
        ? data
        : data.tracks || data.items || [];

      tracks.push(...pageTracks.filter((track) => !track.deletedAt));
      const loadedCount = tracks.length.toLocaleString();
      dom.loadingMessage.textContent =
        `Loading your library · ${loadedCount} songs loaded`;

      cursor = data.hasMore === false ? null : data.nextCursor || null;
      pageCount++;
    } while (cursor && pageCount < maxPages);

    state.allTracks = tracks;
    state.viewTracks = tracks;
    state.visibleTracks = [...tracks];

    dom.libraryCount.textContent = `${tracks.length.toLocaleString()} ${
      tracks.length === 1 ? "song" : "songs"
    }`;

    updateLibraryView();

    dom.loadingState.hidden = true;
    dom.trackList.hidden = tracks.length === 0;

    if (tracks.length === 0) {
      dom.emptyTitle.textContent = "Your library is empty";
      dom.emptyMessage.textContent =
        "Add music to the server and it will appear here.";
      dom.emptyState.hidden = false;
    }
  } catch (error) {
    dom.loadingState.hidden = true;
    dom.trackList.hidden = true;

    dom.emptyTitle.textContent = "Couldn't load your library";
    dom.emptyMessage.textContent =
      error.message || "Check your server connection and try again.";

    dom.emptyState.hidden = false;
    dom.retryLibraryButton.hidden = false;
  }
}
