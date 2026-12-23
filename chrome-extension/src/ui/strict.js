import { send, ICON } from "./common.js";
import { when, countdown } from "./strict-ui.js";
import { COUNTDOWN_PRESETS } from "../core/strict.js";

document.getElementById("shield").innerHTML = ICON.shieldLock(40);
const state = await send("getState");
const strict = state?.strict;
const localOn = strict && strict.lifecycle !== "Inactive" && strict.lifecycle !== "Activating";
if (state?.strictFromPhone && !localOn) {
  document.getElementById("why").textContent = "You turned it on in the EarnIt app on your phone, so Chrome is locked too. Your rules and pausing are locked as well.";
  document.getElementById("ends").textContent = "When you turn it off on your phone";
  document.getElementById("early-box").remove();
  document.getElementById("facts").classList.remove("hidden");
} else if (state?.strictProtecting && strict) {
  document.getElementById("ends").textContent = strict.config.durationType === "Indefinite" ? "When you turn it off" : when(strict.expiresAt);
  const ms = strict.config.deactivationCountdownMs;
  document.getElementById("early").textContent = `takes ${COUNTDOWN_PRESETS.find((p) => p.ms === ms)?.label || countdown(ms)}`;
  document.getElementById("facts").classList.remove("hidden");
}
