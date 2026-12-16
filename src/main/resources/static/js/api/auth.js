import { state } from "../state.js";
import { dom } from "../dom.js";
import { normalizeBaseUrl } from "../utils/url.js";
import { loadLibrary } from "./library.js";
import { fetchPlaylists } from "./playlists.js";

let refreshInFlight = null;

export function saveSession() {
  localStorage.setItem("resonance_base_url", state.baseUrl);
  localStorage.setItem("resonance_access_token", state.accessToken);
  localStorage.setItem("resonance_refresh_token", state.refreshToken);
  localStorage.setItem("resonance_device_id", state.deviceId);
}

export function setLoginLoading(loading) {
  dom.loginButton.disabled = loading;
  dom.loginButton.classList.toggle("is-loading", loading);
}

export function showScreen(screen) {
  dom.loginScreen.hidden = screen !== "login";
  dom.libraryScreen.hidden = screen !== "library";

  if (window.matchMedia("(hover: none) and (pointer: coarse)").matches) {
    document.body.classList.add("remote-navigation");
    (screen === "library" ? dom.searchInput : dom.serverUrlInput).focus({
      preventScroll: true,
    });
  }
}

export async function login(event) {
  event.preventDefault();

  dom.loginError.textContent = "";
  setLoginLoading(true);

  state.baseUrl = normalizeBaseUrl(dom.serverUrlInput.value);

  if (!state.baseUrl) {
    dom.loginError.textContent = "Enter your Resonance server URL.";
    setLoginLoading(false);
    return;
  }

  try {
    const response = await fetch(`${state.baseUrl}/api/v1/auth/login`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Accept: "application/json",
      },
      body: JSON.stringify({
        username: dom.usernameInput.value.trim(),
        password: dom.passwordInput.value,
        deviceName: "Resonance Web",
        platform: "WEB",
      }),
    });

    let data = {};

    try {
      data = await response.json();
    } catch {
      // No JSON response.
    }

    if (!response.ok) {
      throw new Error(data.message || data.error || "Sign-in failed.");
    }

    if (!data.accessToken || !data.refreshToken) {
      throw new Error(
        "The server returned an incomplete authentication response.",
      );
    }

    state.accessToken = data.accessToken;
    state.refreshToken = data.refreshToken;
    state.deviceId = data.deviceId;

    saveSession();

    await enterLibrary();
  } catch (error) {
    dom.loginError.textContent = error.message || "Unable to sign in.";
  } finally {
    setLoginLoading(false);
  }
}

export function tryRefreshToken() {
  if (refreshInFlight) return refreshInFlight;

  refreshInFlight = performTokenRefresh().finally(() => {
    refreshInFlight = null;
  });
  return refreshInFlight;
}

async function performTokenRefresh() {
  if (!state.refreshToken || !state.baseUrl) {
    return false;
  }

  try {
    const response = await fetch(`${state.baseUrl}/api/v1/auth/refresh`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Accept: "application/json",
      },
      body: JSON.stringify({
        refreshToken: state.refreshToken,
        deviceId: state.deviceId,
      }),
    });

    if (!response.ok) {
      return false;
    }

    const data = await response.json();

    if (!data.accessToken) {
      return false;
    }

    state.accessToken = data.accessToken;

    if (data.refreshToken) {
      state.refreshToken = data.refreshToken;
    }

    saveSession();

    return true;
  } catch {
    return false;
  }
}

export async function enterLibrary() {
  showScreen("library");

  await Promise.all([loadLibrary(), fetchPlaylists()]);
}

export function logout() {
  state.accessToken = "";
  state.refreshToken = "";

  state.allTracks = [];
  state.visibleTracks = [];
  state.playlists = [];

  state.currentPlaylistId = null;
  state.currentTrackId = null;
  state.currentTrackIndex = -1;

  localStorage.removeItem("resonance_access_token");
  localStorage.removeItem("resonance_refresh_token");

  dom.audio.pause();
  dom.audio.removeAttribute("src");
  dom.audio.load();

  dom.trackList.innerHTML = "";
  dom.searchInput.value = "";

  dom.libraryCount.textContent = "0 songs";

  dom.playerTitle.textContent = "Nothing playing";
  dom.playerArtist.textContent = "Choose a song from your library";

  document.dispatchEvent(new Event("resonance:logout"));
  showScreen("login");
}
