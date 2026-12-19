import { escapeHtml } from "../utils/html.js";

/**
 * Small promise-based replacement for window.prompt().
 * Resolves with the trimmed text, or null if cancelled / left empty.
 */
export function askText({
  title,
  label = "Name",
  confirmText = "Save",
  initialValue = "",
  maxLength = 100,
}) {
  return new Promise((resolve) => {
    const dialog = document.createElement("dialog");
    dialog.className = "text-dialog";
    dialog.setAttribute("aria-labelledby", "text-dialog-title");

    dialog.innerHTML = `
      <form method="dialog" class="text-dialog-form">
        <h3 id="text-dialog-title">${escapeHtml(title)}</h3>
        <label class="text-dialog-field">
          <span>${escapeHtml(label)}</span>
          <input type="text" name="value" maxlength="${maxLength}" autocomplete="off" required />
        </label>
        <div class="text-dialog-actions">
          <button type="button" class="text-dialog-cancel">Cancel</button>
          <button type="submit" class="text-dialog-confirm">${escapeHtml(confirmText)}</button>
        </div>
      </form>
    `;

    const form = dialog.querySelector("form");
    const input = dialog.querySelector("input");
    input.value = initialValue;

    let result = null;

    dialog.querySelector(".text-dialog-cancel").addEventListener("click", () => dialog.close());

    form.addEventListener("submit", () => {
      const value = input.value.trim();
      result = value || null;
    });

    dialog.addEventListener("close", () => {
      dialog.remove();
      resolve(result);
    });

    // Clicking the backdrop (the dialog element itself) cancels.
    dialog.addEventListener("click", (event) => {
      if (event.target === dialog) dialog.close();
    });

    document.body.appendChild(dialog);
    dialog.showModal();
    input.focus();
    input.select();
  });
}
