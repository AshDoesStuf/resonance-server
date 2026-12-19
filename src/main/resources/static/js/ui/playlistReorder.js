import { state } from "../state.js";
import { dom } from "../dom.js";
import { reorderPlaylist } from "../api/playlists.js";
import { openPlaylist } from "./playlists.js";
import { updateLibraryView } from "./library.js";

const DRAG_CLASSES = ["drag-over-before", "drag-over-after"];

/** Rows can be dragged only in a playlist, in its own order, with no filters applied. */
export function canReorder() {
  return (
    state.currentPlaylistId !== null &&
    state.sortMode === "manual" &&
    state.visibleTracks.length === state.viewTracks.length
  );
}

let dragFrom = null;

function clearMarkers() {
  dom.trackList
    .querySelectorAll(DRAG_CLASSES.map((c) => `.${c}`).join(","))
    .forEach((el) => el.classList.remove(...DRAG_CLASSES));
}

function dropPosition(row, event) {
  const rect = row.getBoundingClientRect();
  return event.clientY < rect.top + rect.height / 2 ? "before" : "after";
}

export function initPlaylistReorder() {
  const list = dom.trackList;

  list.addEventListener("dragstart", (event) => {
    const row = event.target.closest?.(".track-row");
    if (!row || !canReorder()) return;
    dragFrom = Number(row.dataset.trackIndex);
    row.classList.add("is-dragging");
    event.dataTransfer.effectAllowed = "move";
    event.dataTransfer.setData("text/plain", String(dragFrom));
  });

  list.addEventListener("dragover", (event) => {
    if (dragFrom === null) return;
    const row = event.target.closest(".track-row");
    if (!row) return;
    event.preventDefault();
    event.dataTransfer.dropEffect = "move";
    clearMarkers();
    row.classList.add(`drag-over-${dropPosition(row, event)}`);
  });

  list.addEventListener("dragend", () => {
    dragFrom = null;
    clearMarkers();
    list.querySelector(".is-dragging")?.classList.remove("is-dragging");
  });

  list.addEventListener("drop", async (event) => {
    if (dragFrom === null) return;
    const row = event.target.closest(".track-row");
    if (!row) return;
    event.preventDefault();

    const targetIndex = Number(row.dataset.trackIndex);
    const position = dropPosition(row, event);
    const from = dragFrom;
    dragFrom = null;
    clearMarkers();

    // Index the moved item will have once it is removed from its old slot.
    let to = position === "before" ? targetIndex : targetIndex + 1;
    if (from < to) to -= 1;
    if (from === to) return;

    const playlistId = state.currentPlaylistId;
    const tracks = [...state.viewTracks];
    const [moved] = tracks.splice(from, 1);
    tracks.splice(to, 0, moved);

    state.viewTracks = tracks;
    updateLibraryView();

    try {
      await reorderPlaylist(
        playlistId,
        tracks.map((track) => track.playlistTrackId),
      );
    } catch {
      // Server rejected it — reload the real order.
      await openPlaylist(playlistId);
    }
  });
}
