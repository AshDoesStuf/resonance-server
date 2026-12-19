import { state } from "../state.js";
import { apiFetch } from "../api/client.js";
import {
  addTrackToPlaylist,
  createPlaylist,
  removeFromPlaylist,
} from "../api/playlists.js";
import { addToQueue } from "../player/queue.js";
import { escapeHtml } from "../utils/html.js";
import { dom } from "../dom.js";
import { askText } from "./textDialog.js";

let openMenuEl = null;

export function closeTrackMenu() {
  openMenuEl?.remove();
  openMenuEl = null;
}

export function openTrackMenu(track, anchorEl) {
  closeTrackMenu();

  const menu = document.createElement("div");

  menu.className = "track-context-menu";

  const inPlaylist = state.currentPlaylistId !== null;

  menu.innerHTML = `
    <button data-action="play-next">
      Play next
    </button>

    <button data-action="add-queue">
      Add to queue
    </button>

    <div class="menu-divider"></div>

    ${state.playlists
      .map(
        (playlist) => `
          <button
            data-action="add-playlist"
            data-playlist-id="${escapeHtml(playlist.id)}"
          >
            Add to ${escapeHtml(playlist.name)}
          </button>
        `,
      )
      .join("")}

    <button data-action="new-playlist">
      New playlist…
    </button>

    ${
      inPlaylist
        ? `
          <div class="menu-divider"></div>

          <button
            data-action="remove-playlist"
            class="is-danger"
          >
            Remove from this playlist
          </button>
        `
        : ""
    }
  `;

  const rect = anchorEl.getBoundingClientRect();

  menu.style.top = `${rect.bottom + window.scrollY}px`;

  menu.style.left = `${rect.right - 160 + window.scrollX}px`;

  menu.addEventListener("click", async (event) => {
    const action = event.target.dataset.action;

    closeTrackMenu();

    if (action === "play-next") {
      addToQueue(track, {
        playNext: true,
      });
    }

    if (action === "add-queue") {
      addToQueue(track);
    }

    if (action === "add-playlist") {
      await addTrackToPlaylist(event.target.dataset.playlistId, track.id);
    }

    if (action === "new-playlist") {
      const name = await askText({
        title: "New playlist",
        label: "Playlist name",
        confirmText: "Create",
      });

      if (name) {
        const playlist = await createPlaylist(name);

        await addTrackToPlaylist(playlist.id, track.id);
      }
    }

    if (action === "remove-playlist") {
      await removeFromPlaylist(state.currentPlaylistId, track.playlistTrackId);
    }
  });

  document.body.appendChild(menu);

  openMenuEl = menu;
  dom.openMenuEl = openMenuEl;
}
