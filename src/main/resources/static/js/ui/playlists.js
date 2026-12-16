import { state } from "../state.js";
import { dom } from "../dom.js";
import { apiFetch } from "../api/client.js";
import { renderTrackList, updateLibraryView } from "./library.js";

export function renderSidebar() {
  dom.playlistNav.innerHTML = `
    <button
      class="nav-item ${state.currentPlaylistId === null ? "is-active" : ""}"
      data-nav="library"
    >
      All songs
    </button>

    ${state.playlists
      .map(
        (playlist) => `
          <button
            class="nav-item ${
              state.currentPlaylistId === playlist.id ? "is-active" : ""
            }"
            data-playlist-id="${playlist.id}"
          >
            <span class="nav-item-name">
              ${playlist.name}
            </span>

            <span class="nav-item-count">
              ${playlist.trackCount}
            </span>
          </button>
        `,
      )
      .join("")}
  `;
}

export function showLibrary() {
  state.currentPlaylistId = null;

  state.viewTracks = state.allTracks;

  state.visibleTracks = [...state.allTracks];

  dom.viewTitle.textContent = "All songs";

  dom.viewEyebrow.textContent = "YOUR LIBRARY";

  dom.libraryCount.textContent = `${state.allTracks.length.toLocaleString()} ${
    state.allTracks.length === 1 ? "song" : "songs"
  }`;

  updateLibraryView();
  renderSidebar();
}

export async function openPlaylist(playlistId) {
  dom.loadingState.hidden = false;
  dom.trackList.hidden = true;
  dom.emptyState.hidden = true;

  try {
    const res = await apiFetch(`/api/v1/playlists/${playlistId}`);

    if (!res.ok) {
      throw new Error(`Couldn't load playlist (${res.status}).`);
    }

    const detail = await res.json();

    state.currentPlaylistId = playlistId;

    state.viewTracks = detail.tracks;

    state.visibleTracks = [...detail.tracks];

    dom.viewEyebrow.textContent = "PLAYLIST";

    dom.viewTitle.textContent = detail.playlist.name;

    dom.libraryCount.textContent = `${detail.tracks.length} ${
      detail.tracks.length === 1 ? "song" : "songs"
    }`;

    dom.loadingState.hidden = true;

    updateLibraryView();
    renderSidebar();
  } catch (error) {
    dom.loadingState.hidden = true;

    dom.emptyTitle.textContent = "Couldn't load playlist";

    dom.emptyMessage.textContent = error.message;

    dom.emptyState.hidden = false;
  }
}
