import { state } from "../state.js";
import { dom } from "../dom.js";
import { apiFetch } from "../api/client.js";
import {
  getTrackTitle,
  getTrackArtist,
  getArtworkUrl,
} from "../utils/format.js";
import { buildStreamUrl } from "../utils/url.js";
import {
  updatePlayerUI,
  updatePlayingRows,
  updateNavigationButtons,
  updatePlayIcon,
  updateTimeUI,
  setPlayerEnabled,
  transitionPlayerUI,
} from "../ui/player.js";

let streamRequestController = null;
let streamUrlExpiresAt = 0;

export async function playTrack(track, options = {}) {
  if (!track?.id) {
    return;
  }

  const generation = ++state.requestGeneration;
  streamRequestController?.abort();
  streamRequestController = new AbortController();

  state.currentTrackId = track.id;

  state.currentTrackIndex = state.allTracks.findIndex(
    (item) => String(item.id) === String(track.id),
  );

  if (!options.fromQueue) {
    const orderIndex = state.playbackOrder.indexOf(track.id);

    if (orderIndex !== -1) {
      state.playbackPosition = orderIndex;
    }
  } else if (options.fromNav) {
    const orderIndex = state.playbackOrder.indexOf(track.id);
    if (orderIndex !== -1) state.playbackPosition = orderIndex;
  }

  if (options.transitionNowPlaying) {
    void transitionPlayerUI(track);
  } else {
    updatePlayerUI(track);
  }
  setPlayerEnabled(true);
  updateNavigationButtons();
  updatePlayingRows();
  updateTimeUI();

  try {
    const data = await fetchStreamUrl(track.id, streamRequestController.signal);

    if (generation !== state.requestGeneration) {
      return null;
    }

    const expiresInSeconds = Number(data.expiresInSeconds) || 300;
    streamUrlExpiresAt = Date.now() + expiresInSeconds * 1000;
    dom.audio.src = buildStreamUrl(data);
    dom.audio.load();

    if (Number.isFinite(options.resumeAt) && options.resumeAt > 0) {
      await waitForAudioMetadata(streamRequestController.signal);
      if (generation !== state.requestGeneration) return null;
      dom.audio.currentTime = Math.min(options.resumeAt, dom.audio.duration);
    }

    if (options.autoplay !== false) {
      await dom.audio.play();
    }
    return true;
  } catch (error) {
    if (generation !== state.requestGeneration) {
      return null;
    }

    dom.playerArtist.textContent =
      error.message || "Unable to play this track.";

    updatePlayIcon();
    return false;
  }
}

async function fetchStreamUrl(trackId, signal) {
  const path = `/api/v1/tracks/${encodeURIComponent(trackId)}/stream-url`;
  const retryDelays = [250, 700];

  for (let attempt = 0; ; attempt++) {
    let response;
    try {
      response = await apiFetch(path, { signal });
    } catch (error) {
      if (signal.aborted || attempt >= retryDelays.length) throw error;
      await delay(retryDelays[attempt], signal);
      continue;
    }

    if (response.ok) return response.json();

    const retryable = response.status === 408 || response.status === 429 || response.status >= 500;
    if (!retryable || attempt >= retryDelays.length) {
      throw new Error(`Unable to get stream URL (${response.status}).`);
    }

    await delay(retryDelays[attempt], signal);
  }
}

function delay(milliseconds, signal) {
  return new Promise((resolve, reject) => {
    const timeout = window.setTimeout(resolve, milliseconds);
    signal.addEventListener("abort", () => {
      window.clearTimeout(timeout);
      reject(new DOMException("Request aborted", "AbortError"));
    }, { once: true });
  });
}

export async function playCurrent() {
  if (!state.currentTrackId) {
    return;
  }

  const streamExpiresSoon = Date.now() >= streamUrlExpiresAt - 15_000;
  if (dom.audio.src && dom.audio.readyState > 0 && !streamExpiresSoon) {
    await dom.audio.play().catch(() => {});
    return;
  }

  const track = state.allTracks.find(
    (item) => String(item.id) === String(state.currentTrackId),
  );

  if (track) {
    const resumeAt = dom.audio.ended || !Number.isFinite(dom.audio.currentTime)
      ? 0
      : dom.audio.currentTime;
    await playTrack(track, { resumeAt });
  }
}

function waitForAudioMetadata(signal) {
  if (dom.audio.readyState >= 1) return Promise.resolve();

  return new Promise((resolve, reject) => {
    const cleanup = () => {
      dom.audio.removeEventListener("loadedmetadata", onLoadedMetadata);
      dom.audio.removeEventListener("error", onAudioError);
      signal.removeEventListener("abort", onAbort);
    };
    const onLoadedMetadata = () => {
      cleanup();
      resolve();
    };
    const onAudioError = () => {
      cleanup();
      reject(new Error("Unable to load audio metadata."));
    };
    const onAbort = () => {
      cleanup();
      reject(new DOMException("Playback request aborted", "AbortError"));
    };

    dom.audio.addEventListener("loadedmetadata", onLoadedMetadata);
    dom.audio.addEventListener("error", onAudioError);
    signal.addEventListener("abort", onAbort, { once: true });

    if (signal.aborted) onAbort();
  });
}

export function pauseCurrent() {
  dom.audio.pause();
}
