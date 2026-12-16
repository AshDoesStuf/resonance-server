import { state } from "./state.js";
import { dom } from "./dom.js";

import { showScreen, enterLibrary } from "./api/auth.js";

import { bindEvents } from "./events.js";

import {
  setPlayerEnabled,
  updateShuffleRepeatUI,
  updatePlayIcon,
  updateVolumeIcon,
  updateTimeUI,
} from "./ui/player.js";

import { renderQueue } from "./ui/queue.js";

bindEvents();

dom.serverUrlInput.value = state.baseUrl;
dom.sortModeEl.value = state.sortMode;
dom.volumeSlider.value = String(state.volume);
dom.audio.volume = state.volume;
dom.audio.muted = state.muted;

setPlayerEnabled(false);

updateShuffleRepeatUI();
renderQueue();
updatePlayIcon();
updateVolumeIcon();
updateTimeUI();

if (state.baseUrl && state.accessToken && state.refreshToken) {
  enterLibrary().catch(() => {
    showScreen("login");
  });
} else {
  showScreen("login");
}
