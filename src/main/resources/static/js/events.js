import { state, savePreferences } from "./state.js";
import { dom } from "./dom.js";

import { login, logout, enterLibrary } from "./api/auth.js";
import { loadLibrary } from "./api/library.js";
import { createPlaylist } from "./api/playlists.js";
import { askText } from "./ui/textDialog.js";
import { initPlaylistReorder } from "./ui/playlistReorder.js";

import {
  clearLibraryFilters,
  filterLibrary,
  handleTrackClick,
  sortLibrary,
} from "./ui/library.js";

import { showLibrary, openPlaylist } from "./ui/playlists.js";
import {
  toggleAnalyticsView,
  refreshAnalytics,
  renderTrackChoices,
  selectTrack,
} from "./ui/analysis.js";

import { closeTrackMenu, openTrackMenu } from "./ui/menus.js";

import { playCurrent, pauseCurrent, playTrack } from "./player/player.js";

import {
  getNextTrack,
  getPreviousTrack,
  moveQueueItem,
  removeFromQueue,
  playQueueItem,
  clearQueue,
} from "./player/queue.js";

import {
  toggleShuffle,
  cycleRepeat,
  seekToValue,
  setVolume,
} from "./player/controls.js";

import {
  updatePlayIcon,
  updateTimeUI,
  updateVolumeIcon,
  updatePlayingRows,
} from "./ui/player.js";

export function bindEvents() {
  let openMenuEl = dom.openMenuEl ?? null;
  document.addEventListener("click", (event) => {
    if (
      openMenuEl &&
      !event.target.closest(".track-context-menu, .track-menu-btn")
    ) {
      closeTrackMenu();
    }
    if (!event.target.closest(".account-menu-wrap")) {
      dom.accountMenu.hidden = true;
      dom.accountMenuToggle.setAttribute("aria-expanded", "false");
    }
  });

  dom.loginForm.addEventListener("submit", login);

  dom.signOutButton.addEventListener("click", logout);
  dom.accountMenuToggle.addEventListener("click", () => {
    const isExpanded =
      dom.accountMenuToggle.getAttribute("aria-expanded") === "true";
    dom.accountMenu.hidden = isExpanded;
    dom.accountMenuToggle.setAttribute("aria-expanded", String(!isExpanded));
  });
  dom.analyticsNavAction.addEventListener("click", toggleAnalyticsView);
  dom.analysisRefreshButton.addEventListener("click", refreshAnalytics);
  dom.analysisSearchInput.addEventListener("input", renderTrackChoices);
  dom.analysisTrackList.addEventListener("click", (event) => {
    const option = event.target.closest("[data-track-id]");
    if (option) selectTrack(option.dataset.trackId);
  });
  dom.retryLibraryButton.addEventListener("click", loadLibrary);
  initPlaylistReorder();

  dom.trackList.addEventListener("click", (event) => {
    const menuButton = event.target.closest(".track-menu-btn");

    if (menuButton) {
      event.stopPropagation();

      const track = state.visibleTracks[Number(menuButton.dataset.menuIndex)];

      if (track) {
        openTrackMenu(track, menuButton);
      }

      return;
    }

    handleTrackClick(event);
  });

  dom.trackList.addEventListener("keydown", (event) => {
    const row = event.target.closest(".track-row");
    if (!row || event.target.closest(".track-menu-btn")) return;

    if (!isRemoteInput()) {
      const rows = [...dom.trackList.querySelectorAll(".track-row")];
      const index = rows.indexOf(row);
      const targetIndex =
        event.key === "ArrowDown"
          ? index + 1
          : event.key === "ArrowUp"
            ? index - 1
            : event.key === "Home"
              ? 0
              : event.key === "End"
                ? rows.length - 1
                : -1;

      if (targetIndex >= 0) {
        event.preventDefault();
        const target =
          rows[Math.max(0, Math.min(rows.length - 1, targetIndex))];
        rows.forEach((item) => {
          item.tabIndex = item === target ? 0 : -1;
        });
        target.focus();
        return;
      }
    }

    if (event.key === "Enter" || event.key === " ") {
      event.preventDefault();
      row.click();
    }
  });

  dom.searchInput.addEventListener("input", filterLibrary);
  for (const filter of [
    dom.artistFilter,
    dom.albumFilter,
    dom.durationFilter,
  ]) {
    filter.addEventListener("change", sortLibrary);
  }
  dom.clearFiltersButton.addEventListener("click", clearLibraryFilters);
  dom.libraryFilterButton.addEventListener("click", () => {
    dom.libraryFilterDialog.showModal();
  });
  for (const button of [
    dom.filterDialogCloseButton,
    dom.filterDialogDoneButton,
  ]) {
    button.addEventListener("click", () => dom.libraryFilterDialog.close());
  }

  dom.playButton.addEventListener("click", () => {
    if (dom.audio.paused) {
      playCurrent();
    } else {
      pauseCurrent();
    }
  });

  dom.playerArtwork.addEventListener("click", () => {
    dom.player.classList.add("is-expanded");
    dom.playerArtwork.setAttribute("aria-expanded", "true");
    setQueueOpen(!dom.queuePanel.hidden);
    dom.playerCloseButton.focus();
  });

  dom.playerCloseButton.addEventListener("click", closeNowPlaying);

  dom.previousButton.addEventListener("click", () => {
    const track = getPreviousTrack();

    if (track) {
      playTrack(track, {
        fromNav: true,
      });
    }
  });

  dom.nextButton.addEventListener("click", () => {
    const track = getNextTrack();

    if (track) {
      playTrack(track, {
        fromNav: true,
      });
    }
  });

  dom.shuffleButton.addEventListener("click", toggleShuffle);

  dom.repeatButton.addEventListener("click", cycleRepeat);

  dom.queueToggleButton.addEventListener("click", toggleQueue);
  dom.playerQueueToggleButton.addEventListener("click", toggleQueue);

  dom.queueCloseButton.addEventListener("click", () => {
    setQueueOpen(false);
  });

  dom.queueClearButton.addEventListener("click", clearQueue);

  dom.queueList.addEventListener("click", (event) => {
    const item = event.target.closest(".queue-item");

    if (!item) return;

    const index = Number(item.dataset.index);

    const action = event.target.closest("[data-action]")?.dataset.action;

    if (action === "play") {
      const track = playQueueItem(index);
      if (track) playTrack(track, { fromQueue: true });
    }

    if (action === "up") {
      moveQueueItem(index, -1);
    }

    if (action === "down") {
      moveQueueItem(index, 1);
    }

    if (action === "remove") {
      removeFromQueue(index);
    }
  });

  dom.audio.addEventListener("play", updatePlayIcon);

  dom.audio.addEventListener("pause", updatePlayIcon);

  dom.audio.addEventListener("loadedmetadata", updateTimeUI);

  dom.audio.addEventListener("durationchange", updateTimeUI);

  dom.audio.addEventListener("timeupdate", updateTimeUI);

  dom.audio.addEventListener("ended", () => {
    if (state.repeatMode === "one") {
      void playCurrent();
      return;
    }

    void advancePlayback();
  });

  dom.audio.addEventListener("error", () => {
    if (state.currentTrackId) {
      dom.playerArtist.textContent = "Playback failed for this track.";
    }

    updatePlayIcon();
  });

  for (const slider of [dom.seekBar, dom.mobileSeekBar]) {
    slider.addEventListener("input", (event) => {
      state.isSeeking = true;
      event.target.style.setProperty(
        "--range-progress",
        `${Number(event.target.value)}%`,
      );
      seekToValue(event.target.value);
    });

    slider.addEventListener("change", (event) => {
      state.isSeeking = false;
      seekToValue(event.target.value);
    });
  }

  dom.playlistNav.addEventListener("click", (event) => {
    const item = event.target.closest(".nav-item");

    if (!item) return;

    if (item.dataset.nav === "library") {
      showLibrary();
    } else if (item.dataset.playlistId) {
      openPlaylist(item.dataset.playlistId);
    }
  });

  dom.newPlaylistButton.addEventListener("click", async () => {
    const name = await askText({
      title: "New playlist",
      label: "Playlist name",
      confirmText: "Create",
    });

    if (name) {
      await createPlaylist(name);
    }
  });

  dom.volumeSlider.addEventListener("input", (event) => {
    setVolume(event.target.value);
    updateVolumeIcon();
  });

  dom.volumeSlider.addEventListener("change", savePreferences);

  dom.volumeButton.addEventListener("click", () => {
    state.muted = !dom.audio.muted;
    dom.audio.muted = state.muted;
    savePreferences();

    updateVolumeIcon();
  });

  document.addEventListener("keydown", handleKeyboard);
  window.addEventListener("pointermove", leaveRemoteNavigation, {
    passive: true,
  });

  dom.sortModeEl.addEventListener("change", (e) => {
    state.sortMode = e.target.value;
    savePreferences();
    sortLibrary();
  });
}

async function advancePlayback() {
  const maxAttempts = state.manualQueue.length + state.playbackOrder.length;

  for (let attempt = 0; attempt < maxAttempts; attempt++) {
    const fromQueue = state.manualQueue.length > 0;
    const next = getNextTrack();
    if (!next) break;

    const result = await playTrack(next, {
      fromQueue,
      transitionNowPlaying: dom.player.classList.contains("is-expanded"),
    });
    if (result !== false) return;
  }

  updatePlayIcon();
}

function handleKeyboard(event) {
  if (event.key === "Escape" && !dom.accountMenu.hidden) {
    dom.accountMenu.hidden = true;
    dom.accountMenuToggle.setAttribute("aria-expanded", "false");
    dom.accountMenuToggle.focus();
    return;
  }

  if (!dom.accountMenu.hidden && ["ArrowDown", "ArrowUp"].includes(event.key)) {
    const items = [...dom.accountMenu.querySelectorAll('[role="menuitem"]')];
    const currentIndex = items.indexOf(document.activeElement);
    const direction = event.key === "ArrowDown" ? 1 : -1;
    const nextIndex =
      currentIndex < 0
        ? 0
        : (currentIndex + direction + items.length) % items.length;
    event.preventDefault();
    items[nextIndex]?.focus();
    return;
  }

  const tag = document.activeElement?.tagName;

  if (["ArrowUp", "ArrowDown", "ArrowLeft", "ArrowRight"].includes(event.key)) {
    if (!isRemoteInput()) return;

    document.body.classList.add("remote-navigation");

    if (shouldKeepNativeArrowBehavior(event)) return;

    event.preventDefault();
    moveFocusDirection(event.key);
    return;
  }

  if (event.key === "Escape" && dom.player.classList.contains("is-expanded")) {
    closeNowPlaying();
    return;
  }

  if (event.key === "Escape" && !dom.queuePanel.hidden) {
    setQueueOpen(false);
  }

  if (event.key === "/" && !["INPUT", "TEXTAREA"].includes(tag)) {
    event.preventDefault();
    dom.searchInput.focus();
  }

  if (event.key === "Escape" && document.activeElement === dom.searchInput) {
    dom.searchInput.value = "";
    filterLibrary();
  }

  if (
    event.code === "Space" &&
    !["INPUT", "TEXTAREA", "BUTTON"].includes(tag) &&
    !event.target.closest(".track-row")
  ) {
    event.preventDefault();

    if (dom.audio.paused) {
      playCurrent();
    } else {
      pauseCurrent();
    }
  }
}

function isRemoteInput() {
  return (
    window.matchMedia("(hover: none) and (pointer: coarse)").matches ||
    (window.innerWidth >= 1200 && window.innerHeight >= 700)
  );
}

function shouldKeepNativeArrowBehavior(event) {
  const target = event.target;
  if (
    target instanceof HTMLInputElement &&
    target.type === "range" &&
    ["ArrowLeft", "ArrowRight"].includes(event.key)
  ) {
    return true;
  }
  return (
    target instanceof HTMLInputElement &&
    ["text", "search", "url", "email", "password"].includes(target.type) &&
    ["ArrowLeft", "ArrowRight"].includes(event.key)
  );
}

function moveFocusDirection(key) {
  const candidates = getRemoteFocusCandidates();
  if (!candidates.length) return;

  const currentIsFocused = candidates.includes(document.activeElement);
  const current = currentIsFocused
    ? document.activeElement
    : getRemoteEntryPoint(candidates);
  if (!current) return;

  if (current.classList.contains("track-row") && key === "ArrowRight") {
    const menuButton = current.querySelector(".track-menu-btn");
    if (menuButton) {
      focusRemoteElement(menuButton);
      return;
    }
  }

  if (current.matches(".track-menu-btn") && key === "ArrowLeft") {
    focusRemoteElement(current.closest(".track-row"));
    return;
  }

  const currentRect = current.getBoundingClientRect();
  const currentX = currentRect.left + currentRect.width / 2;
  const currentY = currentRect.top + currentRect.height / 2;
  const horizontal = key === "ArrowLeft" || key === "ArrowRight";
  const sign = key === "ArrowRight" || key === "ArrowDown" ? 1 : -1;
  let nearest = null;
  let nearestScore = Infinity;

  for (const candidate of candidates) {
    if (candidate === current) continue;
    const rect = candidate.getBoundingClientRect();
    const deltaX = rect.left + rect.width / 2 - currentX;
    const deltaY = rect.top + rect.height / 2 - currentY;
    const primary = horizontal ? deltaX * sign : deltaY * sign;
    if (primary <= 1) continue;

    const secondary = Math.abs(horizontal ? deltaY : deltaX);
    const score = primary + secondary * 1.8;
    if (score < nearestScore) {
      nearest = candidate;
      nearestScore = score;
    }
  }

  if (nearest) focusRemoteElement(nearest);
  else if (!currentIsFocused) focusRemoteElement(current);
}

function getRemoteFocusCandidates() {
  const selector = [
    "a[href]",
    "button:not(:disabled)",
    "input:not(:disabled)",
    "select:not(:disabled)",
    ".track-row",
    '[role="button"]:not([aria-disabled="true"])',
  ].join(",");

  return [...document.querySelectorAll(selector)].filter((element) => {
    if (element.closest("[hidden], [inert], [aria-hidden='true']"))
      return false;
    if (
      element.matches(".track-menu-btn") &&
      element !== document.activeElement
    )
      return false;
    const rect = element.getBoundingClientRect();
    if (
      !rect.width ||
      !rect.height ||
      getComputedStyle(element).visibility !== "visible"
    ) {
      return false;
    }
    return intersectsVisibleArea(element, rect);
  });
}

function intersectsVisibleArea(element, rect) {
  let left = 0;
  let top = 0;
  let right = window.innerWidth;
  let bottom = window.innerHeight;

  for (
    let parent = element.parentElement;
    parent;
    parent = parent.parentElement
  ) {
    const style = getComputedStyle(parent);
    if (
      ["auto", "scroll", "hidden", "clip"].includes(style.overflowX) ||
      ["auto", "scroll", "hidden", "clip"].includes(style.overflowY)
    ) {
      const parentRect = parent.getBoundingClientRect();
      left = Math.max(left, parentRect.left);
      top = Math.max(top, parentRect.top);
      right = Math.min(right, parentRect.right);
      bottom = Math.min(bottom, parentRect.bottom);
    }
  }

  return (
    rect.right > left &&
    rect.left < right &&
    rect.bottom > top &&
    rect.top < bottom
  );
}

function getRemoteEntryPoint(candidates) {
  if (dom.player.classList.contains("is-expanded"))
    return dom.playerCloseButton;
  if (!dom.queuePanel.hidden) return dom.queueCloseButton;

  const currentTrack = candidates.find(
    (element) =>
      element.classList.contains("track-row") &&
      element.dataset.trackId === String(state.currentTrackId),
  );
  if (currentTrack) return currentTrack;

  if (!dom.libraryScreen.hidden) {
    return candidates.includes(dom.searchInput)
      ? dom.searchInput
      : candidates.find((element) => element.classList.contains("track-row"));
  }

  return candidates.includes(dom.serverUrlInput)
    ? dom.serverUrlInput
    : candidates[0];
}

function focusRemoteElement(element) {
  if (element.classList.contains("track-row")) {
    dom.trackList.querySelectorAll(".track-row").forEach((row) => {
      row.tabIndex = row === element ? 0 : -1;
    });
  }
  element.focus({ preventScroll: false });
  element.scrollIntoView({ block: "nearest", inline: "nearest" });
}

function leaveRemoteNavigation() {
  document.body.classList.remove("remote-navigation");
}

function closeNowPlaying() {
  dom.player.classList.remove("is-expanded");
  dom.playerArtwork.setAttribute("aria-expanded", "false");
  setQueueOpen(!dom.queuePanel.hidden);
  dom.playerArtwork.focus();
}

function toggleQueue() {
  setQueueOpen(dom.queuePanel.hidden);
}

function setQueueOpen(isOpen) {
  dom.queuePanel.hidden = !isOpen;
  dom.queuePanel.classList.toggle(
    "is-player-overlay",
    isOpen && dom.player.classList.contains("is-expanded"),
  );
  for (const button of [dom.queueToggleButton, dom.playerQueueToggleButton]) {
    button.setAttribute("aria-expanded", String(isOpen));
  }
}
