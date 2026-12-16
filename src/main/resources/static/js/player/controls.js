import { state, savePreferences } from "../state.js";
import { dom } from "../dom.js";
import { buildPlaybackOrder } from "./queue.js";
import { updateShuffleRepeatUI } from "../ui/player.js";

export function toggleShuffle() {
  state.shuffle = !state.shuffle;

  buildPlaybackOrder();

  savePreferences();
  updateShuffleRepeatUI();
}

export function cycleRepeat() {
  const modes = ["off", "all", "one"];

  state.repeatMode =
    modes[(modes.indexOf(state.repeatMode) + 1) % modes.length];

  savePreferences();
  updateShuffleRepeatUI();
}

export function seekToValue(value) {
  if (!Number.isFinite(dom.audio.duration) || dom.audio.duration <= 0) {
    return;
  }

  const percentage = Math.max(0, Math.min(100, Number(value)));

  dom.audio.currentTime = dom.audio.duration * (percentage / 100);
}

export function setVolume(value) {
  const volume = Math.max(0, Math.min(1, Number(value)));

  dom.audio.volume = volume;
  dom.audio.muted = volume === 0;
  state.volume = volume;
  state.muted = dom.audio.muted;
}
