import { state } from "../state.js";
import { tryRefreshToken, logout } from "./auth.js";

export async function apiFetch(path, options = {}, allowRefresh = true) {
  const headers = new Headers(options.headers || {});
  const accessTokenUsed = state.accessToken;

  headers.set("Accept", "application/json");

  if (accessTokenUsed) {
    headers.set("Authorization", `Bearer ${accessTokenUsed}`);
  }

  const response = await fetch(`${state.baseUrl}${path}`, {
    ...options,
    headers,
  });

  if (response.status !== 401 || options.signal?.aborted) {
    return response;
  }

  syncSessionFromStorage();
  if (state.accessToken && state.accessToken !== accessTokenUsed) {
    return apiFetch(path, options, false);
  }

  if (!allowRefresh || !state.refreshToken) {
    return response;
  }

  const refreshed = await tryRefreshToken();
  if (refreshed) {
    return apiFetch(path, options, false);
  }

  syncSessionFromStorage();
  if (state.accessToken && state.accessToken !== accessTokenUsed) {
    return apiFetch(path, options, false);
  }

  logout();
  return response;
}

function syncSessionFromStorage() {
  try {
    const accessToken = localStorage.getItem("resonance_access_token");
    const refreshToken = localStorage.getItem("resonance_refresh_token");
    if (accessToken && refreshToken && accessToken !== state.accessToken) {
      state.accessToken = accessToken;
      state.refreshToken = refreshToken;
    }
  } catch {
    // Session storage may be unavailable; use the in-memory token instead.
  }
}

export async function fetchArtwork(trackId) {
  const response = await apiFetch(`/api/v1/library/tracks/${trackId}/artwork`);

  if (!response.ok) {
    return null;
  }

  const blob = await response.blob();

  return URL.createObjectURL(blob);
}
