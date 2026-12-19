import { state } from "../state.js";
import { apiFetch } from "./client.js";
import { renderSidebar, openPlaylist } from "../ui/playlists.js";

export async function fetchPlaylists() {
  const res = await apiFetch("/api/v1/playlists");

  if (!res.ok) {
    throw new Error(`Couldn't load playlists (${res.status}).`);
  }

  state.playlists = await res.json();

  renderSidebar();
}

export async function createPlaylist(name) {
  const res = await apiFetch("/api/v1/playlists", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ name }),
  });

  if (!res.ok) {
    throw new Error(`Couldn't create playlist (${res.status}).`);
  }

  const playlist = await res.json();

  await fetchPlaylists();

  return playlist;
}

export async function addTrackToPlaylist(playlistId, trackId) {
  const res = await apiFetch(`/api/v1/playlists/${playlistId}/tracks`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ trackId }),
  });

  if (!res.ok) {
    throw new Error(`Couldn't add to playlist (${res.status}).`);
  }

  await fetchPlaylists();
}

export async function removeFromPlaylist(playlistId, playlistTrackId) {
  const res = await apiFetch(
    `/api/v1/playlists/${playlistId}/tracks/${playlistTrackId}`,
    {
      method: "DELETE",
    },
  );

  if (!res.ok) {
    throw new Error(`Couldn't remove track (${res.status}).`);
  }

  await openPlaylist(playlistId);
  await fetchPlaylists();
}

export async function deletePlaylist(playlistId) {
  const res = await apiFetch(`/api/v1/playlists/${playlistId}`, {
    method: "DELETE",
  });

  if (!res.ok) {
    throw new Error(`Couldn't delete playlist (${res.status}).`);
  }

  if (state.currentPlaylistId === playlistId) {
    // showLibrary will be wired from the UI layer.
  }

  await fetchPlaylists();
}

export async function reorderPlaylist(playlistId, playlistTrackIds) {
  const res = await apiFetch(`/api/v1/playlists/${playlistId}/tracks/order`, {
    method: "PUT",
    headers: {
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ playlistTrackIds }),
  });

  if (!res.ok) {
    throw new Error(`Couldn't reorder playlist (${res.status}).`);
  }
}
