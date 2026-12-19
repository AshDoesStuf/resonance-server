const preferencesKey = "resonance_preferences";
let savedPreferences = {};

try {
  savedPreferences = JSON.parse(localStorage.getItem(preferencesKey) || "{}");
} catch {
  savedPreferences = {};
}

if (
  !savedPreferences ||
  typeof savedPreferences !== "object" ||
  Array.isArray(savedPreferences)
) {
  savedPreferences = {};
}

const validRepeatModes = ["off", "all", "one"];
const validSortModes = ["title", "artist", "album"];

export const state = {
  baseUrl: localStorage.getItem("resonance_base_url") || "",
  accessToken: localStorage.getItem("resonance_access_token") || "",
  refreshToken: localStorage.getItem("resonance_refresh_token") || "",
  deviceId: localStorage.getItem("resonance_device_id") || "",

  allTracks: [],
  visibleTracks: [],

  currentTrackId: null,
  currentTrackIndex: -1,

  isSeeking: false,
  requestGeneration: 0,

  shuffle: savedPreferences.shuffle === true,
  repeatMode: validRepeatModes.includes(savedPreferences.repeatMode)
    ? savedPreferences.repeatMode
    : "off",
  volume:
    typeof savedPreferences.volume === "number" &&
    Number.isFinite(savedPreferences.volume)
      ? Math.max(0, Math.min(1, savedPreferences.volume))
      : 1,
  muted: savedPreferences.muted === true,

  manualQueue: [],
  playbackOrder: [],
  playbackPosition: -1,

  playlists: [],
  currentPlaylistId: null,

  viewTracks: [],
  playbackContext: [],

  sortMode: validSortModes.includes(savedPreferences.sortMode)
    ? savedPreferences.sortMode
    : "title",
};

export function savePreferences() {
  try {
    localStorage.setItem(
      preferencesKey,
      JSON.stringify({
        shuffle: state.shuffle,
        repeatMode: state.repeatMode,
        volume: state.volume,
        muted: state.muted,
        // "manual" (playlist order) is per-view; remember the library sort instead.
        sortMode: state.sortMode === "manual" ? state.librarySortMode || "title" : state.sortMode,
      }),
    );
  } catch {
    // Preferences are optional; playback should work if storage is unavailable.
  }
}
