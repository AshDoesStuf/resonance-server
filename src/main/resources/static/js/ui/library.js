import { state } from "../state.js";
import { dom } from "../dom.js";
import {
  formatDuration,
  getTrackDuration,
  getTrackTitle,
  getTrackArtist,
} from "../utils/format.js";
import { escapeHtml } from "../utils/html.js";
import { buildPlaybackOrder } from "../player/queue.js";
import { playTrack } from "../player/player.js";
import { fetchArtwork } from "../api/client.js";
import { canReorder } from "./playlistReorder.js";

const artworkCache = new Map();
const artworkLoading = new Map();
const artworkMissing = new Set();
const observedArtwork = new Set();
const searchTextCache = new WeakMap();
const sortValueCache = new WeakMap();
const collator = new Intl.Collator(undefined, {
  numeric: true,
  sensitivity: "base",
});
let sortedSource = null;
let sortedMode = null;
let sortedTracks = [];
let filterTimer;
let filterOptionsSource = null;

const artworkObserver =
  "IntersectionObserver" in window
    ? new IntersectionObserver(
        (entries, observer) => {
          entries.forEach((entry) => {
            if (!entry.isIntersecting) return;

            observer.unobserve(entry.target);
            observedArtwork.delete(entry.target);
            void loadArtwork(
              entry.target.dataset.artworkTrackId,
              entry.target,
            );
          });
        },
        { rootMargin: "240px 0px" },
      )
    : null;

export function renderTrackList() {
  if (!state.visibleTracks.length) {
    clearArtworkObservations();
    dom.trackList.innerHTML = "";
    dom.trackList.hidden = true;

    dom.emptyTitle.textContent = dom.searchInput.value.trim()
      ? "No matching songs"
      : "Your library is empty";

    dom.emptyMessage.textContent = dom.searchInput.value.trim()
      ? "Try a different title, artist, or album."
      : "Add music to the server and it will appear here.";

    dom.emptyState.hidden = false;

    return;
  }

  clearArtworkObservations();
  dom.emptyState.hidden = true;
  dom.trackList.hidden = false;

  const reorderable = canReorder();

  dom.trackList.innerHTML = state.visibleTracks
    .map((track, index) => {
      const title = getTrackTitle(track);

      const artist = getTrackArtist(track);

      const album = track.album || "";

      const duration = formatDuration(getTrackDuration(track));

      return `
        <div
          class="track-row"
          role="listitem"
          tabindex="${index === 0 ? 0 : -1}"
          data-track-id="${escapeHtml(track.id)}"
          data-track-index="${index}"
          ${reorderable ? 'draggable="true"' : ""}
          aria-label="Play ${escapeHtml(title)} by ${escapeHtml(artist)}"
        >
          <span class="track-index">
            #${index + 1}
          </span>

          <span
            class="track-artwork"
            data-artwork-track-id="${escapeHtml(track.id)}"
          >
            <span class="track-artwork-placeholder"></span>
          </span>

          <span
            class="track-playing-indicator"
            aria-hidden="true"
          >
            <span></span>
            <span></span>
            <span></span>
          </span>

          <span class="track-main">
            <span class="track-title">
              ${escapeHtml(title)}
            </span>

            <span class="track-artist">
              ${escapeHtml(artist)}
            </span>
          </span>

          <span class="track-duration">
            ${duration}
          </span>

          <button
            class="track-menu-btn"
            data-menu-index="${index}"
            aria-label="More options for ${escapeHtml(title)}"
          ><span class="material-symbols-outlined" aria-hidden="true">more_vert</span></button>
        </div>
      `;
    })
    .join("");

  loadVisibleArtwork();
  updatePlayingRows();
}
dom.trackList.setAttribute("role", "list");

export function updatePlayingRows() {
  dom.trackList.querySelectorAll(".track-row").forEach((row) => {
    row.classList.toggle(
      "is-playing",
      row.dataset.trackId === String(state.currentTrackId),
    );
  });
}

export function updateLibraryView() {
  window.clearTimeout(filterTimer);
  updateFilterOptions();
  const query = dom.searchInput.value.trim().toLowerCase();
  const artist = dom.artistFilter.value;
  const album = dom.albumFilter.value;
  const duration = dom.durationFilter.value;
  state.visibleTracks = getSortedTracks().filter((track) => {
    if (query && !getSearchText(track).includes(query)) return false;
    if (artist && (track.artist || "").trim() !== artist) return false;
    if (album && (track.album || "").trim() !== album) return false;
    return matchesDuration(track, duration);
  });
  const hasFilters = Boolean(query || artist || album || duration);
  const activeFilterCount = [artist, album, duration].filter(Boolean).length;
  dom.filterCount.textContent = String(activeFilterCount);
  dom.filterCount.hidden = activeFilterCount === 0;
  dom.libraryFilterButton.classList.toggle(
    "has-filters",
    activeFilterCount > 0,
  );
  dom.clearFiltersButton.disabled = !hasFilters;
  dom.libraryCount.textContent = hasFilters
    ? `${state.visibleTracks.length.toLocaleString()} of ${state.viewTracks.length.toLocaleString()} songs`
    : `${state.viewTracks.length.toLocaleString()} ${state.viewTracks.length === 1 ? "song" : "songs"}`;
  renderTrackList();
}

export function filterLibrary() {
  window.clearTimeout(filterTimer);
  filterTimer = window.setTimeout(updateLibraryView, 100);
}

export function sortLibrary() {
  updateLibraryView();
}

export function clearLibraryFilters() {
  dom.searchInput.value = "";
  dom.artistFilter.value = "";
  dom.albumFilter.value = "";
  dom.durationFilter.value = "";
  updateLibraryView();
}

export function handleTrackClick(event) {
  const row = event.target.closest(".track-row");

  if (!row) {
    return;
  }

  const index = Number(row.dataset.trackIndex);

  const track = state.visibleTracks[index];

  if (!track) {
    return;
  }

  state.playbackContext = [...state.visibleTracks];

  buildPlaybackOrder();

  playTrack(track);
}

export async function loadArtwork(
  trackId,
  element,
  className = "track-artwork-image",
) {
  const key = String(trackId);

  if (artworkCache.has(key)) {
    showArtwork(element, artworkCache.get(key), className, key);
    return artworkCache.get(key);
  }

  if (artworkMissing.has(key)) {
    return null;
  }

  let request = artworkLoading.get(key);

  if (!request) {
    request = fetchArtwork(key).catch(() => undefined);
    artworkLoading.set(key, request);
  }

  const url = await request;
  if (artworkLoading.get(key) === request) artworkLoading.delete(key);

  if (!url) {
    artworkMissing.add(key);
    return null;
  }

  artworkCache.set(key, url);
  showArtwork(element, url, className, key);
  return url;
}

function loadVisibleArtwork() {
  const elements = dom.trackList.querySelectorAll("[data-artwork-track-id]");

  elements.forEach((element) => {
    const trackId = String(element.dataset.artworkTrackId);

    if (artworkCache.has(trackId)) {
      showArtwork(element, artworkCache.get(trackId), undefined, trackId);
    } else if (!artworkMissing.has(trackId) && artworkObserver) {
      artworkObserver.observe(element);
      observedArtwork.add(element);
    } else if (!artworkMissing.has(trackId)) {
      void loadArtwork(trackId, element);
    }
  });
}

function clearArtworkObservations() {
  if (!artworkObserver) return;

  observedArtwork.forEach((element) => artworkObserver.unobserve(element));
  observedArtwork.clear();
}

function showArtwork(element, url, className = "track-artwork-image", trackId) {
  if (
    element === dom.playerArtwork &&
    element.dataset.trackId !== String(trackId)
  ) {
    return;
  }

  const image = document.createElement("img");
  image.alt = "";
  if (className) image.className = className;
  image.src = url;
  element.replaceChildren(image);
}

function getSearchText(track) {
  let value = searchTextCache.get(track);

  if (value === undefined) {
    value =
      `${getTrackTitle(track)} ${getTrackArtist(track)} ${track.album || ""}`.toLowerCase();
    searchTextCache.set(track, value);
  }

  return value;
}

function getSortValue(track, mode) {
  let values = sortValueCache.get(track);

  if (!values) {
    values = new Map();
    sortValueCache.set(track, values);
  }

  if (!values.has(mode)) {
    values.set(
      mode,
      mode === "artist"
        ? getTrackArtist(track)
        : mode === "album"
          ? track.album || ""
          : getTrackTitle(track),
    );
  }

  return values.get(mode);
}

function getSortedTracks() {
  if (sortedSource !== state.viewTracks || sortedMode !== state.sortMode) {
    sortedSource = state.viewTracks;
    sortedMode = state.sortMode;
    sortedTracks = [...state.viewTracks];

    if (["title", "artist", "album"].includes(sortedMode)) {
      sortedTracks.sort((left, right) =>
        collator.compare(
          getSortValue(left, sortedMode),
          getSortValue(right, sortedMode),
        ),
      );
    }
  }

  return sortedTracks;
}

function updateFilterOptions() {
  if (filterOptionsSource === state.viewTracks) return;

  filterOptionsSource = state.viewTracks;
  populateFilter(
    dom.artistFilter,
    "All artists",
    state.viewTracks.map((track) => track.artist),
  );
  populateFilter(
    dom.albumFilter,
    "All albums",
    state.viewTracks.map((track) => track.album),
  );
}

function populateFilter(select, allLabel, values) {
  const selected = select.value;
  const options = [
    ...new Set(values.map((value) => value?.trim()).filter(Boolean)),
  ].sort((left, right) => collator.compare(left, right));
  select.replaceChildren();

  const allOption = document.createElement("option");
  allOption.value = "";
  allOption.textContent = allLabel;
  select.append(allOption);

  for (const value of options) {
    const option = document.createElement("option");
    option.value = value;
    option.textContent = value;
    select.append(option);
  }

  select.value = options.includes(selected) ? selected : "";
}

function matchesDuration(track, filter) {
  if (!filter) return true;
  const duration = getTrackDuration(track);

  if (!Number.isFinite(duration) || duration <= 0) return filter === "unknown";
  if (filter === "short") return duration < 180;
  if (filter === "medium") return duration >= 180 && duration <= 360;
  if (filter === "long") return duration > 360;
  return true;
}
