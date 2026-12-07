import { send } from "./common.js";
import { strictSummary } from "./strict-ui.js";

const state = await send("getState");
if (state?.strictProtecting) {
  document.getElementById("detail").textContent =
    `Chrome's extensions page is locked so EarnIt can't be switched off. ${strictSummary(state.strict)}`;
}
