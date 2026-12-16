import { state } from "../state.js";
import { renderQueue } from "../ui/queue.js";

export function addToQueue(track, { playNext = false } = {}) {
  if (playNext) {
    state.manualQueue.unshift(track);
  } else {
    state.manualQueue.push(track);
  }

  renderQueue();
}

export function removeFromQueue(index) {
  state.manualQueue.splice(index, 1);
  renderQueue();
}

export function playQueueItem(index) {
  const [track] = state.manualQueue.splice(index, 1);
  renderQueue();
  return track || null;
}

export function clearQueue() {
  state.manualQueue = [];
  renderQueue();
}

export function moveQueueItem(index, direction) {
  const target = index + direction;

  if (target < 0 || target >= state.manualQueue.length) {
    return;
  }

  [state.manualQueue[index], state.manualQueue[target]] = [
    state.manualQueue[target],
    state.manualQueue[index],
  ];

  renderQueue();
}

export function shuffleInPlace(array) {
  for (let i = array.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));

    [array[i], array[j]] = [array[j], array[i]];
  }

  return array;
}

export function buildPlaybackOrder() {
  const ids = state.playbackContext.map((track) => track.id);

  state.playbackOrder = state.shuffle ? shuffleInPlace([...ids]) : ids;

  state.playbackPosition = state.currentTrackId
    ? state.playbackOrder.indexOf(state.currentTrackId)
    : -1;
}

export function trackFromContext(id) {
  return (
    state.playbackContext.find((track) => String(track.id) === String(id)) ||
    null
  );
}

export function getNextTrack() {
  if (state.manualQueue.length) {
    const track = state.manualQueue.shift();
    renderQueue();
    return track;
  }

  if (!state.playbackOrder.length) {
    return null;
  }

  let nextPos = state.playbackPosition + 1;

  for (let checked = 0; checked < state.playbackOrder.length; checked++) {
    if (nextPos >= state.playbackOrder.length) {
      if (state.repeatMode !== "all") break;
      nextPos = 0;
    }

    state.playbackPosition = nextPos;
    const track = trackFromContext(state.playbackOrder[nextPos]);
    if (track) {
      renderQueue();
      return track;
    }

    nextPos++;
  }

  renderQueue();
  return null;
}

export function getPreviousTrack() {
  if (state.playbackPosition <= 0) {
    return null;
  }

  state.playbackPosition--;

  return trackFromContext(state.playbackOrder[state.playbackPosition]);
}
